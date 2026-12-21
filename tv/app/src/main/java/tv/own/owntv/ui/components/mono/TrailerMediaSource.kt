package tv.own.owntv.ui.components.mono

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource

/** Bounded Range chunk size (2 MB) that completes before YouTube's googlevideo.com throttle kicks in. */
internal const val YOUTUBE_CHUNK_SIZE_BYTES = 2L * 1024L * 1024L
private const val HTTP_RANGE_NOT_SATISFIABLE = 416

/**
 * The Media3 source for a resolved trailer, shared by the hero preview and the full-screen trailer: the
 * resolver's own HTTP client (same User-Agent as the extraction) behind [ChunkedYouTubeDataSource], and
 * separate video + audio streams merged into one. Null when a video-only stream has no audio.
 * A [caption] goes along as a TTML or WebVTT side track, selected by default (Media3's own subtitle path, parsed
 * while it loads).
 */
internal fun buildTrailerMediaSource(trailer: ResolvedTrailer, caption: CaptionCandidate? = null): MediaSource? {
    val upstreamFactory = OkHttpDataSource.Factory(YouTubeStreamResolver.trailerHttpClient)
    val dataSourceFactory: DataSource.Factory = ChunkedYouTubeDataSource.Factory(upstreamFactory)
    val progressiveFactory = ProgressiveMediaSource.Factory(dataSourceFactory)
    val videoSource = if (caption == null) {
        progressiveFactory.createMediaSource(MediaItem.fromUri(trailer.videoUrl))
    } else {
        val subtitle = MediaItem.SubtitleConfiguration.Builder(Uri.parse(caption.url))
            .setMimeType(caption.mimeType)
            .setLanguage(caption.languageTag)
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        DefaultMediaSourceFactory(dataSourceFactory).createMediaSource(
            MediaItem.Builder().setUri(trailer.videoUrl).setSubtitleConfigurations(listOf(subtitle)).build(),
        )
    }
    val audioUrl = trailer.audioUrl?.takeIf { it.isNotBlank() }
    if (audioUrl == null) {
        return if (trailer.isMuxed) videoSource else null
    }
    val audioSource = progressiveFactory.createMediaSource(MediaItem.fromUri(audioUrl))
    return MergingMediaSource(true, true, videoSource, audioSource)
}

internal fun isGoogleVideoHost(host: String?): Boolean {
    val normalized = host?.lowercase().orEmpty()
    return normalized == "googlevideo.com" || normalized.endsWith(".googlevideo.com")
}

internal fun computeNextChunkLength(
    position: Long,
    remainingRequestLength: Long,
    totalResourceLength: Long,
    chunkSizeBytes: Long = YOUTUBE_CHUNK_SIZE_BYTES,
): Long {
    var target = chunkSizeBytes
    if (remainingRequestLength != C.LENGTH_UNSET.toLong()) {
        if (remainingRequestLength <= 0L) return 0L
        target = minOf(target, remainingRequestLength)
    }
    if (totalResourceLength != C.LENGTH_UNSET.toLong()) {
        val remainingInResource = totalResourceLength - position
        if (remainingInResource <= 0L) return 0L
        target = minOf(target, remainingInResource)
    }
    return target
}

internal fun parseContentRangeTotalLength(contentRangeHeader: String?): Long {
    if (contentRangeHeader.isNullOrBlank()) return C.LENGTH_UNSET.toLong()
    val slash = contentRangeHeader.lastIndexOf('/')
    if (slash < 0 || slash == contentRangeHeader.lastIndex) return C.LENGTH_UNSET.toLong()
    val total = contentRangeHeader.substring(slash + 1).trim().toLongOrNull() ?: return C.LENGTH_UNSET.toLong()
    return if (total > 0L) total else C.LENGTH_UNSET.toLong()
}

/**
 * Splits YouTube `googlevideo.com` progressive reads into bounded HTTP Range chunks so each
 * request completes before YouTube's per-request throttle kicks in (NewPipe / SmartTube pattern).
 */
