package tv.own.owntv.player

import android.content.Context
import android.os.Looper
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.player.PlayerBudget
import tv.own.owntv.core.player.SurroundMode
import tv.own.owntv.core.player.VodEngineStore
import tv.own.owntv.core.settings.LiveBuffer
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SubtitleStyle
import tv.own.owntv.core.theme.AppFontFamily

/**
 * Unit tests for [MpvSettingsBinder]: subtitle style resolution (custom overrides vs stock mpv
 * defaults), audio-channel & s16/48kHz pinning under AUTO/SURROUND/STEREO, live vs VOD buffer
 * options, language clearing (`alang`/`slang`), and audio delay mirroring.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MpvConfiguratorTest {
    private lateinit var app: Context
    private lateinit var settings: SettingsRepository
    private lateinit var scope: CoroutineScope
    private lateinit var core: FakeMpvCore
    private lateinit var directRender: MutableStateFlow<Boolean>
    private lateinit var audioDelayMs: MutableStateFlow<Int>
    private lateinit var seekStepMs: MutableStateFlow<Long>
    private var initialized = true
    private var isLive = false
    private var budget: PlayerBudget? = null
    private var usedTrimmedProbe = false
    private var reloadCount = 0
    private lateinit var binder: MpvSettingsBinder

    @Before
    fun setUp() {
        AudioOutputPolicy.clearLatch()
        LiveStreamQuirks.clearForTest()
        app = RuntimeEnvironment.getApplication()
        val localeStore = LocaleStore.from(app)
        settings = SettingsRepository(app, localeStore)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        core = FakeMpvCore()
        directRender = MutableStateFlow(false)
        audioDelayMs = MutableStateFlow(0)
        seekStepMs = MutableStateFlow(10_000L)
        initialized = true
        isLive = false
        budget = PlayerBudget.of(app)
        usedTrimmedProbe = false
        reloadCount = 0
        binder = MpvSettingsBinder(
            context = app,
            settings = settings,
            connectivity = ConnectivityObserver(app),
            vodEngineStore = VodEngineStore(app, inert()),
            scope = scope,
            directRender = directRender,
            audioDelayMs = audioDelayMs,
            seekStepMs = seekStepMs,
            isInitialized = { initialized },
            isLiveContent = { isLive },
            surfaceAttached = { true },
            lowSpecDevice = { false },
            playerBudget = { budget },
            cacheTrimmed = { false },
            item = { ItemState() },
            exoActive = { false },
            exoEngine = { null },
            setUsedTrimmedProbe = { usedTrimmedProbe = it },
            mpvAsync = { block -> core.block() },
            reloadCurrentInPlace = { reloadCount++ },
            rebuildExoInPlace = {},
            applyMpvVideoQuality = {},
            resumeLiveOnNetworkBack = {},
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
        AudioOutputPolicy.clearLatch()
    }

    @Test
    fun subtitleStyleMasterOffRestoresStockMpvDefaults() {
        binder.subStyleOn = false
        binder.subScale = 1.4
        binder.subFont = AppFontFamily.MONOSPACE
        binder.subColorHex = "#FFFF00"
        binder.subBgOpacity = 75
        binder.subPosition = SubtitleStyle.Position.TOP_LEFT

        with(binder) { core.applySubtitleStyle() }

        assertFalse(binder.subStyleOverridesAss())
        assertEquals(MpvSettingsBinder.MPV_DEFAULT_SUB_SCALE, core.getPropertyDouble("sub-scale")!!, 0.0001)
        assertEquals(MpvSettingsBinder.MPV_DEFAULT_SUB_FONT, core.getPropertyString("sub-font"))
        assertEquals(MpvSettingsBinder.MPV_DEFAULT_SUB_COLOR, core.getPropertyString("sub-color"))
        assertEquals(MpvSettingsBinder.MPV_DEFAULT_SUB_BACK_COLOR, core.getPropertyString("sub-back-color"))
        assertEquals(SubtitleStyle.mpvSubPos(SubtitleStyle.Position.DEFAULT), core.getPropertyInt("sub-pos"))
        assertEquals(SubtitleStyle.mpvAlignX(SubtitleStyle.Position.DEFAULT), core.getPropertyString("sub-align-x"))
        assertEquals("yes", core.getPropertyString("sub-ass-override"))
    }

    @Test
    fun subtitleStyleCustomOverridesPushValuesAndRestoreIndividualDefaults() {
        binder.subStyleOn = true
        binder.subScale = 1.35
        binder.subFont = AppFontFamily.MONOSPACE
        binder.subColorHex = "#FFFF00"
        binder.subBgOpacity = 50
        binder.subPosition = SubtitleStyle.Position.TOP_LEFT

        with(binder) { core.applySubtitleStyle() }

        assertTrue(binder.subStyleOverridesAss())
        assertEquals(1.35, core.getPropertyDouble("sub-scale")!!, 0.0001)
        assertEquals(AppFontFamily.MONOSPACE.mpvFamilyName, core.getPropertyString("sub-font"))
        assertEquals(SubtitleStyle.mpvColor("#FFFF00"), core.getPropertyString("sub-color"))
        assertEquals(SubtitleStyle.mpvBackColor(50), core.getPropertyString("sub-back-color"))
        assertEquals(SubtitleStyle.mpvSubPos(SubtitleStyle.Position.TOP_LEFT), core.getPropertyInt("sub-pos"))
        assertEquals(SubtitleStyle.mpvAlignX(SubtitleStyle.Position.TOP_LEFT), core.getPropertyString("sub-align-x"))
        assertEquals("force", core.getPropertyString("sub-ass-override"))

        // Returning individual options to Default restores mpv defaults while keeping scale.
        binder.subFont = null
        binder.subColorHex = SubtitleStyle.COLOR_DEFAULT
        binder.subBgOpacity = SubtitleStyle.OPACITY_DEFAULT
        binder.subPosition = SubtitleStyle.Position.DEFAULT

        with(binder) { core.applySubtitleStyle() }

        assertFalse(binder.subStyleOverridesAss())
        assertEquals(1.35, core.getPropertyDouble("sub-scale")!!, 0.0001)
        assertEquals(MpvSettingsBinder.MPV_DEFAULT_SUB_FONT, core.getPropertyString("sub-font"))
        assertEquals(MpvSettingsBinder.MPV_DEFAULT_SUB_COLOR, core.getPropertyString("sub-color"))
        assertEquals(MpvSettingsBinder.MPV_DEFAULT_SUB_BACK_COLOR, core.getPropertyString("sub-back-color"))
        assertEquals("yes", core.getPropertyString("sub-ass-override"))
    }

    @Test
    fun audioChannelsAndS16PinFollowAutoSurroundAndStereo() {
        val b = budget!!

        binder.surroundMode = SurroundMode.AUTO
        val autoCore = FakeMpvCore()
        with(binder) { autoCore.applyInitOptions(b, audioItem = false, subtitleFontsDir = null) }
        assertTrue(binder.multichannelAllowed())
        assertEquals("s16", autoCore.getPropertyString("audio-format"))
        assertEquals("48000", autoCore.getPropertyString("audio-samplerate"))

        binder.surroundMode = SurroundMode.SURROUND
        val surroundCore = FakeMpvCore()
        with(binder) { surroundCore.applyInitOptions(b, audioItem = false, subtitleFontsDir = null) }
        assertTrue(binder.multichannelAllowed())
        assertEquals("s16", surroundCore.getPropertyString("audio-format"))
        assertEquals("48000", surroundCore.getPropertyString("audio-samplerate"))

        binder.surroundMode = SurroundMode.STEREO
        val stereoCore = FakeMpvCore()
        with(binder) { stereoCore.applyInitOptions(b, audioItem = false, subtitleFontsDir = null) }
        assertFalse(binder.multichannelAllowed())
        assertEquals("stereo", stereoCore.getPropertyString("audio-channels"))
        assertNull(stereoCore.getPropertyString("audio-format"))
        assertEquals("0", stereoCore.getPropertyString("audio-samplerate"))

        // Session stereo latch forces stereo even under AUTO.
        binder.surroundMode = SurroundMode.AUTO
        AudioOutputPolicy.latchStereo("test")
        assertFalse(binder.multichannelAllowed())
        assertEquals("stereo", binder.audioChannelsValue())
    }

    @Test
    fun probeProfileAppliesLiveVsVodBufferOptions() {
        isLive = true
        binder.liveBufferSecs = 6
        binder.livePrerollSecs = 2
        with(binder) { core.applyProbeProfile("http://example.test/live/101.ts") }
        val expectedLive = MpvLiveBuffer.resolve(6, 2, budget!!)
        assertTrue(usedTrimmedProbe)
        assertEquals(expectedLive.readahead, core.getPropertyString("demuxer-readahead-secs"))
        assertEquals(expectedLive.cache, core.getPropertyString("cache-secs"))

        // Playlist override outranks global liveBufferSecs.
        binder.liveBufferOverride = LiveBuffer.Override(12)
        with(binder) { core.applyProbeProfile("http://example.test/live/101.ts") }
        val expectedOverride = MpvLiveBuffer.resolve(12, 2, budget!!)
        assertEquals(expectedOverride.readahead, core.getPropertyString("demuxer-readahead-secs"))
        assertEquals(expectedOverride.cache, core.getPropertyString("cache-secs"))

        // VOD uses full probe (never trimmed) and keeps budget defaults when film buffer is 0.
        isLive = false
        val vodCore = FakeMpvCore()
        with(binder) { vodCore.applyProbeProfile("http://example.test/movie.mkv") }
        assertFalse(usedTrimmedProbe)
        assertEquals(budget!!.readaheadSecs, vodCore.getPropertyString("demuxer-readahead-secs"))
        assertEquals(budget!!.cacheSecs, vodCore.getPropertyString("cache-secs"))
    }

    @Test
    fun clearingPreferredLanguagesWritesEmptyStringsToMpv() {
        binder.startCollectors()
        runBlocking {
            settings.setPreferredAudioLang("eng")
            settings.setPreferredSubLang("fra")
        }
        idleUntil {
            core.getPropertyString("alang") == "eng,en" &&
                core.getPropertyString("slang") == "fra,fre,fr" &&
                core.getPropertyString("subs-with-matching-audio") == "yes"
        }
        assertEquals("eng,en", core.getPropertyString("alang"))
        assertEquals("fra,fre,fr", core.getPropertyString("slang"))
        assertEquals("yes", core.getPropertyString("subs-with-matching-audio"))

        runBlocking {
            settings.setPreferredAudioLang("")
            settings.setPreferredSubLang("")
        }
        idleUntil {
            core.getPropertyString("alang") == "" &&
                core.getPropertyString("slang") == "" &&
                core.getPropertyString("subs-with-matching-audio") == "no"
        }
        assertEquals("", core.getPropertyString("alang"))
        assertEquals("", core.getPropertyString("slang"))
        assertEquals("no", core.getPropertyString("subs-with-matching-audio"))
    }

    @Test
    fun audioDelayMirrorsToHudFlowExoClockAndMpvProperty() {
        binder.outputAudioDelayMs = 40
        binder.applyAudioDelay(-150)

        assertEquals(-150, audioDelayMs.value)
        assertEquals(-110, binder.exoAudioDelay.delayMs)
        assertEquals(-0.11, binder.audioDelaySec, 0.0001)
        assertEquals(-0.11, core.getPropertyDouble("audio-delay")!!, 0.0001)
    }

    private fun idleUntil(timeoutMs: Long = 2_000L, predicate: () -> Boolean) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            if (predicate() || System.nanoTime() >= deadline) return
            Thread.sleep(10L)
        }
    }

    private inline fun <reified T : Any> inert(): T = Proxy.newProxyInstance(
        T::class.java.classLoader,
        arrayOf(T::class.java),
    ) { _, m, _ ->
        when (m.returnType) {
            Boolean::class.javaPrimitiveType -> false
            Int::class.javaPrimitiveType -> 0
            Long::class.javaPrimitiveType -> 0L
            Flow::class.java -> emptyFlow<Any>()
            else -> null
        }
    } as T
}
