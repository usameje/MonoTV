package tv.own.owntv.player

import android.content.Context
import android.util.Log
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/**
 * Structured, greppable telemetry emitted whenever playback routes or falls back to mpv.
 *
 * Designed so real TV testing can filter `adb logcat -s MpvFallback` (and inspect exported
 * diagnostics / `PlaybackErrorLog` on automatic fallbacks) to measure every remaining dependency on
 * mpv without ever logging stream URLs, credentials, playlist names, or titles.
 */
@UnstableApi
internal object MpvFallbackLog {

    const val TAG = "MpvFallback"

    enum class Scope(val wire: String) {
        VOD("vod"),
        ARCHIVE("archive"),
        LIVE("live"),
    }

    enum class Trigger(val wire: String) {
        AUTO_FALLBACK("auto_fallback"),
        ROUTE_SETTING("route_setting"),
        ROUTE_PIN("route_pin"),
        ROUTE_LESSON("route_lesson"),
        MANUAL_TOGGLE("manual_toggle"),
    }

    enum class Reason(val wire: String) {
        CONTAINER_DEMUX("container_demux"),
        VIDEO_CODEC_UNSUPPORTED("video_codec_unsupported"),
        NO_VIDEO_FRAME("no_video_frame"),
        AUDIO_UNSUPPORTED_AFTER_FFMPEG("audio_unsupported_after_ffmpeg"),
        AUDIO_UNSUPPORTED_NO_FFMPEG("audio_unsupported_no_ffmpeg"),
        AUDIO_DECODE_OR_SINK_FAILED("audio_decode_or_sink_failed"),
        HTTP_OR_NETWORK("http_or_network"),
        SUBTITLE_REQUIREMENT("subtitle_requirement"),
        STALL_OR_TIMEOUT("stall_or_timeout"),
        USER_PIN_OR_OVERRIDE("user_pin_or_override"),
        USER_MANUAL_TOGGLE("user_manual_toggle"),
        LEARNED_PANEL_QUIRK("learned_panel_quirk"),
        OTHER("other"),
    }

    data class ExoFailureContext(
        val errorCode: Int? = null,
        val errorCodeName: String? = null,
        val httpStatus: Int? = null,
        val audioUnsupported: Boolean = false,
        val noVideoFrame: Boolean = false,
        val videoMime: String? = null,
        val videoWidth: Int = 0,
        val videoHeight: Int = 0,
        val audioMime: String? = null,
        val audioChannels: Int = 0,
        val ffmpegAvailable: Boolean = false,
        val detail: String? = null,
    ) {
        companion object {
            fun fromPlayerError(player: ExoPlayer?, error: PlaybackException): ExoFailureContext {
                val video = player?.videoFormat
                val audio = player?.audioFormat
                return ExoFailureContext(
                    errorCode = error.errorCode,
                    errorCodeName = error.errorCodeName,
                    httpStatus = PlayerErrors.httpStatusOf(error),
                    videoMime = video?.sampleMimeType,
                    videoWidth = video?.width?.takeIf { it > 0 } ?: 0,
                    videoHeight = video?.height?.takeIf { it > 0 } ?: 0,
                    audioMime = audio?.sampleMimeType,
                    audioChannels = audio?.channelCount?.takeIf { it > 0 } ?: 0,
                    ffmpegAvailable = FfmpegAudio.available,
                    detail = error.message,
                )
            }

            fun fromNoVideo(player: ExoPlayer?): ExoFailureContext {
                val video = player?.videoFormat
                val audio = player?.audioFormat
                return ExoFailureContext(
                    noVideoFrame = true,
                    videoMime = video?.sampleMimeType,
                    videoWidth = video?.width?.takeIf { it > 0 } ?: 0,
                    videoHeight = video?.height?.takeIf { it > 0 } ?: 0,
                    audioMime = audio?.sampleMimeType,
                    audioChannels = audio?.channelCount?.takeIf { it > 0 } ?: 0,
                    ffmpegAvailable = FfmpegAudio.available,
                    detail = "no_video_frame",
                )
            }

            fun fromUndecodableAudio(player: ExoPlayer?, formats: List<String?>): ExoFailureContext {
                val video = player?.videoFormat
                return ExoFailureContext(
                    errorCode = PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                    errorCodeName = PlaybackException.getErrorCodeName(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED),
                    audioUnsupported = true,
                    videoMime = video?.sampleMimeType,
                    videoWidth = video?.width?.takeIf { it > 0 } ?: 0,
                    videoHeight = video?.height?.takeIf { it > 0 } ?: 0,
                    audioMime = formats.filterNotNull().distinct().joinToString(",").ifEmpty { null },
                    ffmpegAvailable = FfmpegAudio.available,
                    detail = "no_decodable_audio",
                )
            }
        }
    }

