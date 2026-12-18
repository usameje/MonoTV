package tv.own.owntv.core.theme

import java.util.Locale

/**
 * Canonical slug constants and safe fallback resolution for the Mono UI palette choice.
 *
 * Kept UI-neutral in `core/` so DataStore persistence and backup validation share one source of
 * truth with `ui-shared`'s `MonoThemeId`.
 */
object MonoThemeSlug {
    const val MIDNIGHT = "midnight"
    const val GRAPHITE = "graphite"
    const val VIOLET = "violet"
    const val EMERALD = "emerald"
    const val AMBER = "amber"
    const val ROSE = "rose"

    const val DEFAULT = MIDNIGHT

    val ALL: List<String> = listOf(MIDNIGHT, GRAPHITE, VIOLET, EMERALD, AMBER, ROSE)

    /** Returns the canonical lowercase slug for [raw], or [DEFAULT] when unset or unknown. */
    fun resolve(raw: String?): String = validOrNull(raw) ?: DEFAULT

    /** Returns the canonical lowercase slug if [raw] matches a built-in theme, else null. */
    fun validOrNull(raw: String?): String? {
        val normalized = raw?.trim()?.lowercase(Locale.ROOT) ?: return null
        return normalized.takeIf { it in ALL }
    }
}
