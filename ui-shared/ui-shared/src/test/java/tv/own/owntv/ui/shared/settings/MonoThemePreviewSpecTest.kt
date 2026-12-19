package tv.own.owntv.ui.shared.settings

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoThemeId

class MonoThemePreviewSpecTest {

    @Test
    fun fromSlugResolvesAllBuiltInThemesAndNormalizesInput() {
        for (id in MonoThemeId.entries) {
            assertEquals(id, MonoThemeId.fromSlug(id.slug))
            assertEquals(id, MonoThemeId.fromSlug("  ${id.slug.uppercase()}  "))
        }
    }

    @Test
    fun fromSlugFallsBackToMidnightWhenNullBlankOrUnknown() {
        assertEquals(MonoThemeId.MIDNIGHT, MonoThemeId.fromSlug(null))
        assertEquals(MonoThemeId.MIDNIGHT, MonoThemeId.fromSlug(""))
        assertEquals(MonoThemeId.MIDNIGHT, MonoThemeId.fromSlug("   "))
        assertEquals(MonoThemeId.MIDNIGHT, MonoThemeId.fromSlug("sepia"))
    }

    @Test
    fun previewsCoverEveryThemeAndMatchCanonicalPalettes() {
        assertEquals(MonoThemeId.entries, MonoThemePreviews.all.map { it.id })
        for (id in MonoThemeId.entries) {
            val spec = MonoThemePreviews.of(id)
            val dark = MonoPalettes.dark(id)
            val light = MonoPalettes.light(id)
            assertEquals(dark.background, spec.darkBackground)
            assertEquals(dark.surface, spec.darkSurface)
            assertEquals(dark.surfaceVariant, spec.darkSurfaceVariant)
            assertEquals(dark.accent, spec.darkAccent)
            assertEquals(dark.onBackground, spec.darkOnBackground)
            assertEquals(light.background, spec.lightBackground)
            assertEquals(light.accent, spec.lightAccent)
        }
    }

    @Test
    fun stepWrapsForwardAndBackwardAcrossAllThemes() {
        assertEquals(MonoThemeId.GRAPHITE, MonoThemePreviews.step(MonoThemeId.MIDNIGHT, 1))
        assertEquals(MonoThemeId.ROSE, MonoThemePreviews.step(MonoThemeId.MIDNIGHT, -1))
        assertEquals(MonoThemeId.MIDNIGHT, MonoThemePreviews.step(MonoThemeId.ROSE, 1))
        assertEquals(MonoThemeId.AMBER, MonoThemePreviews.step(MonoThemeId.ROSE, -1))
    }
}
