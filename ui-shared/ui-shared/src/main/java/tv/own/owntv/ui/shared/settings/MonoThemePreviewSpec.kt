package tv.own.owntv.ui.shared.settings

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoThemeId

/**
 * Preview palette data for one built-in Mono theme, used by the Settings Appearance theme picker
 * and icon/banner live previews across TV and Mobile.
 */
@Immutable
data class MonoThemePreviewSpec(
    val id: MonoThemeId,
    val darkBackground: Color,
    val darkSurface: Color,
    val darkSurfaceVariant: Color,
    val darkAccent: Color,
    val darkOnBackground: Color,
    val lightBackground: Color,
    val lightAccent: Color,
)

/** Catalog and stepping helpers for [MonoThemePreviewSpec]. */
object MonoThemePreviews {
    val all: List<MonoThemePreviewSpec> = MonoThemeId.entries.map { id ->
        val dark = MonoPalettes.dark(id)
        val light = MonoPalettes.light(id)
        MonoThemePreviewSpec(
            id = id,
            darkBackground = dark.background,
            darkSurface = dark.surface,
            darkSurfaceVariant = dark.surfaceVariant,
            darkAccent = dark.accent,
            darkOnBackground = dark.onBackground,
            lightBackground = light.background,
            lightAccent = light.accent,
        )
    }

    private val byId: Map<MonoThemeId, MonoThemePreviewSpec> = all.associateBy { it.id }

    fun of(id: MonoThemeId): MonoThemePreviewSpec = byId.getValue(id)

    /** Cycles through [MonoThemeId.entries] by [delta], wrapping cleanly in either direction. */
    fun step(current: MonoThemeId, delta: Int): MonoThemeId {
        val entries = MonoThemeId.entries
        val index = entries.indexOf(current).coerceAtLeast(0)
        return entries[(index + delta).mod(entries.size)]
    }
}
