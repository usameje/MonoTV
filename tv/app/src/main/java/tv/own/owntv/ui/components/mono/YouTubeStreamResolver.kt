package tv.own.owntv.ui.components.mono

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.VideoStream

private const val YOUTUBE_WATCH_PREFIX = "https://www.youtube.com/watch?v="
private const val TRAILER_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
private const val MAX_TRAILER_HEIGHT = 1080
internal const val BITRATE_FAST_THRESHOLD_BPS = 5_000_000L
internal const val BITRATE_MEDIUM_THRESHOLD_BPS = 2_000_000L
internal const val MAX_TRAILER_HEIGHT_FAST = 1080
internal const val MAX_TRAILER_HEIGHT_MEDIUM = 720
internal const val MAX_TRAILER_HEIGHT_SLOW = 480
private const val MAX_CACHE_ENTRIES = 24
private const val CACHE_TTL_MS = 30L * 60L * 1000L
private const val RESOLVE_TIMEOUT_MS = 10_000L
private const val HTTP_CONNECT_TIMEOUT_SECS = 8L
private const val HTTP_READ_TIMEOUT_SECS = 12L
private const val HTTP_TOO_MANY_REQUESTS = 429

internal data class VideoCandidate(
    val url: String,
    val height: Int,
    val codec: String?,
    val formatSuffix: String?,
    val bitrate: Int,
    val fps: Int,
)

internal data class AudioCandidate(
    val url: String,
    val codec: String?,
    val formatSuffix: String?,
    val averageBitrate: Int,
)

internal data class ResolvedTrailer(
    val videoId: String,
    val videoUrl: String,
    val audioUrl: String?,
    val isMuxed: Boolean = audioUrl == null,
)

/** Everything one video offers, as NewPipeExtractor listed it; the hero and the trailer screen pick from it. */
internal data class TrailerStreams(
    val videoId: String,
    val videoOnly: List<VideoCandidate>,
    val audio: List<AudioCandidate>,
    val muxed: List<VideoCandidate>,
)

/**
 * The picture heights a trailer can play at on the TV, best first: H.264/VP9 video-only streams when there
 * is an audio stream to go with them, and muxed streams; never AV1, never above 1080p.
 */
internal fun trailerQualities(streams: TrailerStreams): List<Int> {
    val withAudio = if (selectBestAudio(streams.audio) != null) {
        streams.videoOnly.filter { isPlayableTvVideo(it) && (isH264(it) || isVp9(it)) }
    } else {
        emptyList()
    }
    return (withAudio + streams.muxed.filter(::isPlayableTvVideo)).map { it.height }.distinct().sortedDescending()
}

/**
 * The best streams at or below [maxHeight] (the trailer screen's pick: by height first, then H.264 over
 * VP9, then frame rate and bitrate), with audio. Below the lowest offered height, the lowest one.
 */
internal fun selectTrailerForHeight(streams: TrailerStreams, maxHeight: Int): ResolvedTrailer? {
    val audio = selectBestAudio(streams.audio)
    val videoOnly = if (audio != null) streams.videoOnly.filter { isPlayableTvVideo(it) && (isH264(it) || isVp9(it)) } else emptyList()
    val muxed = streams.muxed.filter(::isPlayableTvVideo)
    val order = compareBy<VideoCandidate>({ it.height }, { if (isH264(it)) 1 else 0 }, { if (it.fps in 1..60) 1 else 0 }, { it.bitrate })
    val all = videoOnly + muxed
    val pick = all.filter { it.height <= maxHeight }.maxWithOrNull(order)
        ?: all.minWithOrNull(compareBy<VideoCandidate> { it.height }.thenByDescending { it.bitrate })
        ?: return null
    return if (pick in videoOnly && audio != null) {
        ResolvedTrailer(streams.videoId, pick.url, audio.url, isMuxed = false)
    } else {
        ResolvedTrailer(streams.videoId, pick.url, audioUrl = null, isMuxed = true)
    }
}

