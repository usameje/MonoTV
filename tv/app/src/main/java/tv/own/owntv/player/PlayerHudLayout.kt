package tv.own.owntv.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import tv.own.owntv.core.metadata.TitleNormalizer

/**
 * Temporary A/B layout switcher for live TV testing of the Mono Player HUD.
 * - [DIRECTION_A]: Apple TV+ × Netflix — quiet top-start VOD title + top-end clock; Live bottom-left editorial stack.
 * - [DIRECTION_B]: Prime × Netflix Unified Bottom — 100% empty top frame on both VOD and Live TV.
 */
enum class PlayerHudLayout {
    DIRECTION_A,
    DIRECTION_B,
}

/**
 * Session-scoped in-memory HUD layout choice shared across VOD and Live playback.
 * Flipping inside More switches the live HUD immediately without interrupting playback.
 */
object PlayerHudSessionLayout {
    var current by mutableStateOf(PlayerHudLayout.DIRECTION_A)

    fun toggle() {
        current = if (current == PlayerHudLayout.DIRECTION_A) {
            PlayerHudLayout.DIRECTION_B
        } else {
            PlayerHudLayout.DIRECTION_A
        }
    }
}

/** Strips raw IPTV provider prefixes (e.g. "4K-AR:", "AR:", "RAW") using the shared title normalizer. */
internal fun cleanHudTitle(raw: String?): String {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return trimmed
    return TitleNormalizer.cleanTitle(null, trimmed).ifBlank { trimmed }
}

/**
 * Plain monochrome technical spec items (e.g. "4K", "HDR10", "5.1"), deduplicated and without
 * engine prefix tags or legacy gold badge wrappers.
 */
internal fun formatTechSpecs(chips: List<String>, videoRes: String?, excludeBackend: String? = null): List<String> {
    val raw = chips.ifEmpty { listOfNotNull(videoRes) }
    val seen = LinkedHashSet<String>()
    raw.forEach { chip ->
        val cleaned = chip.trim()
        if (cleaned.isNotEmpty() && !cleaned.equals(excludeBackend, ignoreCase = true)) {
            seen.add(cleaned)
        }
    }
    return seen.toList()
}
