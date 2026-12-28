package tv.own.owntv.features.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.settings.mono.monoThemeLabelRes
import tv.own.owntv.ui.shared.theme.MonoThemeId

class MonoSettingsUiTest {

    @Test
    fun `every MonoThemeId has a distinct non-zero string resource`() {
        val ids = MonoThemeId.entries.map { monoThemeLabelRes(it) }
        assertEquals(6, ids.size)
        assertTrue(ids.all { it != 0 })
        assertEquals(6, ids.toSet().size)
    }
}