/** Thread-safe LRU cache with TTL expiry and explicit eviction on playback/HTTP errors. */
internal class TrailerStreamCache(
    private val maxEntries: Int = MAX_CACHE_ENTRIES,
    private val ttlMs: Long = CACHE_TTL_MS,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private data class Entry(val value: ResolvedTrailer, val storedAtMs: Long)

    private val map = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?): Boolean =
            size > maxEntries
    }

    @Synchronized
    fun get(cacheKey: String): ResolvedTrailer? {
        val entry = map[cacheKey] ?: return null
        if (clockMs() - entry.storedAtMs >= ttlMs) {
            map.remove(cacheKey)
            return null
        }
        return entry.value
    }

    @Synchronized
    fun put(resolved: ResolvedTrailer, cacheKey: String = resolved.videoId) {
        map[cacheKey] = Entry(resolved, clockMs())
    }

    @Synchronized
    fun evict(videoId: String) {
        map.entries.removeAll { it.key == videoId || it.value.value.videoId == videoId }
    }

    @Synchronized
    fun clear() {
        map.clear()
    }
}

/** Maps a measured bandwidth estimate (bps) to the target max video height (1080 / 720 / 480). */
internal fun targetMaxHeightForBitrate(estimatedBitrateBps: Long): Int = when {
    estimatedBitrateBps <= 0L || estimatedBitrateBps >= BITRATE_FAST_THRESHOLD_BPS -> MAX_TRAILER_HEIGHT_FAST
    estimatedBitrateBps >= BITRATE_MEDIUM_THRESHOLD_BPS -> MAX_TRAILER_HEIGHT_MEDIUM
    else -> MAX_TRAILER_HEIGHT_SLOW
}

/**
 * Picks Fire-TV-friendly hero trailer streams automatically sized to [estimatedBitrateBps] with guaranteed audio:
 * 1. H.264/AVC (`avc1`/`mp4`) video-only matching target tier (`<= 1080p` / `<= 720p` / `<= 480p`) + best audio (`m4a` -> `webma`/`opus` -> any).
 * 2. VP9 (`vp9`/`vp09`) video-only matching target tier + best audio (strictly excluding AV1).
 * 3. Playable muxed fallback matching target tier (preferring H.264/`mp4`, strictly excluding AV1).
 * Video-only streams are NEVER returned without a valid audio stream.
 */
internal fun selectBestTrailerStreams(
    videoId: String,
    videoOnly: List<VideoCandidate>,
    audio: List<AudioCandidate>,
    muxed: List<VideoCandidate>,
    estimatedBitrateBps: Long = BITRATE_FAST_THRESHOLD_BPS,
): ResolvedTrailer? {
    val targetMaxHeight = targetMaxHeightForBitrate(estimatedBitrateBps)
    val safeVideoOnly = videoOnly.filter(::isPlayableTvVideo)
    val bestAudio = selectBestAudio(audio)
    if (bestAudio != null) {
        val avc = selectVideoForTargetHeight(safeVideoOnly.filter(::isH264), targetMaxHeight)
        if (avc != null) return ResolvedTrailer(videoId, avc.url, bestAudio.url, isMuxed = false)
        val vp9 = selectVideoForTargetHeight(safeVideoOnly.filter(::isVp9), targetMaxHeight)
        if (vp9 != null) return ResolvedTrailer(videoId, vp9.url, bestAudio.url, isMuxed = false)
    }

    val safeMuxed = muxed.filter(::isPlayableTvVideo)
    val fallbackMuxed = selectVideoForTargetHeight(safeMuxed.filter(::isH264), targetMaxHeight)
        ?: selectVideoForTargetHeight(safeMuxed, targetMaxHeight)
    return fallbackMuxed?.let { ResolvedTrailer(videoId, it.url, audioUrl = null, isMuxed = true) }
}

private fun selectVideoForTargetHeight(
    candidates: List<VideoCandidate>,
    targetMaxHeight: Int,
): VideoCandidate? =
    candidates.filter { it.height <= targetMaxHeight }.maxWithOrNull(VIDEO_QUALITY_ORDER)
        ?: candidates.minWithOrNull(compareBy<VideoCandidate> { it.height }.thenByDescending { it.bitrate })

