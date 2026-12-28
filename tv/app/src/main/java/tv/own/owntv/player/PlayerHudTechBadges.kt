package tv.own.owntv.player

import kotlin.math.abs

private val ASPECT_RATIO_REGEX = Regex("^\\d+(?:\\.\\d+)?\\s*:\\s*\\d+(?:\\.\\d+)?$")
private val FPS_NUMBER_REGEX = Regex("^(\\d+(?:\\.\\d+)?)\\s*FPS$", RegexOption.IGNORE_CASE)
private val STANDARD_FPS = intArrayOf(24, 25, 30, 50, 60, 90, 120)

/**
 * Builds clean, deduplicated stream tech badges for both ExoPlayer and mpv in logical order:
 * 1. Quality (`8K`, `4K`, `FHD`, `HD`; nothing below 720p)
 * 2. Dynamic range when HDR/DV/HLG is detected (`DV`, `HDR10+`, `HDR10`, `HDR`, `HLG`; omit SDR)
 * 3. Standard frame rate (`24 FPS`, `25 FPS`, `30 FPS`, `50 FPS`, `60 FPS`, `90 FPS`, `120 FPS`)
 * 4. Surround channels (`7.1`, `5.1`; omit stereo)
 *
 * Aspect-ratio chips (`16:9`, `21:9`, `4:3`, etc.), bitrates, codecs, and backend tags are always omitted.
 */
internal fun buildPlayerTechBadges(
    streamInfo: List<StreamInfoRow> = emptyList(),
    chips: List<String> = emptyList(),
    videoRes: String? = null,
    videoFps: Float? = null,
    excludeBackend: String? = null,
): List<String> {
    val video = streamInfo.firstNotNullOfOrNull { it.value as? StreamInfoValue.Video }
    val hdr = streamInfo.firstNotNullOfOrNull { it.value as? StreamInfoValue.Hdr }
    val audio = streamInfo.firstNotNullOfOrNull { it.value as? StreamInfoValue.Audio }
    val filteredChips = chips
        .map(String::trim)
        .filter { it.isNotEmpty() && !it.equals(excludeBackend, ignoreCase = true) && !isAspectRatioBadge(it) }

    val resolution = if ((video?.width ?: 0) > 0 && (video?.height ?: 0) > 0) {
        normalizeResolutionFromSize(video?.width, video?.height)
    } else {
        filteredChips.firstNotNullOfOrNull(::normalizeResolutionToken)
            ?: videoRes?.let(::normalizeResolutionToken)
    }

    val dynamicRange = resolveDynamicRange(video?.codec, hdr?.mode, filteredChips)
    val frameRate = resolveFrameRateBadge(videoFps, video?.fps, filteredChips)
    val audioChannels = normalizeAudioChannels(audio?.channelCount)
        ?: filteredChips.firstNotNullOfOrNull(::normalizeAudioChannelsToken)

    return buildList(4) {
        resolution?.let(::add)
        dynamicRange?.let(::add)
        frameRate?.let(::add)
        audioChannels?.let(::add)
    }.distinct()
}

/** Returns the nearest standard frame rate, or null when [fps] is more than 5% away from every one. */
internal fun standardFps(fps: Float?): Int? {
    if (fps == null || fps <= 0f) return null
    val nearest = STANDARD_FPS.minByOrNull { abs(it - fps) } ?: return null
    return nearest.takeIf { abs(fps - it) <= it * 0.05f }
}

internal fun isAspectRatioBadge(token: String): Boolean =
    ASPECT_RATIO_REGEX.matches(token.trim())

private fun normalizeResolutionFromSize(width: Int?, height: Int?): String? {
    val w = width ?: 0
    val h = height ?: 0
    if (w <= 0 || h <= 0) return null
    return when {
        w >= 7680 || h >= 4320 -> "8K"
        w >= 3840 || h >= 2160 -> "4K"
        w >= 1920 || h >= 1080 -> "FHD"
        w >= 1280 || h >= 720 -> "HD"
        else -> null
    }
}

private fun normalizeResolutionToken(raw: String): String? = when (raw.trim().uppercase()) {
    "8K", "4320P" -> "8K"
    "4K", "UHD", "2160P" -> "4K"
    "1440P", "QHD", "FHD", "1080P", "1080I" -> "FHD"
    "HD", "720P" -> "HD"
    else -> null
}

private fun resolveDynamicRange(
    videoCodec: String?,
    hdrMode: StreamHdrMode?,
    chips: List<String>,
): String? {
    val codecLower = videoCodec?.lowercase().orEmpty()
    if ("dolby" in codecLower || "dvhe" in codecLower || "dvh1" in codecLower) return "DV"
    when (hdrMode) {
        StreamHdrMode.HDR10_PQ -> return "HDR10"
        StreamHdrMode.HLG -> return "HLG"
        StreamHdrMode.SDR -> return null
        null -> Unit
    }
    return chips.firstNotNullOfOrNull(::normalizeHdrToken)
}

private fun normalizeHdrToken(raw: String): String? = when (raw.trim().uppercase()) {
    "DV", "DOLBY VISION" -> "DV"
    "HDR10+" -> "HDR10+"
    "HDR10", "HDR10 (PQ)", "PQ" -> "HDR10"
    "HLG" -> "HLG"
    "HDR" -> "HDR"
    else -> null
}

private fun resolveFrameRateBadge(
    videoFps: Float?,
    streamInfoFps: Double?,
    chips: List<String>,
): String? {
    standardFps(videoFps)?.let { return "$it FPS" }
    standardFps(streamInfoFps?.toFloat())?.let { return "$it FPS" }
    return chips.firstNotNullOfOrNull { chip ->
        FPS_NUMBER_REGEX.matchEntire(chip.trim())?.groupValues?.getOrNull(1)?.toFloatOrNull()
            ?.let(::standardFps)
            ?.let { "$it FPS" }
    }
}

private fun normalizeAudioChannels(channelCount: Int?): String? = when (channelCount) {
    8 -> "7.1"
    6 -> "5.1"
    else -> null
}

private fun normalizeAudioChannelsToken(raw: String): String? = when (raw.trim()) {
    "7.1" -> "7.1"
    "5.1" -> "5.1"
    else -> null
}
