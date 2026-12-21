package tv.own.owntv.ui.components.mono.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.settings.SubtitleStyle

class SubtitleStylePanelTest {

    @Test
    fun aStoredScaleReadsAsTheNearestSettingsSize() {
        assertEquals(0.8f, nearestSubtitleSize(0.85f))
        assertEquals(1.0f, nearestSubtitleSize(1.1f))
        assertEquals(1.6f, nearestSubtitleSize(2.0f))
    }

    @Test
    fun aStoredTransparencyReadsAsNoneTranslucentOrSolid() {
        assertNull(subtitleBackgroundStep(SubtitleStyle.OPACITY_DEFAULT))
        assertEquals(0, subtitleBackgroundStep(10))
        assertEquals(50, subtitleBackgroundStep(60))
        assertEquals(100, subtitleBackgroundStep(90))
    }
}
