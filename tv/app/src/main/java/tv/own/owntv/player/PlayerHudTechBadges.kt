package tv.own.owntv.player

import kotlin.math.roundToInt

private val ASPECT_RATIO_REGEX = Regex("^\\d+(?:\\.\\d+)?\\s*:\\s*\\d+(?:\\.\\d+)?$")
private val FPS_NUMBER_REGEX = Regex("^(\\d+(?:\\.\\d+)?)\\s*FPS$", RegexOption.IGNORE_CASE)

/**
 * Builds clean, deduplicated stream tech badges for both ExoPlayer and mpv in logical order:
 * 1. Resolution (`8K`, `4K`, `1440p`, `1080p`, `720p`, `SD`)
 * 2. Dynamic range when HDR/DV/HLG is detected (`DV`, `HDR10+`, `HDR10`, `HDR`, `HLG`; omit SDR)
 * 3. Video codec (`HEVC`, `AV1`, `H.264`, `VP9`, `MPEG-2`)
 * 4. Frame rate (`24 FPS`, `50 FPS`, `60 FPS`)
 * 5. Audio codec & surround channels (`Atmos`, `TrueHD`, `DTS-HD`, `DTS`, `E-AC3`, `AC3`, `AAC`,
 *    `FLAC`, `Opus`, `MP2`, plus `7.1` / `5.1`)
 *
 * Aspect-ratio chips (`16:9`, `21:9`, `4:3`, etc.), bitrates, and backend tags are always omitted.
 */
internal fun buildPlayerTechBadges(
    streamInfo: List<StreamInfoRow> = emptyList(),
    chips: List<String> = emptyList(),
    videoRes: String? = null,
    videoFps: Float? = null,
    fpsChip: String? = null,
    excludeBackend: String? = null,
): List<String> {
    val video = streamInfo.firstNotNullOfOrNull { it.value as? StreamInfoValue.Video }
    val hdr = streamInfo.firstNotNullOfOrNull { it.value as? StreamInfoValue.Hdr }
    val audio = streamInfo.firstNotNullOfOrNull { it.value as? StreamInfoValue.Audio }
    val filteredChips = chips
        .map(String::trim)
        .filter { it.isNotEmpty() && !it.equals(excludeBackend, ignoreCase = true) && !isAspectRatioBadge(it) }

    val resolution = normalizeResolutionFromSize(video?.width, video?.height)
        ?: filteredChips.firstNotNullOfOrNull(::normalizeResolutionToken)
        ?: videoRes?.let(::normalizeResolutionToken)

    val dynamicRange = resolveDynamicRange(video?.codec, hdr?.mode, filteredChips)
    val videoCodec = video?.codec?.let(::normalizeVideoCodec)
        ?: filteredChips.firstNotNullOfOrNull(::normalizeVideoCodec)
    val frameRate = resolveFrameRateBadge(fpsChip, videoFps, video?.fps, filteredChips)
    val audioCodec = audio?.codec?.let(::normalizeAudioCodec)
        ?: filteredChips.firstNotNullOfOrNull(::normalizeAudioCodec)
    val audioChannels = normalizeAudioChannels(audio?.channelCount)
        ?: filteredChips.firstNotNullOfOrNull(::normalizeAudioChannelsToken)

    return buildList(6) {
        resolution?.let(::add)
        dynamicRange?.let(::add)
        videoCodec?.let(::add)
        frameRate?.let(::add)
        audioCodec?.let(::add)
        audioChannels?.let(::add)
    }.distinct()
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
        w >= 2560 || h >= 1440 -> "1440p"
        w >= 1920 || h >= 1080 -> "1080p"
        w >= 1280 || h >= 720 -> "720p"
        else -> "SD"
    }
}

private fun normalizeResolutionToken(raw: String): String? = when (raw.trim().uppercase()) {
    "8K", "4320P" -> "8K"
    "4K", "UHD", "2160P" -> "4K"
    "1440P", "QHD" -> "1440p"
    "FHD", "1080P", "1080I" -> "1080p"
    "HD", "720P" -> "720p"
    "SD", "576P", "576I", "480P", "480I", "360P" -> "SD"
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

private fun normalizeVideoCodec(raw: String): String? {
    val lower = raw.trim().lowercase()
    if (lower.isEmpty()) return null
    return when {
        "hevc" in lower || "h265" in lower || "h.265" in lower || "hev1" in lower || "hvc1" in lower || "x265" in lower -> "HEVC"
        "av01" in lower || "av1" in lower || "dav1d" in lower -> "AV1"
        "h264" in lower || "h.264" in lower || "avc" in lower || "x264" in lower -> "H.264"
        "vp9" in lower || "vp09" in lower -> "VP9"
        "mpeg2" in lower || "mpeg-2" in lower -> "MPEG-2"
        else -> null
    }
}

private fun resolveFrameRateBadge(
    fpsChip: String?,
    videoFps: Float?,
    streamInfoFps: Double?,
    chips: List<String>,
): String? {
    val explicit = fpsChip?.trim()?.takeIf { it.isNotEmpty() }
    if (explicit != null) return explicit
    val numeric = videoFps?.takeIf { it > 0f }?.roundToInt()
        ?: streamInfoFps?.takeIf { it > 0.0 }?.roundToInt()
    if (numeric != null) return "$numeric FPS"
    return chips.firstNotNullOfOrNull { chip ->
        FPS_NUMBER_REGEX.matchEntire(chip)?.groupValues?.getOrNull(1)?.toFloatOrNull()
            ?.takeIf { it > 0f }?.let { "${it.roundToInt()} FPS" }
    }
}

private fun normalizeAudioCodec(raw: String): String? {
    val lower = raw.trim().lowercase()
    if (lower.isEmpty()) return null
    return when {
        "atmos" in lower || "eac3-joc" in lower || "eac3_joc" in lower || "joc" in lower -> "Atmos"
        "truehd" in lower || "true-hd" in lower || "mlp" in lower -> "TrueHD"
        "dts-hd" in lower || "dtshd" in lower || "dts.hd" in lower -> "DTS-HD"
        "dts" in lower || lower == "dca" -> "DTS"
        "eac3" in lower || "e-ac3" in lower || "e-ac-3" in lower || "ec-3" in lower || "ec3" in lower -> "E-AC3"
        "ac3" in lower || "ac-3" in lower -> "AC3"
        "aac" in lower || "mp4a" in lower -> "AAC"
        "flac" in lower -> "FLAC"
        "opus" in lower -> "Opus"
        "mp2" in lower || "mpeg-l2" in lower -> "MP2"
        "mp3" in lower || "mpeg-l3" in lower -> "MP3"
        else -> null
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
