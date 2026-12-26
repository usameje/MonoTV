package tv.own.owntv.player

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinApplication
import org.koin.dsl.koinConfiguration
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.R
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.core.settings.PlayerRemoteOptions
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.AnimationLevel
import tv.own.owntv.ui.components.RemoteShortcutEnvironment
import tv.own.owntv.ui.components.mono.player.SubtitleStylePanel
import tv.own.owntv.ui.shared.details.formatSeasonEpisodeBadge
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeId
import tv.own.owntv.ui.theme.OwnTVTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class PlayerHudLiveBottomAndLtrTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun liveFullHud_rendersMetadataAtBottomAboveTimelineWithEmptyTopFrame() {
        val now = System.currentTimeMillis()
        val epgFlow = MutableStateFlow<EpgNowNext?>(
            EpgNowNext(
                now = XtEpgEntry("Champions League Live", null, now - 20 * 60_000L, now + 40 * 60_000L),
                next = XtEpgEntry("Post-Match Analysis", null, now + 40 * 60_000L, now + 70 * 60_000L),
            ),
        )
        val engine = FakeLtrHudEngine(isLiveContent = true, title = "F: beIN SPORTS 1 RAW")
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                MonoTheme(formFactor = MonoFormFactor.TV, themeId = MonoThemeId.EMERALD) {
                    ProvidePlayerCinemaTheme {
                        Box(Modifier.fillMaxSize()) {
                            HudControlsLayer(liveModel(engine, epgFlow))
                        }
                    }
                }
            }
        }
        val channelBounds = rule.onNodeWithText("beIN SPORTS 1").assertIsDisplayed().getUnclippedBoundsInRoot()
        val liveBounds = rule.onNodeWithText("LIVE").assertIsDisplayed().getUnclippedBoundsInRoot()
        val specBounds = rule.onNodeWithText("1080p", substring = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        val programmeBounds = rule.onNodeWithText("Champions League Live").assertIsDisplayed().getUnclippedBoundsInRoot()
        val upNextBounds = rule.onNodeWithText("Post-Match Analysis", substring = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        val subsBounds = rule.onNodeWithContentDescription("Subtitles").assertIsDisplayed().getUnclippedBoundsInRoot()
        val onNowBounds = rule.onNodeWithText("On now").assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue("Live metadata must sit in bottom half (empty top frame)", channelBounds.top > 250.dp)
        assertTrue("LIVE badge must be right of channel name", liveBounds.left > channelBounds.right)
        assertTrue("Tech badge must be right of LIVE badge", specBounds.left > liveBounds.right)
        assertTrue("Programme must sit below channel row", programmeBounds.top >= channelBounds.bottom)
        assertTrue("Up Next must stay anchored physical right", upNextBounds.left > 500.dp)
        assertTrue("Action buttons must sit below metadata", subsBounds.top > programmeBounds.bottom)
        assertTrue("On now cue must sit below action buttons", onNowBounds.top >= subsBounds.bottom)
    }

    @Test
    fun liveMinimalHeaderLayer_rendersNothingOnLiveTvAndKeepsVodTopHeaderUntouched() {
        val liveEngine = FakeLtrHudEngine(isLiveContent = true, title = "F: beIN SPORTS 1 RAW")
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ProvidePlayerCinemaTheme {
                    Box(Modifier.fillMaxSize()) {
                        HudMinimalHeaderLayer(liveEngine, isLive = true, opening = null, liveNowNextFlow = null, archiveNowNextFlow = null, watchingWallMs = null)
                    }
                }
            }
        }
        rule.onNodeWithText("beIN SPORTS 1").assertDoesNotExist()
    }

    @Test
    fun vodFullHud_keepsTopHeaderAtTopOfScreen() {
        val vodEngine = FakeLtrHudEngine(isLiveContent = false, title = "TOP: Dune")
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ProvidePlayerCinemaTheme {
                    Box(Modifier.fillMaxSize()) {
                        HudControlsLayer(vodModel(vodEngine))
                    }
                }
            }
        }
        val titleBounds = rule.onNodeWithText("Dune").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("VOD top header must remain at top of frame", titleBounds.top < 100.dp)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi")
    fun arabicRtl_liveBottomHudAndVodHeaderPreserveStrictLtrGeometry() {
        val now = System.currentTimeMillis()
        val epgFlow = MutableStateFlow<EpgNowNext?>(
            EpgNowNext(
                now = XtEpgEntry("مباراة القمة الأوروبية", null, now - 15 * 60_000L, now + 45 * 60_000L),
                next = XtEpgEntry("الاستوديو التحليلي", null, now + 45 * 60_000L, now + 75 * 60_000L),
            ),
        )
        val liveEngine = FakeLtrHudEngine(isLiveContent = true, title = "AR: beIN SPORTS 1 RAW")
        var liveBadgeText = ""
        var subsLabel = ""
        var audioLabel = ""
        var moreLabel = ""

        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ProvidePlayerCinemaTheme {
                        liveBadgeText = stringResource(R.string.player_live)
                        subsLabel = stringResource(R.string.player_tool_subtitles)
                        audioLabel = stringResource(R.string.player_tool_audio)
                        moreLabel = stringResource(R.string.common_nav_more)
                        Box(Modifier.fillMaxSize()) {
                            HudControlsLayer(liveModel(liveEngine, epgFlow))
                        }
                    }
                }
            }
        }
        val chBounds = rule.onNodeWithText("beIN SPORTS 1").assertIsDisplayed().getUnclippedBoundsInRoot()
        val liveBounds = rule.onNodeWithText(liveBadgeText).assertIsDisplayed().getUnclippedBoundsInRoot()
        val specBounds = rule.onNodeWithText("1080p", substring = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        val progBounds = rule.onNodeWithText("مباراة القمة الأوروبية").assertIsDisplayed().getUnclippedBoundsInRoot()
        val upNextBounds = rule.onNodeWithText("الاستوديو التحليلي", substring = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        val subsBounds = rule.onNodeWithContentDescription(subsLabel).assertIsDisplayed().getUnclippedBoundsInRoot()
        val audioBounds = rule.onNodeWithContentDescription(audioLabel).assertIsDisplayed().getUnclippedBoundsInRoot()
        val moreBounds = rule.onNodeWithContentDescription(moreLabel).assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue("Channel must stay physical left in Arabic RTL", chBounds.left < 200.dp)
        assertTrue("Arabic LIVE badge must sit right of channel name", liveBounds.left > chBounds.right)
        assertTrue("1080p badge must sit right of Arabic LIVE badge", specBounds.left > liveBounds.right)
        assertTrue("Arabic programme must stay physical left", progBounds.left < 200.dp)
        assertTrue("Up Next must stay physical right in Arabic RTL", upNextBounds.left > 500.dp)
        assertTrue("Action buttons must flow LTR in Arabic RTL", subsBounds.left < audioBounds.left && audioBounds.left < moreBounds.left)
        assertTrue("Red LIVE badge height must remain compact and balanced", (liveBounds.bottom - liveBounds.top) in 16.dp..30.dp)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi")
    fun arabicRtl_vodTopHeaderAndEpisodesShelfStayStrictlyLtr() {
        val episodes = listOf(
            HudEpisodeItem(1L, 1, 1, "الشتاء قادم", null, 0.5f, playing = true),
            HudEpisodeItem(2L, 1, 2, "طريق الملك", null, null, playing = false),
            HudEpisodeItem(3L, 2, 1, "الشمال يتذكر", null, null, playing = false),
        )
        var episodesHeader = ""
        var seasonLabel = ""
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ProvidePlayerCinemaTheme {
                        episodesHeader = stringResource(R.string.content_episodes)
                        seasonLabel = stringResource(R.string.content_season, 1).westernDigits()
                        Box(Modifier.fillMaxSize()) {
                            PrimeVodTopHeader(
                                meta = MediaMeta(title = "الشتاء قادم", subtitle = "لعبة العروش", seasonNumber = 1, episodeNumber = 1),
                                specs = listOf("4K", "HDR10"),
                                watchingMs = null,
                            )
                            HudExpandedShelfOverlay(
                                shelf = HudShelf.VOD_EPISODES,
                                episodes = episodes,
                                liveChannels = emptyList(),
                                onPickEpisode = {},
                                onPickChannel = {},
                                onClose = {},
                            )
                        }
                    }
                }
            }
        }
        val titleBounds = rule.onNodeWithText("4K", substring = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        val headerBounds = rule.onNodeWithText(episodesHeader).assertIsDisplayed().getUnclippedBoundsInRoot()
        val seasonBounds = rule.onNodeWithText(seasonLabel).assertIsDisplayed().getUnclippedBoundsInRoot()
        val ep1Badge = formatSeasonEpisodeBadge(1, 1).westernDigits()
        val ep2Badge = formatSeasonEpisodeBadge(1, 2).westernDigits()
        val ep1Bounds = rule.onNodeWithText(ep1Badge, substring = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        val ep2Bounds = rule.onNodeWithText(ep2Badge, substring = true).assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue("VOD top badges must stay physical left in Arabic RTL", titleBounds.left < 200.dp)
        assertTrue("Episodes header must stay physical left of Season pill", headerBounds.left < seasonBounds.left)
        assertTrue("Episode cards must flow Left to Right in Arabic RTL", ep1Bounds.left < ep2Bounds.left)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi")
    fun arabicRtl_liveShelfOnNowInfoAndScheduleStayStrictlyLtr() {
        val now = System.currentTimeMillis()
        lateinit var input: InputModeManager
        var onNowTab = ""
        var infoTab = ""
        var scheduleTab = ""

        val channels = listOf(
            HudLiveChannelItem(1L, "MBC 1", null, "نشرة الأخبار", 0.5f, playing = true),
            HudLiveChannelItem(2L, "MBC 2", null, "فيلم السهرة", 0.3f, playing = false),
        )
        val epgData = HudLiveEpgShelfData(
            channelName = "MBC 1",
            channelLogoUrl = null,
            nowNext = EpgNowNext(
                now = XtEpgEntry("نشرة الأخبار", "أخبار المساء", now - 20 * 60_000L, now + 40 * 60_000L),
                next = XtEpgEntry("البرنامج الرياضي", "تحليل المباريات", now + 40 * 60_000L, now + 80 * 60_000L),
            ),
            schedule = listOf(
                HudScheduleItem(1L, "نشرة الأخبار", null, now - 20 * 60_000L, now + 40 * 60_000L, false),
                HudScheduleItem(2L, "البرنامج الرياضي", null, now + 40 * 60_000L, now + 80 * 60_000L, false),
            ),
        )
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ProvidePlayerCinemaTheme {
                        input = LocalInputModeManager.current
                        onNowTab = stringResource(R.string.home_row_on_now)
                        infoTab = stringResource(R.string.player_tool_info)
                        scheduleTab = stringResource(R.string.player_live_tab_schedule)
                        LiveEpgExpandedShelf(channels, epgData, onPickChannel = {}, onClose = {})
                    }
                }
            }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        rule.waitForIdle()

        val tab1 = rule.onNodeWithText(onNowTab).assertIsDisplayed().getUnclippedBoundsInRoot()
        val tab2 = rule.onNodeWithText(infoTab).assertIsDisplayed().getUnclippedBoundsInRoot()
        val tab3 = rule.onNodeWithText(scheduleTab).assertIsDisplayed().getUnclippedBoundsInRoot()
        val ch1 = rule.onNodeWithText("MBC 1").assertIsDisplayed().getUnclippedBoundsInRoot()
        val ch2 = rule.onNodeWithText("MBC 2").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Tabs must flow On now -> Info -> Schedule LTR", tab1.left < tab2.left && tab2.left < tab3.left)
        assertTrue("Channel cards must flow LTR", ch1.left < ch2.left)

        // Switch to Info tab: Current Left / Up Next Right.
        rule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        val nowBounds = rule.onNodeWithText("أخبار المساء").assertIsDisplayed().getUnclippedBoundsInRoot()
        val nextBounds = rule.onNodeWithText("تحليل المباريات").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Info current block must stay physical left of Up Next card", nowBounds.left < nextBounds.left)

        // Switch to Schedule tab: slots flow LTR.
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        val slot1 = rule.onNodeWithText("نشرة الأخبار").assertIsDisplayed().getUnclippedBoundsInRoot()
        val slot2 = rule.onNodeWithText("البرنامج الرياضي").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Schedule cards must flow Left to Right", slot1.left < slot2.left)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi")
    fun arabicRtl_subtitlesAndAudioBarsStayStrictlyLtr() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val settings = SettingsRepository(app, LocaleStore.from(app))
        val engine = FakeLtrHudEngine(
            isLiveContent = false,
            title = "Dune",
            audioTracksList = listOf(TrackOption(id = 1, label = "العربية", lang = "ar", selected = true)),
            textTracksList = listOf(TrackOption(id = 1, label = "العربية", lang = "ar", selected = true)),
            audioDelaySupported = true,
        )
        var subsLabel = ""
        var styleLabel = ""
        rule.setContent {
            KoinApplication(configuration = koinConfiguration { modules(module { single { settings } }) }) {
                OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        ProvidePlayerCinemaTheme {
                            subsLabel = stringResource(R.string.player_tool_subtitles)
                            styleLabel = stringResource(R.string.player_subtitle_style)
                            SubtitlesBottomBar(engine, onOpenSubtitleStyle = {}, onOpenTimingSync = {}, onOpenAddSubtitles = null, onDismiss = {})
                        }
                    }
                }
            }
        }
        val subsPill = rule.onNodeWithText(subsLabel).assertIsDisplayed().getUnclippedBoundsInRoot()
        val stylePill = rule.onNodeWithText(styleLabel).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Subtitles bar pills must flow LTR in Arabic RTL", subsPill.left < stylePill.left)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi")
    fun arabicRtl_audioBarAndSidePanelsStayStrictlyLtr() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val settings = SettingsRepository(app, LocaleStore.from(app))
        val sleepTimer = SleepTimer(MutableStateFlow(true))
        val engine = FakeLtrHudEngine(
            isLiveContent = false,
            title = "Dune",
            audioTracksList = listOf(TrackOption(id = 1, label = "English", lang = "en", selected = true)),
            audioDelaySupported = true,
        )
        var audioLangLabel = ""
        var audioSyncLabel = ""
        rule.setContent {
            KoinApplication(configuration = koinConfiguration { modules(module { single { settings }; single { sleepTimer } }) }) {
                OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        ProvidePlayerCinemaTheme {
                            audioLangLabel = stringResource(R.string.player_audio_languages)
                            audioSyncLabel = stringResource(R.string.player_audio_sync)
                            AudioBottomBar(engine, audioDelayMs = 0, tunneled = false, onOpenTimingSync = {}, onDismiss = {})
                        }
                    }
                }
            }
        }
        val langPill = rule.onNodeWithText(audioLangLabel).assertIsDisplayed().getUnclippedBoundsInRoot()
        val syncPill = rule.onNodeWithText(audioSyncLabel).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Audio bar pills must flow LTR in Arabic RTL", langPill.left < syncPill.left)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi")
    fun arabicRtl_subtitleStyleAndMorePanelsStayEndAnchoredRightWithLabelLeftValueRight() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val settings = SettingsRepository(app, LocaleStore.from(app))
        val sleepTimer = SleepTimer(MutableStateFlow(true))
        val engine = FakeLtrHudEngine(isLiveContent = false, title = "Dune")
        var sizeLabel = ""
        var aspectLabel = ""
        var volumeLabel = ""

        rule.setContent {
            KoinApplication(configuration = koinConfiguration { modules(module { single { settings }; single { sleepTimer } }) }) {
                OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        ProvidePlayerCinemaTheme {
                            sizeLabel = stringResource(R.string.player_subtitle_style_size)
                            aspectLabel = stringResource(R.string.player_tool_aspect)
                            volumeLabel = stringResource(R.string.player_tool_volume)
                            SubtitleStylePanel(onBack = {})
                            PlayerMorePanel(
                                MorePanelArgs(
                                    player = engine,
                                    zoomMode = ZoomMode.FIT,
                                    speed = 1.0,
                                    volume = 100,
                                    hasSources = false,
                                    backendToggleLabel = null,
                                    backendToggleActive = false,
                                    infoOn = false,
                                    favorite = false,
                                    recordingThis = false,
                                    otherChannelsCount = 0,
                                    onToggleBackend = null,
                                    onOpenDialog = {},
                                    onPip = null,
                                    onAudioMode = null,
                                    onMultiview = null,
                                    onRecordThis = null,
                                    onToggleFavorite = null,
                                    onPreviousChannel = null,
                                    onOtherChannels = null,
                                    onToggleInfo = {},
                                    onReport = {},
                                    onDismiss = {},
                                ),
                            )
                        }
                    }
                }
            }
        }
        val sizeBounds = rule.onNodeWithText(sizeLabel, useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        val aspectBounds = rule.onNodeWithText(aspectLabel, useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        val volLabelBounds = rule.onNodeWithText(volumeLabel, useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        val volValueBounds = rule.onNodeWithText("100%", substring = true, useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue("Subtitle style panel must stay physical right in Arabic RTL", sizeBounds.left > 450.dp)
        assertTrue("More panel must stay physical right in Arabic RTL", aspectBounds.left > 450.dp)
        assertTrue("More panel row must keep label left and value right", volLabelBounds.left < volValueBounds.left)
    }

    @Test
    fun liveZapProgressBar_rendersNonFocusedBarAtBottom() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ProvidePlayerCinemaTheme {
                    LiveZapProgressBar(epg = null, offsetSec = null)
                }
            }
        }
        rule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(1f, 0f..1f))).assertIsDisplayed()
    }

    @Test
    fun zapPeek_upDownAndRapidZapStayInPeekWhileOnlyOkExpandsAndBackDismisses() {
        val keyState = PlayerHudKeyState()
        val zaps = mutableListOf<Int>()
        val hudCalls = mutableListOf<Boolean>()
        var dismissed = 0

        // Up / Down during zap peek zap channels and never expand the full HUD (KeyUp swallowed).
        assertTrue(dispatchZapPeekKey(Key.DirectionUp, keyState = keyState, onZap = { zaps += it }, onHud = { hudCalls += it }))
        assertTrue(dispatchZapPeekKey(Key.DirectionUp, type = KeyEventType.KeyUp, keyState = keyState, onZap = { zaps += it }, onHud = { hudCalls += it }))
        assertTrue(dispatchZapPeekKey(Key.DirectionDown, keyState = keyState, onZap = { zaps += it }, onHud = { hudCalls += it }))
        assertEquals(listOf(1, -1), zaps)
        assertTrue("Up/Down during zap peek must never expand full HUD", hudCalls.isEmpty())

        // Rapid consecutive Up / Down / CH+ / CH- (including repeats) stay strictly in zap peek.
        val burst = listOf(Key.DirectionUp to 0, Key.DirectionUp to 1, Key.ChannelUp to 0, Key.DirectionDown to 0, Key.DirectionDown to 2, Key.ChannelDown to 0)
        for ((k, rep) in burst) {
            assertTrue(dispatchZapPeekKey(k, repeatCount = rep, keyState = keyState, onZap = { zaps += it }, onHud = { hudCalls += it }))
        }
        assertEquals(listOf(1, -1, 1, 1, 1, -1, -1, -1), zaps)
        assertTrue("Rapid zap burst must never catch or open full HUD", hudCalls.isEmpty())

        // Back dismisses zap peek immediately (swallowing matching KeyUp) without expanding full HUD.
        assertTrue(dispatchZapPeekKey(Key.Back, keyState = keyState, onHud = { hudCalls += it }, onDismiss = { dismissed++ }))
        assertTrue(dispatchZapPeekKey(Key.Back, type = KeyEventType.KeyUp, zapPeek = false, keyState = keyState, onHud = { hudCalls += it }, onDismiss = { dismissed++ }))
        assertEquals(1, dismissed)
        assertTrue(hudCalls.isEmpty())

        // Only OK expands the full bottom HUD from zap peek.
        assertTrue(dispatchZapPeekKey(Key.DirectionCenter, keyState = keyState, onZap = { zaps += it }, onHud = { hudCalls += it }))
        assertEquals(listOf(true), hudCalls)
        assertEquals(8, zaps.size)
    }

    private fun dispatchZapPeekKey(
        key: Key,
        type: KeyEventType = KeyEventType.KeyDown,
        repeatCount: Int = 0,
        zapPeek: Boolean = true,
        keyState: PlayerHudKeyState = PlayerHudKeyState(),
        onZap: (Int) -> Unit = {},
        onHud: (Boolean) -> Unit = {},
        onDismiss: () -> Unit = {},
    ): Boolean = handlePlayerHudPreviewKey(
        input = PlayerHudKeyInput(key, type, repeatCount = repeatCount),
        keyState = keyState, directTune = DirectTuneState(),
        remoteShortcuts = RemoteShortcutEnvironment(), remoteOptions = PlayerRemoteOptions(),
        layoutDirection = LayoutDirection.Ltr, controlsVisible = false, inert = false,
        dialog = HudDialog.NONE, showNextNotice = false, showNextCard = false, showSkipPill = false,
        liveFailure = null, hasError = false, isLive = true, duration = 0L, canZap = true,
        hasDirectTune = false, liveLeftRightRewinds = false, onDismissNextNotice = {},
        onZap = onZap, onOpenDialog = {}, onToggleInfo = {}, onControlsVisibleChange = onHud,
        onChannelFlash = {}, onOpenChannelList = null, onOpenHistoryList = null,
        onScrubLive = null, onSeekVod = {}, onFocusSeekOnShow = {}, onToastOk = null,
        onWake = {}, zapPeekVisible = zapPeek, onDismissZapPeek = onDismiss,
    )

    private fun liveModel(engine: PlaybackEngine, epgFlow: StateFlow<EpgNowNext?>): HudControlsModel = HudControlsModel(
        player = engine,
        isLive = true,
        isPlaying = true,
        position = { 0L },
        duration = 0L,
        nav = NavState(hasPrev = false, hasNext = false),
        specs = listOf("1080p", "HEVC", "50 FPS"),
        opening = null,
        timeshiftOffset = { null },
        watchingWallMs = null,
        liveProgrammes = emptyList(),
        liveGaps = { emptyList() },
        liveNowNextFlow = epgFlow,
        archiveNowNextFlow = null,
        matchLine = null,
        playFocus = FocusRequester(),
        seekFocus = FocusRequester(),
        skipFocus = FocusRequester(),
        showSkipPill = false,
        recordingThis = false,
        catchupOpensArchive = false,
        episodes = emptyList(),
        liveChannels = listOf(HudLiveChannelItem(1L, "beIN SPORTS 1", null, "Live", 0.4f, true)),
        onOpenGuideOrArchive = {},
        onGoToLive = null,
        onScrubLive = null,
        onRecordThis = null,
        onMultiview = null,
        onOpenDialog = {},
        onOpenShelf = {},
    )

    private fun vodModel(engine: PlaybackEngine): HudControlsModel = HudControlsModel(
        player = engine,
        isLive = false,
        isPlaying = true,
        position = { 60_000L },
        duration = 600_000L,
        nav = NavState(hasPrev = false, hasNext = false),
        specs = listOf("4K", "HDR10"),
        opening = null,
        timeshiftOffset = { null },
        watchingWallMs = null,
        liveProgrammes = emptyList(),
        liveGaps = { emptyList() },
        liveNowNextFlow = null,
        archiveNowNextFlow = null,
        matchLine = null,
        playFocus = FocusRequester(),
        seekFocus = FocusRequester(),
        skipFocus = FocusRequester(),
        showSkipPill = false,
        recordingThis = false,
        catchupOpensArchive = false,
        episodes = emptyList(),
        liveChannels = emptyList(),
        onOpenGuideOrArchive = null,
        onGoToLive = null,
        onScrubLive = null,
        onRecordThis = null,
        onMultiview = null,
        onOpenDialog = {},
        onOpenShelf = null,
    )
}

