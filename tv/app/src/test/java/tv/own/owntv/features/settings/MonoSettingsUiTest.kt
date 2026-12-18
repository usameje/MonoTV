package tv.own.owntv.features.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.settings.mono.monoThemeLabelRes
import tv.own.owntv.features.shell.components.SettingsGroup
import tv.own.owntv.ui.shared.theme.MonoThemeId

class MonoSettingsUiTest {

    @Test
    fun `every MonoThemeId has a distinct non-zero string resource`() {
        val ids = MonoThemeId.entries.map { monoThemeLabelRes(it) }
        assertEquals(6, ids.size)
        assertTrue(ids.all { it != 0 })
        assertEquals(6, ids.toSet().size)
    }

    @Test
    fun `SettingsGroup ordinals stay aligned with More Settings cards and Language link`() {
        assertEquals(12, SettingsGroup.entries.size)
        assertEquals(0, SettingsGroup.QUICK.ordinal)
        assertEquals(1, SettingsGroup.PROFILE.ordinal)
        assertEquals(2, SettingsGroup.SOURCES.ordinal)
        assertEquals(3, SettingsGroup.APPEARANCE.ordinal)
        assertEquals(11, SettingsGroup.APP.ordinal)
    }
}
