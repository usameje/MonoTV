package tv.own.owntv.features.live.mono

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.OkAction
import tv.own.owntv.features.live.okAction
import tv.own.owntv.features.vod.mono.gridFit
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.LocalMonoHint
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.MonoHintBar
import tv.own.owntv.ui.components.mono.MonoHintState
import tv.own.owntv.ui.components.mono.heroBarHeight
import tv.own.owntv.ui.components.mono.hintBarPlace
import tv.own.owntv.ui.components.mono.rememberFocusedBounds
import tv.own.owntv.ui.components.mono.rememberHeroLines
import tv.own.owntv.ui.components.mono.rememberHintRoom
import tv.own.owntv.ui.components.mono.trackFocusedBounds
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

private const val FADE_MS = 180

/** The hero's share of the page's width; the rest is the picture's. */
private const val HERO_WIDTH = 0.55f
private val TAB_ICON = 24.dp

/** What the shell gives the page and hears from it. */
internal class LivePageCalls(
    val previewEnabled: Boolean,
    val restoreFocus: Boolean,
    val onRestored: () -> Unit,
    val onPlayChannel: (ChannelEntity, List<ChannelEntity>, LiveKey) -> Unit,
    val onPlayCatchup: (ChannelEntity, EpgProgrammeEntity) -> Unit,
    val onOpenFullscreen: () -> Unit,
    val onEntryHook: (((() -> Boolean)?) -> Unit)?,
)

/**
 * The Live page: a live preview behind everything, the focused channel's name and guide over it, one row of pills,
 * and below them one of two views of the same list. The cards ([LiveContentArea]) are complete without any guide;
 * the guide ([LiveGuidePane]) is the category list and a timetable. Home ([LiveHomePane]) and a search
 * ([LiveSearchPane]) belong to neither view.
 *
 * Nothing moves with focus or with the view: the hero and the pills stay where they are, only the tabs fade.
 */
@Composable
internal fun MonoLiveScreen(monoLive: MonoLiveHost, calls: LivePageCalls, modifier: Modifier = Modifier) {
    val liveVm: LiveViewModel = koinViewModel()
    val page: LivePageViewModel = koinViewModel()
    val timetable: TimetableViewModel = koinViewModel()
    // Back from the player the page goes on as it was left; else this is a new visit.
    remember(page) {
        page.places.opened(asked = (!calls.restoreFocus && monoLive.guideAsked) || liveVm.reveal.value != null, back = calls.restoreFocus)
        if (!calls.restoreFocus) {
            page.view.opened(monoLive.guideAsked)
            timetable.open(System.currentTimeMillis())
        }
        // A filter left in the old page: here it would shorten the lists unseen.
        if (liveVm.searchQuery.value.isNotEmpty()) liveVm.setSearchQuery("")
        page
    }
    val hero = remember { LiveHeroState() }
    val now = rememberLiveMinute()
    val focused = rememberFocusedBounds()
    BoxWithConstraints(modifier.fillMaxSize().trackFocusedBounds(focused)) {
        val spacing = MonoThemeTokens.spacing
        val gridWidth = maxWidth - spacing.tvSafeHorizontal * 2
        val fit = remember(gridWidth) { gridFit(gridWidth.value, CardSizes.liveChannelWidth.value, spacing.lg.value) }
        val state = rememberLivePageState(liveVm, page, hero, monoLive, calls, now, fit, gridWidth)
        val sealed by liveVm.selectedSealed.collectAsStateWithLifecycle()
        val previewOn by liveVm.livePreviewEnabled.collectAsStateWithLifecycle()
        LivePreviewLayer(liveVm.previewEngine, calls.previewEnabled && previewOn && (!sealed || !state.atList))
        if (state.atList) LaunchedEffect(liveVm, page) { page.equalNames.follow(liveVm.listAsk) }
        LiveFrame(state, monoLive, maxHeight)
        LivePageOverlays(state, monoLive, calls, focused)
    }
}