    fun classifyVodExoFailure(failure: PlaybackFailure, ctx: ExoFailureContext?): Reason {
        if (ctx?.audioUnsupported == true) {
            return if (ctx.ffmpegAvailable) Reason.AUDIO_UNSUPPORTED_AFTER_FFMPEG else Reason.AUDIO_UNSUPPORTED_NO_FFMPEG
        }
        if (ctx?.noVideoFrame == true || failure == PlaybackFailure.AudioNoVideo) {
            return Reason.NO_VIDEO_FRAME
        }
        val code = ctx?.errorCode
        if (code != null) {
            return when (code) {
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> Reason.CONTAINER_DEMUX

                PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
                PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
                PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_WRITE_FAILED,
                PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_INIT_FAILED -> Reason.AUDIO_DECODE_OR_SINK_FAILED

                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED ->
                    if (ctx.videoMime == null && ctx.audioMime != null) Reason.AUDIO_DECODE_OR_SINK_FAILED
                    else Reason.VIDEO_CODEC_UNSUPPORTED

                PlaybackException.ERROR_CODE_TIMEOUT -> Reason.STALL_OR_TIMEOUT

                in PlaybackException.ERROR_CODE_IO_UNSPECIFIED..PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ->
                    Reason.HTTP_OR_NETWORK

                else -> if (ctx.httpStatus != null) Reason.HTTP_OR_NETWORK else Reason.OTHER
            }
        }
        return when (failure) {
            PlaybackFailure.ImageFormat, PlaybackFailure.ImageShow, PlaybackFailure.ImageSubtitleAudio ->
                Reason.SUBTITLE_REQUIREMENT
            PlaybackFailure.LostConnection, PlaybackFailure.NoInternet, PlaybackFailure.AccountInUse,
            is PlaybackFailure.StreamUnavailable -> Reason.HTTP_OR_NETWORK
            else -> Reason.OTHER
        }
    }

    fun classifyLiveReason(reasonText: String, ffmpegAvailable: Boolean): Pair<Trigger, Reason> {
        val lower = reasonText.lowercase()
        return when {
            lower.contains("compatibility mode") -> Trigger.MANUAL_TOGGLE to Reason.USER_MANUAL_TOGGLE
            lower == "mpv (pinned)" -> Trigger.ROUTE_PIN to Reason.USER_PIN_OR_OVERRIDE
            lower == "mpv (setting)" -> Trigger.ROUTE_SETTING to Reason.USER_PIN_OR_OVERRIDE
            lower.contains("panel refuses segments") || lower.contains("untrusted certificate") ->
                Trigger.ROUTE_LESSON to Reason.LEARNED_PANEL_QUIRK
            lower.contains("no decodable audio") -> Trigger.AUTO_FALLBACK to
                if (ffmpegAvailable) Reason.AUDIO_UNSUPPORTED_AFTER_FFMPEG else Reason.AUDIO_UNSUPPORTED_NO_FFMPEG
            lower.contains("no video frame") -> Trigger.AUTO_FALLBACK to Reason.NO_VIDEO_FRAME
            lower.contains("refuses exoplayer every segment") || lower.contains("portal gave no link") ||
                lower.contains("error_code_io_") || PlayerErrors.httpStatusIn(reasonText) != null ->
                Trigger.AUTO_FALLBACK to Reason.HTTP_OR_NETWORK
            lower.contains("error_code_parsing_") || lower.contains("container") || lower.contains("manifest") ->
                Trigger.AUTO_FALLBACK to Reason.CONTAINER_DEMUX
            lower.contains("error_code_audio_track_") ->
                Trigger.AUTO_FALLBACK to Reason.AUDIO_DECODE_OR_SINK_FAILED
            lower.contains("error_code_decod") || lower.contains("codec") ->
                Trigger.AUTO_FALLBACK to Reason.VIDEO_CODEC_UNSUPPORTED
            lower.contains("never opened") || lower.contains("stalled") || lower.contains("timeout") ->
                Trigger.AUTO_FALLBACK to Reason.STALL_OR_TIMEOUT
            else -> Trigger.AUTO_FALLBACK to Reason.OTHER
        }
    }

