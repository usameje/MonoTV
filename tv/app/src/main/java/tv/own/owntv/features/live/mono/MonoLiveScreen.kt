package tv.own.owntv.features.live.mono

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.vod.mono.gridFit
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

private const val FADE_MS = 180

/** Where the list and the cards begin, as a share of the page: with the hero over them, and moved up. */
private const val TOP_WITH_HERO = 0.56f
private const val TOP_MOVED_UP = 0.25f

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
 * The Live page, channels first: a live preview behind everything, the focused channel's name and guide over it,
 * the category list and a grid of channel cards. It is complete without any guide.
 *
 * Two fixed layouts: with focus on the tabs or the hero the hero shows and the cards start below it; with focus
 * in the list or the cards both have moved up in one step and the hero is faded out. The timetable
 * ([MonoLiveGuideView]) takes the cards' place over the same preview.
 */
@Composable
internal fun MonoLiveScreen(monoLive: MonoLiveHost, calls: LivePageCalls, modifier: Modifier = Modifier) {
    val liveVm: LiveViewModel = koinViewModel()
    val page: LivePageViewModel = koinViewModel()
    val hero = remember { LiveHeroState() }
    val now = rememberLiveMinute()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val spacing = MonoThemeTokens.spacing
        val gridWidth = maxWidth - spacing.tvSafeHorizontal * 2 - MonoLiveMetrics.CategoryRailWidth - spacing.lg
        val fit = remember(gridWidth) { gridFit(gridWidth.value, CardSizes.channelWidth.value, spacing.lg.value) }
        val state = rememberLivePageState(liveVm, page, hero, monoLive, calls, now, fit)
        val moved = state.contentFocused || page.guideOpen
        val browse = animateFloatAsState(if (moved) 1f else 0f, ownTvTween(FADE_MS))
        val sealed by liveVm.selectedSealed.collectAsStateWithLifecycle()
        val previewOn by liveVm.livePreviewEnabled.collectAsStateWithLifecycle()
        LivePreviewLayer(hero, liveVm.previewEngine, calls.previewEnabled && previewOn && !sealed, browse)
        LiveFrame(state, monoLive, browse, moved, maxHeight, calls)
        LivePageOverlays(state, monoLive, calls)
    }
}

/** The hero, the tabs, and below them the cards or the timetable. */
@Composable
private fun BoxScope.LiveFrame(
    state: LivePageState,
    monoLive: MonoLiveHost,
    browse: State<Float>,
    moved: Boolean,
    height: Dp,
    calls: LivePageCalls,
) {
    val spacing = MonoThemeTokens.spacing
    val heroTop = height * TOP_WITH_HERO
    val movedTop = height * TOP_MOVED_UP
    // The tabs show whenever focus is on them, over the timetable too.
    val tabs = animateFloatAsState(if (state.contentFocused) 0f else 1f, ownTvTween(FADE_MS))
    Box(
        Modifier
            .fillMaxWidth(0.62f)
            .height(heroTop - spacing.lg)
            .padding(start = spacing.tvSafeHorizontal)
            .graphicsLayer { alpha = 1f - browse.value },
        contentAlignment = Alignment.BottomStart,
    ) { if (!state.page.guideOpen) LiveHero(state.hero, state.liveVm, state.slot.now, monoLive.isOffline, state.buttons) }

    val area = Modifier
        .fillMaxWidth()
        .height(height - movedTop)
        .align(Alignment.BottomCenter)
        // Placed once for both layouts: without the hero's room it is only drawn higher.
        .graphicsLayer { translationY = if (moved) 0f else (heroTop - movedTop).toPx() }
        .onFocusChanged { state.contentFocused = it.hasFocus }
        .padding(start = spacing.tvSafeHorizontal, end = spacing.tvSafeHorizontal)
    if (state.page.guideOpen) {
        MonoLiveGuideView(
            monoLive, state.page, state.hero, calls.previewEnabled, calls.restoreFocus, calls.onRestored,
            calls.onPlayChannel, calls.onPlayCatchup, calls.onOpenFullscreen, calls.onEntryHook,
            onClose = state::cardsAfterGuide,
            modifier = area.padding(bottom = spacing.tvSafeVertical),
        )
    } else {
        LiveCards(state, moved, heroTop - movedTop, area)
    }
    Box(Modifier.fillMaxWidth().padding(top = spacing.tvSafeVertical).graphicsLayer { alpha = tabs.value }) { monoLive.topBar() }
}

/** The category list and what it opens. */
@Composable
private fun LiveCards(state: LivePageState, moved: Boolean, below: Dp, modifier: Modifier) {
    val gap = MonoThemeTokens.spacing.lg
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(gap)) {
        // What lies under the screen's edge is not drawn until focus moves the page up for the first time.
        val cut = Modifier.fillMaxHeight().padding(bottom = if (moved || state.wasMoved) 0.dp else below)
        LiveListColumn(state, cut)
        Column(cut.weight(1f)) {
            LiveContentHeader(state)
            LiveContentArea(state, Modifier.fillMaxWidth().weight(1f))
        }
    }
}
