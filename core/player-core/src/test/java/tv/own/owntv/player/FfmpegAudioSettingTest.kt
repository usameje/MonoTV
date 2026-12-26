package tv.own.owntv.player

import android.content.Context
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import tv.own.owntv.core.player.FfmpegAudioSetting

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FfmpegAudioSettingTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("owntv_audio_engine", Context.MODE_PRIVATE).edit().clear().commit()
        FfmpegAudioSetting.setActiveForTesting(true)
    }

    @After
    fun tearDown() {
        context.getSharedPreferences("owntv_audio_engine", Context.MODE_PRIVATE).edit().clear().commit()
        FfmpegAudioSetting.setActiveForTesting(true)
    }

    @Test
    fun `fresh install defaults to FFmpeg audio enabled before and after load`() {
        assertTrue(FfmpegAudioSetting.active)
        assertTrue(FfmpegAudioSetting.saved(context))

        FfmpegAudioSetting.load(context)

        assertTrue(FfmpegAudioSetting.active)
        assertTrue(FfmpegAudioSetting.saved(context))
    }

    @Test
    fun `legacy stored false migrates once to true while later manual opt-out persists`() {
        val prefs = context.getSharedPreferences("owntv_audio_engine", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("ffmpeg_audio", false).commit()

        // First load migrates legacy false to true once.
        FfmpegAudioSetting.load(context)
        assertTrue(FfmpegAudioSetting.active)
        assertTrue(FfmpegAudioSetting.saved(context))

        // User manually toggles FFmpeg audio off after migration — honored on subsequent launches.
        assertTrue(FfmpegAudioSetting.save(context, false))
        assertFalse(FfmpegAudioSetting.saved(context))

        FfmpegAudioSetting.load(context)
        assertFalse(FfmpegAudioSetting.active)
        assertFalse(FfmpegAudioSetting.saved(context))
    }

    @Test
    fun `manual save before first load marks migration complete so next load honors opt-out`() {
        assertTrue(FfmpegAudioSetting.save(context, false))
        assertFalse(FfmpegAudioSetting.saved(context))

        FfmpegAudioSetting.load(context)
        assertFalse(FfmpegAudioSetting.active)
    }
}