    fun formatLine(
        scope: Scope,
        trigger: Trigger,
        reason: Reason,
        code: String? = null,
        ffmpegAvailable: Boolean = false,
        video: String? = null,
        audio: String? = null,
        detail: String? = null,
    ): String {
        val safeCode = code?.takeIf { it.isNotBlank() }?.let(PlaybackErrorLog::technicalText) ?: "-"
        val safeVideo = video?.takeIf { it.isNotBlank() } ?: "-"
        val safeAudio = audio?.takeIf { it.isNotBlank() } ?: "-"
        val safeDetail = detail?.takeIf { it.isNotBlank() }?.let(PlaybackErrorLog::technicalText) ?: "-"
        return "scope=${scope.wire} trigger=${trigger.wire} reason=${reason.wire} " +
            "code=$safeCode ffmpeg=${if (ffmpegAvailable) "on" else "off"} " +
            "video=$safeVideo audio=$safeAudio detail=$safeDetail"
    }

    fun record(
        context: Context?,
        scope: Scope,
        trigger: Trigger,
        reason: Reason,
        code: String? = null,
        ffmpegAvailable: Boolean = false,
        video: String? = null,
        audio: String? = null,
        detail: String? = null,
    ): String {
        val line = formatLine(scope, trigger, reason, code, ffmpegAvailable, video, audio, detail)
        Log.w(TAG, line)
        LiveDiagnosticsLog.event("mpv_fallback $line")
        if (context != null && trigger == Trigger.AUTO_FALLBACK) {
            PlaybackErrorLog.event(
                context = context,
                engine = "ExoPlayer",
                live = scope == Scope.LIVE,
                reason = PlayerFailureReason.MPV_HANDOFF,
                detail = line,
            )
        }
        return line
    }

    fun recordVodAutoFallback(
        context: Context?,
        isArchive: Boolean,
        failure: PlaybackFailure,
        exoContext: ExoFailureContext?,
    ): String {
        val reason = classifyVodExoFailure(failure, exoContext)
        val code = exoContext?.httpStatus?.let { "HTTP_$it" } ?: exoContext?.errorCodeName ?: failure.javaClass.simpleName
        val video = exoContext?.videoMime?.let { mime ->
            if (exoContext.videoWidth > 0 && exoContext.videoHeight > 0) "$mime/${exoContext.videoWidth}x${exoContext.videoHeight}" else mime
        }
        val audio = exoContext?.audioMime?.let { mime ->
            if (exoContext.audioChannels > 0) "$mime/${exoContext.audioChannels}ch" else mime
        }
        val detail = exoContext?.detail ?: failure.toString()
        return record(
            context = context,
            scope = if (isArchive) Scope.ARCHIVE else Scope.VOD,
            trigger = Trigger.AUTO_FALLBACK,
            reason = reason,
            code = code,
            ffmpegAvailable = exoContext?.ffmpegAvailable ?: FfmpegAudio.available,
            video = video,
            audio = audio,
            detail = detail,
        )
    }

    fun recordLiveMpvStart(reasonText: String, ffmpegAvailable: Boolean = FfmpegAudio.available): String {
        val (trigger, reason) = classifyLiveReason(reasonText, ffmpegAvailable)
        val http = PlayerErrors.httpStatusIn(reasonText)?.let { "HTTP_$it" }
        return record(
            context = null, // LiveTuneController already records LIVE_FALLBACK in PlaybackErrorLog
            scope = Scope.LIVE,
            trigger = trigger,
            reason = reason,
            code = http,
            ffmpegAvailable = ffmpegAvailable,
            detail = reasonText,
        )
    }
}