private fun isPlayableTvVideo(candidate: VideoCandidate): Boolean {
    if (candidate.url.isBlank() || candidate.height !in 1..MAX_TRAILER_HEIGHT) return false
    return !isAv1(candidate.codec)
}

private fun isAv1(codec: String?): Boolean {
    val c = codec?.lowercase().orEmpty()
    return c.startsWith("av01") || c.startsWith("av1")
}

private fun isH264(candidate: VideoCandidate): Boolean {
    val codec = candidate.codec?.lowercase().orEmpty()
    if (codec.contains("avc") || codec.contains("h264")) return true
    return codec.isBlank() && candidate.formatSuffix.equals("mp4", ignoreCase = true)
}

private fun isVp9(candidate: VideoCandidate): Boolean {
    val codec = candidate.codec?.lowercase().orEmpty()
    if (codec.contains("vp9") || codec.contains("vp09")) return true
    return codec.isBlank() && candidate.formatSuffix.equals("webm", ignoreCase = true)
}

private fun isM4aAudio(candidate: AudioCandidate): Boolean {
    val codec = candidate.codec?.lowercase().orEmpty()
    if (codec.isNotBlank()) return codec.contains("mp4a") || codec.contains("aac")
    return candidate.formatSuffix.equals("m4a", ignoreCase = true)
}

private fun isWebmOpusAudio(candidate: AudioCandidate): Boolean {
    val codec = candidate.codec?.lowercase().orEmpty()
    val suffix = candidate.formatSuffix?.lowercase().orEmpty()
    return codec.contains("opus") || suffix.startsWith("webm") || suffix == "weba"
}

private fun selectBestAudio(audio: List<AudioCandidate>): AudioCandidate? {
    val usable = audio.filter { it.url.isNotBlank() }
    return usable.filter(::isM4aAudio).maxByOrNull { it.averageBitrate }
        ?: usable.filter(::isWebmOpusAudio).maxByOrNull { it.averageBitrate }
        ?: usable.maxByOrNull { it.averageBitrate }
}

private val VIDEO_QUALITY_ORDER = compareBy<VideoCandidate>(
    { it.height },
    { if (it.fps in 1..60) 1 else 0 },
    { it.bitrate },
)

/**
 * Resolves YouTube trailer IDs to native Media3-playable URLs via NewPipeExtractor on IO threads.
 * Shares one [OkHttpClient] with Media3's `OkHttpDataSource.Factory` so User-Agent and timeouts
 * match between extraction and streaming.
 */
internal object YouTubeStreamResolver {
    @Volatile
    private var initialized = false

    val trailerHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(HTTP_CONNECT_TIMEOUT_SECS, TimeUnit.SECONDS)
            .readTimeout(HTTP_READ_TIMEOUT_SECS, TimeUnit.SECONDS)
            .writeTimeout(HTTP_CONNECT_TIMEOUT_SECS, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor { chain ->
                val req = chain.request()
                val withUa = if (req.header("User-Agent") == null) {
                    req.newBuilder().header("User-Agent", TRAILER_USER_AGENT).build()
                } else {
                    req
                }
                chain.proceed(withUa)
            }
            .build()
    }

    private val cache = TrailerStreamCache()

    /** Per-video stream lists with the time they were read, oldest dropped past [MAX_CACHE_ENTRIES]. */
    private val streamsCache = object : LinkedHashMap<String, Pair<Long, TrailerStreams>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, TrailerStreams>>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    fun evict(videoId: String) {
        if (videoId.isBlank()) return
        cache.evict(videoId)
        synchronized(streamsCache) { streamsCache.remove(videoId.trim()) }
    }

