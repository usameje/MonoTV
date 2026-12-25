package tv.own.owntv.player

import android.app.Application
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.media3.common.text.Cue
import androidx.media3.ui.SubtitleView
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.compose.KoinApplication
import org.koin.core.KoinApplication as CoreKoinApplication
import org.koin.core.context.stopKoin
import org.koin.dsl.koinConfiguration
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.di.coreModule
import tv.own.owntv.core.di.dataModule
import tv.own.owntv.core.di.databaseModule
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.subtitles.SubtitleController
import tv.own.owntv.di.appModule
import tv.own.owntv.di.playerModule
import tv.own.owntv.features.shell.mono.MONO_TV_DEFAULT_ZOOM

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class PlayerVideoSurfacePolicyTest {
    @get:Rule val rule = createComposeRule()

    @After
    fun tearDown() {
        stopKoin()
    }

    // --- VideoZoom pure math ---

    @Test
    fun computeVideoZoomSpec_nullOrNonPositiveAspect_fillsMax() {
        assertEquals(VideoBoxSpec.FillMax, computeVideoZoomSpec(ZoomMode.FIT, null, null, 1920f, 1080f))
        assertEquals(VideoBoxSpec.FillMax, computeVideoZoomSpec(ZoomMode.FIT, 0f, null, 1920f, 1080f))
        assertEquals(VideoBoxSpec.FillMax, computeVideoZoomSpec(ZoomMode.FILL, -1f, null, 1920f, 1080f))
    }

    @Test
    fun computeVideoZoomSpec_stretchAndOriginal_matchLegacyBehavior() {
        assertEquals(VideoBoxSpec.FillMax, computeVideoZoomSpec(ZoomMode.STRETCH, 16f / 9f, 1920 to 1080, 960f, 540f))
        assertEquals(
            VideoBoxSpec.RequiredPx(3840, 2160),
            computeVideoZoomSpec(ZoomMode.ORIGINAL, 16f / 9f, 3840 to 2160, 960f, 540f),
        )
        assertEquals(
            VideoBoxSpec.Aspect(4f / 3f),
            computeVideoZoomSpec(ZoomMode.ORIGINAL, 4f / 3f, null, 960f, 540f),
        )
    }

    @Test
    fun computeVideoZoomSpec_fitAndForceAndFill_computeExactDimensions() {
        val fitWide = computeVideoZoomSpec(ZoomMode.FIT, 2.0f, null, 1000f, 1000f) as VideoBoxSpec.ClampedDp
        assertEquals(1000f, fitWide.widthDp, 0.01f)
        assertEquals(500f, fitWide.heightDp, 0.01f)

        val fitTall = computeVideoZoomSpec(ZoomMode.FIT, 4f / 3f, null, 1600f, 900f) as VideoBoxSpec.ClampedDp
        assertEquals(1200f, fitTall.widthDp, 0.01f)
        assertEquals(900f, fitTall.heightDp, 0.01f)

        val force43 = computeVideoZoomSpec(ZoomMode.FORCE_4_3, 16f / 9f, null, 1600f, 900f) as VideoBoxSpec.ClampedDp
        assertEquals(1200f, force43.widthDp, 0.01f)
        assertEquals(900f, force43.heightDp, 0.01f)

        val fill = computeVideoZoomSpec(ZoomMode.FILL, 16f / 9f, null, 1600f, 900f) as VideoBoxSpec.RequiredDp
        assertEquals(1920f, fill.widthDp, 0.01f)
        assertEquals(1080f, fill.heightDp, 0.01f)
    }

    @Test
    fun computeVideoCenterCropSpec_coversContainerWithoutLetterboxOrPillarbox() {
        assertEquals(VideoBoxSpec.FillMax, computeVideoCenterCropSpec(null, 1600f, 900f))
        assertEquals(VideoBoxSpec.FillMax, computeVideoCenterCropSpec(16f / 9f, 0f, 900f))

        // Wider video than 16:9 container overflows horizontally, matching container height.
        val wide = computeVideoCenterCropSpec(21f / 9f, 1600f, 900f) as VideoBoxSpec.RequiredDp
        assertEquals(2100f, wide.widthDp, 0.01f)
        assertEquals(900f, wide.heightDp, 0.01f)

        // Narrower 4:3 video in 16:9 container overflows vertically, matching container width.
        val narrow = computeVideoCenterCropSpec(4f / 3f, 1600f, 900f) as VideoBoxSpec.RequiredDp
        assertEquals(1600f, narrow.widthDp, 0.01f)
        assertEquals(1200f, narrow.heightDp, 0.01f)
    }

    // --- SubtitleOutput gating (4K direct scan-out invariant) ---

    @Test
    fun resolveSubtitleOverlayKind_gatesAllOutputsAndShowFlag() {
        assertEquals(SubtitleOverlayKind.NONE, resolveSubtitleOverlayKind(SubtitleOutput.None, showSubtitles = true))
        assertEquals(SubtitleOverlayKind.NONE, resolveSubtitleOverlayKind(SubtitleOutput.None, showSubtitles = false))
        assertEquals(
            SubtitleOverlayKind.TEXT,
            resolveSubtitleOverlayKind(SubtitleOutput.Text("Hello"), showSubtitles = true),
        )
        assertEquals(
            SubtitleOverlayKind.NONE,
            resolveSubtitleOverlayKind(SubtitleOutput.Text("Hello"), showSubtitles = false),
        )
        assertEquals(
            SubtitleOverlayKind.CUES,
            resolveSubtitleOverlayKind(SubtitleOutput.Cues(emptyList()), showSubtitles = true),
        )
        assertEquals(
            SubtitleOverlayKind.NONE,
            resolveSubtitleOverlayKind(SubtitleOutput.Cues(emptyList()), showSubtitles = false),
        )
    }

    @Test
    fun playerVideoSurface_neverMountsSubtitleViewOnNone_andMountsOnlyOnCues() {
        val engine = FakeSurfaceEngine(isLiveContent = true)
        val app = ApplicationProvider.getApplicationContext<Application>()
        val settings = SettingsRepository(app, LocaleStore.from(app))
        var rootView: View? = null

        rule.setContent {
            rootView = LocalView.current.rootView
            KoinApplication(configuration = koinConfiguration { modules(module { single { settings } }) }) {
                PlayerVideoSurface(engine = engine, modifier = Modifier.size(320.dp, 180.dp))
            }
        }
        rule.waitForIdle()
        assertEquals("SubtitleView must NOT be mounted for SubtitleOutput.None", 0, countSubtitleViews(rootView))

        // Activate Media3 cues -> SubtitleView mounts.
        engine.subtitleOutput.value = SubtitleOutput.Cues(listOf(Cue.Builder().setText("Live caption").build()))
        rule.waitForIdle()
        assertEquals("SubtitleView must mount for SubtitleOutput.Cues", 1, countSubtitleViews(rootView))

        // Return to None -> SubtitleView unmounts so 4K direct scan-out is restored.
        engine.subtitleOutput.value = SubtitleOutput.None
        rule.waitForIdle()
        assertEquals("SubtitleView must unmount when returning to SubtitleOutput.None", 0, countSubtitleViews(rootView))
    }

    @Test
    fun playerVideoSurface_rendersTextSubtitleOnlyWhenActiveAndAllowed() {
        val engine = FakeSurfaceEngine(isLiveContent = false)
        val app = ApplicationProvider.getApplicationContext<Application>()
        val settings = SettingsRepository(app, LocaleStore.from(app))
        var rootView: View? = null

        rule.setContent {
            rootView = LocalView.current.rootView
            KoinApplication(configuration = koinConfiguration { modules(module { single { settings } }) }) {
                PlayerVideoSurface(engine = engine, modifier = Modifier.size(640.dp, 360.dp))
            }
        }
        rule.waitForIdle()
        assertEquals(0, countSubtitleViews(rootView))

        engine.subtitleOutput.value = SubtitleOutput.Text("Direct subtitle line")
        rule.waitForIdle()
        rule.onNodeWithText("Direct subtitle line").assertIsDisplayed()
        assertEquals("Text subtitle must not mount Media3 SubtitleView", 0, countSubtitleViews(rootView))

        engine.subtitleOutput.value = SubtitleOutput.None
        rule.waitForIdle()
        rule.onAllNodesWithText("Direct subtitle line").assertCountEquals(0)
    }

    @Test
    fun playerVideoSurface_previewNeverEnablesAutoFrameRate_fullscreenLiveDoes() {
        val previewEngine = FakeSurfaceEngine(isLiveContent = true)
        val app = ApplicationProvider.getApplicationContext<Application>()
        val settings = SettingsRepository(app, LocaleStore.from(app))

        rule.setContent {
            KoinApplication(configuration = koinConfiguration { modules(module { single { settings } }) }) {
                PlayerVideoSurface(
                    engine = previewEngine,
                    modifier = Modifier.size(320.dp, 180.dp),
                    autoFrameRateFilms = false,
                    autoFrameRateLive = false,
                )
            }
        }
        rule.waitForIdle()
        assertTrue(previewEngine.afrCalls.isNotEmpty())
        assertFalse("Preview must never enable AFR", previewEngine.afrCalls.any { it })
    }

    // --- Koin DI wiring check for Step 20/21 playerModule ---

    @Test
    fun playerModule_resolvesPlaybackEngineAndControllersWithoutMissingBindings() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dbOverride = module {
            // Robolectric has no Android sqliteJni .so for BundledSQLiteDriver; use Robolectric's in-memory Room DB.
            single<OwnTVDatabase> {
                Room.inMemoryDatabaseBuilder(androidContext(), OwnTVDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            }
        }
        val koinApp = CoreKoinApplication.init().apply {
            androidContext(app)
            modules(
                coreModule(defaultUiZoom = MONO_TV_DEFAULT_ZOOM),
                databaseModule,
                dataModule,
                playerModule,
                appModule,
                dbOverride,
            )
        }
        try {
            val koin = koinApp.koin
            val engine = koin.get<PlaybackEngine>()
            val ownPlayer = koin.get<OwnTVPlayer>()
            assertSame("PlaybackEngine must resolve to OwnTVPlayer singleton", ownPlayer, engine)
            val preview = koin.get<LivePreviewEngine>()
            assertNotNull(preview)
            assertNotNull(koin.get<LiveEnginePool>())
            assertNotNull(koin.get<PlaybackEngines>())
            assertNotNull(koin.get<SubtitleController>())
            assertNotNull(koin.get<SkipSegmentController>())
            assertNotNull(koin.get<SleepTimer>())
            ownPlayer.release()
            preview.release()
        } finally {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            koinApp.close()
        }
    }

    private fun countSubtitleViews(root: View?): Int {
        if (root == null) return 0
        var count = 0
        fun walk(view: View) {
            if (view is SubtitleView) count++
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
        }
        walk(root)
        return count
    }

    private class FakeSurfaceEngine(
        override val isLiveContent: Boolean,
    ) : PlaybackEngine {
        val afrCalls = mutableListOf<Boolean>()
        override val isPlaying = MutableStateFlow(true)
        override val buffering = MutableStateFlow(false)
        override val error = MutableStateFlow<PlaybackFailure?>(null)
        override val videoRes = MutableStateFlow<String?>(null)
        override val volume = MutableStateFlow(100)
        override val zoomMode = MutableStateFlow(ZoomMode.FIT)
        override val audioCount = MutableStateFlow(0)
        override val subCount = MutableStateFlow(0)
        override val currentMeta = MutableStateFlow(MediaMeta())
        override val subtitleOutput = MutableStateFlow<SubtitleOutput>(SubtitleOutput.None)
        override fun setAutoFrameRateEnabled(enabled: Boolean) { afrCalls += enabled }
        override fun togglePlayPause() {}
        override fun setZoomMode(mode: ZoomMode) {}
        override fun adjustVolume(delta: Int) {}
        override fun toggleMute() {}
        override fun retry() {}
        override fun selectAudio(id: Int) {}
        override fun selectSubtitle(id: Int) {}
        override fun disableSubtitles() {}
        override fun audioTracks(): List<TrackOption> = emptyList()
        override fun textTracks(): List<TrackOption> = emptyList()
    }
}