/** The hero, the tabs and the pills, always the same, and Home, a search or the view on show below them. */
@Composable
private fun BoxScope.LiveFrame(state: LivePageState, monoLive: MonoLiveHost, height: Dp) {
    val spacing = MonoThemeTokens.spacing
    val hints = remember { MonoHintState() }
    val top = height * TOP_PILLS
    val tabs = animateFloatAsState(if (state.contentFocused) 0f else 1f, ownTvTween(FADE_MS))
    Box(
        Modifier.fillMaxWidth(HERO_WIDTH).height(top - spacing.lg).padding(start = spacing.tvSafeHorizontal),
        contentAlignment = Alignment.BottomStart,
    ) {
        val line = with(LocalDensity.current) { MonoThemeTokens.typography.body.lineHeight.toDp() }
        val about = LiveHeroMeasures.aboutLines((top - spacing.lg - rememberTabsEnd()).value, line.value)
        val emptyList = when {
            !state.content.hasNoChannel -> null
            state.atHome -> stringResource(R.string.common_nav_home)
            state.atSearch -> stringResource(R.string.common_search)
            else -> monoCategoryText(selectedLabel(state))
        }
        LiveHero(state.hero, state.liveVm, state.slot.now, monoLive.isOffline, emptyList, state.guide, about)
    }
    Column(
        Modifier
            .fillMaxWidth()
            .height(height - top)
            .align(Alignment.BottomCenter)
            .onFocusChanged { state.contentFocused = it.hasFocus }
            .padding(horizontal = spacing.tvSafeHorizontal),
    ) {
        LivePillRow(state, Modifier.padding(bottom = spacing.sm))
        CompositionLocalProvider(LocalMonoHint provides hints, LocalEqualNames provides state.page.equalNames.names) {
            val below = Modifier.fillMaxWidth().weight(1f)
            when {
                !state.page.ready -> Unit
                state.atHome -> LiveHomePane(state, below.padding(bottom = rememberHintRoom()))
                state.atSearch -> LiveSearchPane(state, below.padding(bottom = rememberHintRoom()))
                state.guide -> LiveGuidePane(state, below)
                else -> LiveContentArea(state, below.padding(bottom = rememberHintRoom()))
            }
        }
    }
    LiveHintBar(state, hints, Modifier.align(Alignment.BottomEnd).hintBarPlace())
    Box(Modifier.fillMaxWidth().padding(top = spacing.tvSafeVertical).graphicsLayer { alpha = tabs.value }) { monoLive.topBar() }
}

/** The tabs' lower edge: their icons are the tallest thing in them, unless the text is larger. */
@Composable
private fun rememberTabsEnd(): Dp = maxOf(heroBarHeight(rememberHeroLines()).dp, MonoThemeTokens.spacing.run { tvSafeVertical + TAB_ICON + sm * 2 })

/** What OK and holding OK do where focus is; nothing while a menu is open over the page. */
@Composable
private fun LiveHintBar(state: LivePageState, hints: MonoHintState, modifier: Modifier) {
    val hint = hints.hint.takeUnless { state.overlay.hasAnyModal } ?: return
    // In the guide OK always plays.
    if (state.guide) return MonoHintBar(hint, modifier)
    val liveVm = state.liveVm
    val twoStep by liveVm.livePreviewOnOk.collectAsStateWithLifecycle()
    val enabled by liveVm.livePreviewEnabled.collectAsStateWithLifecycle()
    val blocked by liveVm.previewBlockedSingleSession.collectAsStateWithLifecycle()
    val pane by liveVm.paneChannel.collectAsStateWithLifecycle()
    val channel = state.latest?.channel
    val previews = channel != null && okAction(twoStep, enabled && !blocked, pane?.id, channel.id) == OkAction.PREVIEW
    MonoHintBar(if (previews) MonoHint.PREVIEW else hint, modifier)
}