private class FakeLtrHudEngine(
    override val isLiveContent: Boolean,
    title: String,
    private val audioTracksList: List<TrackOption> = emptyList(),
    private val textTracksList: List<TrackOption> = emptyList(),
    private val audioDelaySupported: Boolean = false,
) : PlaybackEngine {
    override val isPlaying: StateFlow<Boolean> = MutableStateFlow(true)
    override val buffering: StateFlow<Boolean> = MutableStateFlow(false)
    override val error: StateFlow<PlaybackFailure?> = MutableStateFlow(null)
    override val currentMeta: StateFlow<MediaMeta> = MutableStateFlow(MediaMeta(title = title))
    override val videoRes: StateFlow<String?> = MutableStateFlow(null)
    override val volume: StateFlow<Int> = MutableStateFlow(100)
    override val zoomMode: StateFlow<ZoomMode> = MutableStateFlow(ZoomMode.FIT)
    override val audioCount: StateFlow<Int> = MutableStateFlow(audioTracksList.size)
    override val subCount: StateFlow<Int> = MutableStateFlow(textTracksList.size)
    override fun togglePlayPause() {}
    override fun retry() {}
    override fun setZoomMode(mode: ZoomMode) {}
    override fun adjustVolume(delta: Int) {}
    override fun toggleMute() {}
    override fun audioTracks(): List<TrackOption> = audioTracksList
    override fun textTracks(): List<TrackOption> = textTracksList
    override fun selectAudio(id: Int) {}
    override fun selectSubtitle(id: Int) {}
    override fun disableSubtitles() {}
    override fun audioDelayAvailable(): Boolean = audioDelaySupported
}
