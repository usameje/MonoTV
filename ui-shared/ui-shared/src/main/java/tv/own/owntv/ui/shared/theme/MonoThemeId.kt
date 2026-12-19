package tv.own.owntv.ui.shared.theme

import java.util.Locale

/**
 * MonoTV's built-in themes matching `brand/themes.json`.
 */
enum class MonoThemeId(val slug: String) {
    MIDNIGHT("midnight"),
    GRAPHITE("graphite"),
    VIOLET("violet"),
    EMERALD("emerald"),
    AMBER("amber"),
    ROSE("rose"),
    ;

    companion object {
        /** Resolves [slug] case-insensitively, falling back to [MIDNIGHT] when unset or unknown. */
        fun fromSlug(slug: String?): MonoThemeId {
            val normalized = slug?.trim()?.lowercase(Locale.ROOT) ?: return MIDNIGHT
            return entries.firstOrNull { it.slug == normalized } ?: MIDNIGHT
        }
    }
}