    suspend fun resolve(
        videoId: String,
        estimatedBitrateBps: Long = BITRATE_FAST_THRESHOLD_BPS,
        timeoutMs: Long = RESOLVE_TIMEOUT_MS,
    ): ResolvedTrailer? {
        val cleanId = videoId.trim()
        if (cleanId.isEmpty()) return null
        val targetMaxHeight = targetMaxHeightForBitrate(estimatedBitrateBps)
        val cacheKey = "$cleanId@$targetMaxHeight"
        cache.get(cacheKey)?.let { return it }
        val found = streams(cleanId, timeoutMs) ?: return null
        val resolved = selectBestTrailerStreams(
            videoId = cleanId,
            videoOnly = found.videoOnly,
            audio = found.audio,
            muxed = found.muxed,
            estimatedBitrateBps = estimatedBitrateBps,
        )
        return resolved?.also { cache.put(it, cacheKey) }
    }

    /**
     * Every stream NewPipeExtractor lists for [videoId], read once and kept [CACHE_TTL_MS] (a playback or
     * HTTP error drops it through [evict]). Null when the video cannot be read in [timeoutMs].
     */
    suspend fun streams(videoId: String, timeoutMs: Long = RESOLVE_TIMEOUT_MS): TrailerStreams? {
        val cleanId = videoId.trim()
        if (cleanId.isEmpty()) return null
        synchronized(streamsCache) {
            streamsCache[cleanId]?.let { (at, value) ->
                if (System.currentTimeMillis() - at < CACHE_TTL_MS) return value
                streamsCache.remove(cleanId)
            }
        }
        return withContext(Dispatchers.IO) {
            withTimeoutOrNull(timeoutMs) {
                try {
                    ensureInitialized()
                    val info = StreamInfo.getInfo(ServiceList.YouTube, "$YOUTUBE_WATCH_PREFIX$cleanId")
                    TrailerStreams(
                        videoId = cleanId,
                        videoOnly = info.videoOnlyStreams.mapNotNull { toVideoCandidate(it, requireMuxed = false) },
                        audio = info.audioStreams.mapNotNull(::toAudioCandidate),
                        muxed = info.videoStreams.mapNotNull { toVideoCandidate(it, requireMuxed = true) },
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
            }
        }?.also { synchronized(streamsCache) { streamsCache[cleanId] = System.currentTimeMillis() to it } }
    }

    private fun ensureInitialized() {
        if (initialized) return
        synchronized(this) {
            if (!initialized) {
                NewPipe.init(OkHttpNewPipeDownloader(trailerHttpClient))
                initialized = true
            }
        }
    }

    private fun toVideoCandidate(stream: VideoStream, requireMuxed: Boolean): VideoCandidate? {
        if (!stream.isUrl) return null
        if (requireMuxed && stream.isVideoOnly) return null
        val url = stream.content.orEmpty()
        if (url.isBlank()) return null
        return VideoCandidate(
            url = url,
            height = stream.height,
            codec = stream.codec,
            formatSuffix = stream.format?.suffix,
            bitrate = stream.bitrate,
            fps = stream.fps,
        )
    }

    private fun toAudioCandidate(stream: AudioStream): AudioCandidate? {
        if (!stream.isUrl) return null
        val url = stream.content.orEmpty()
        if (url.isBlank()) return null
        return AudioCandidate(
            url = url,
            codec = stream.codec,
            formatSuffix = stream.format?.suffix,
            averageBitrate = stream.averageBitrate,
        )
    }
}

private class OkHttpNewPipeDownloader(
    private val client: OkHttpClient,
) : Downloader() {
    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: Request): Response {
        val body = request.dataToSend()?.toRequestBody(null)
        val builder = okhttp3.Request.Builder()
            .method(request.httpMethod(), body)
            .url(request.url())
            .header("User-Agent", TRAILER_USER_AGENT)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { value -> builder.addHeader(name, value) }
        }
        client.newCall(builder.build()).execute().use { response ->
            if (response.code == HTTP_TOO_MANY_REQUESTS) {
                throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            }
            val responseBody = response.body.string()
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                responseBody,
                response.request.url.toString(),
            )
        }
    }
}