private class ChunkedYouTubeDataSource(
    private val upstream: DataSource,
    private val chunkSizeBytes: Long = YOUTUBE_CHUNK_SIZE_BYTES,
) : DataSource {

    class Factory(
        private val upstreamFactory: DataSource.Factory,
        private val chunkSizeBytes: Long = YOUTUBE_CHUNK_SIZE_BYTES,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            ChunkedYouTubeDataSource(upstreamFactory.createDataSource(), chunkSizeBytes)
    }

    private var baseDataSpec: DataSpec? = null
    private var currentPosition = 0L
    private var remainingRequestLength = C.LENGTH_UNSET.toLong()
    private var totalResourceLength = C.LENGTH_UNSET.toLong()
    private var lastChunkRequested = 0L
    private var lastChunkOpened = 0L
    private var chunking = false
    private var upstreamOpened = false

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        baseDataSpec = dataSpec
        currentPosition = dataSpec.position
        remainingRequestLength = dataSpec.length
        totalResourceLength = C.LENGTH_UNSET.toLong()
        chunking = isGoogleVideoHost(dataSpec.uri.host)
        if (!chunking) {
            val opened = upstream.open(dataSpec)
            upstreamOpened = true
            return opened
        }
        val opened = openNextChunk()
        if (opened <= 0L) return 0L
        val contentRange = upstream.responseHeaders.entries
            .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
            ?.value?.firstOrNull()
        totalResourceLength = parseContentRangeTotalLength(contentRange)
        if (totalResourceLength == C.LENGTH_UNSET.toLong() && opened > lastChunkRequested) {
            chunking = false
            return opened
        }
        return resolveOpenedLength(dataSpec, opened)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (!chunking) return upstream.read(buffer, offset, length)
        while (true) {
            val bytesRead = upstream.read(buffer, offset, length)
            if (bytesRead != C.RESULT_END_OF_INPUT) {
                currentPosition += bytesRead
                if (remainingRequestLength != C.LENGTH_UNSET.toLong()) remainingRequestLength -= bytesRead
                return bytesRead
            }
            if (lastChunkOpened != C.LENGTH_UNSET.toLong() && lastChunkOpened < lastChunkRequested) {
                return C.RESULT_END_OF_INPUT
            }
            closeUpstreamSilently()
            if (openNextChunkSafely() <= 0L) return C.RESULT_END_OF_INPUT
        }
    }

    override fun getUri(): Uri? = upstream.uri ?: baseDataSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        closeUpstreamSilently()
        baseDataSpec = null
        chunking = false
    }

    private fun resolveOpenedLength(dataSpec: DataSpec, opened: Long): Long {
        if (totalResourceLength != C.LENGTH_UNSET.toLong()) {
            val remainingInResource = (totalResourceLength - dataSpec.position).coerceAtLeast(0L)
            return if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                minOf(dataSpec.length, remainingInResource)
            } else {
                remainingInResource
            }
        }
        return if (opened < lastChunkRequested) opened else dataSpec.length
    }

    private fun openNextChunk(): Long {
        val base = baseDataSpec ?: return 0L
        val nextLen = computeNextChunkLength(
            position = currentPosition,
            remainingRequestLength = remainingRequestLength,
            totalResourceLength = totalResourceLength,
            chunkSizeBytes = chunkSizeBytes,
        )
        if (nextLen <= 0L) return 0L
        val chunkSpec = base.buildUpon().setPosition(currentPosition).setLength(nextLen).build()
        lastChunkRequested = nextLen
        val opened = upstream.open(chunkSpec)
        upstreamOpened = true
        lastChunkOpened = opened
        return opened
    }

    private fun openNextChunkSafely(): Long = try {
        openNextChunk()
    } catch (e: HttpDataSource.InvalidResponseCodeException) {
        if (e.responseCode == HTTP_RANGE_NOT_SATISFIABLE) 0L else throw e
    } catch (e: DataSourceException) {
        if (e.reason == DataSourceException.POSITION_OUT_OF_RANGE) 0L else throw e
    }

    private fun closeUpstreamSilently() {
        if (!upstreamOpened) return
        try {
            upstream.close()
        } finally {
            upstreamOpened = false
        }
    }
}
