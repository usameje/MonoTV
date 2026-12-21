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

    @Test
    fun eachSettingShowsItsCheckedChoiceAsTheRowValue() {
        val look = SubtitleLook(size = 1.3f, background = 50, color = "#ffeb3b", position = SubtitleStyle.Position.TOP_CENTER)
        assertEquals(tv.own.owntv.R.string.settings_subtitle_large, look.valueLabel(SubtitleSetting.SIZE))
        assertEquals(tv.own.owntv.R.string.player_subtitle_background_translucent, look.valueLabel(SubtitleSetting.BACKGROUND))
        assertEquals(tv.own.owntv.R.string.settings_subtitle_color_yellow, look.valueLabel(SubtitleSetting.COLOUR))
        assertEquals(tv.own.owntv.R.string.player_subtitle_position_top, look.valueLabel(SubtitleSetting.POSITION))
    }

    @Test
    fun theDefaultLookReadsNormalAndDefaultWithOneCheckPerSetting() {
        val look = SubtitleLook()
        assertEquals(tv.own.owntv.R.string.settings_subtitle_normal, look.valueLabel(SubtitleSetting.SIZE))
        assertEquals(tv.own.owntv.R.string.settings_subtitle_default, look.valueLabel(SubtitleSetting.BACKGROUND))
        SubtitleSetting.entries.forEach { assertEquals(1, look.options(it).count { o -> o.checked }) }
    }
}
