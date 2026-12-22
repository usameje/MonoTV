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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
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
import tv.own.owntv.ui.components.mono.hintBarPlace
import tv.own.owntv.ui.components.mono.rememberHintRoom
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

private const val FADE_MS = 180

/** Where the pills over the cards begin, and where the timetable does, as a share of the page. */
private const val TOP_PILLS = 0.475f
private const val TOP_GUIDE = 0.25f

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
 * one row of pills and a grid of channel cards across the page. It is complete without any guide.
 *
 * Nothing moves with focus: the hero stays over the cards, only the tabs fade. The timetable
 * ([MonoLiveGuideView]) takes the hero's and the cards' place over the same preview.
 */
@Composable
internal fun MonoLiveScreen(monoLive: MonoLiveHost, calls: LivePageCalls, modifier: Modifier = Modifier) {
    val liveVm: LiveViewModel = koinViewModel()
    val page: LivePageViewModel = koinViewModel()
    val hero = remember { LiveHeroState() }
    val now = rememberLiveMinute()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val spacing = MonoThemeTokens.spacing
        val gridWidth = maxWidth - spacing.tvSafeHorizontal * 2
        val fit = remember(gridWidth) { gridFit(gridWidth.value, CardSizes.liveChannelWidth.value, spacing.lg.value) }
        val state = rememberLivePageState(liveVm, page, hero, monoLive, calls, now, fit)
        val guide = animateFloatAsState(if (page.guideOpen) 1f else 0f, ownTvTween(FADE_MS))
        val sealed by liveVm.selectedSealed.collectAsStateWithLifecycle()
        val previewOn by liveVm.livePreviewEnabled.collectAsStateWithLifecycle()
        LivePreviewLayer(hero, liveVm.previewEngine, calls.previewEnabled && previewOn && !sealed, guide)
        LiveFrame(state, monoLive, maxHeight, calls)
        LivePageOverlays(state, monoLive, calls)
    }
}

/** The hero, the tabs, and below them the cards or the timetable. */
@Composable
private fun BoxScope.LiveFrame(
    state: LivePageState,
    monoLive: MonoLiveHost,
    height: Dp,
    calls: LivePageCalls,
) {
    val spacing = MonoThemeTokens.spacing
    val guideOpen = state.page.guideOpen
    val hints = remember { MonoHintState() }
    val top = height * if (guideOpen) TOP_GUIDE else TOP_PILLS
    // The tabs show whenever focus is on them, over the timetable too.
    val tabs = animateFloatAsState(if (state.contentFocused) 0f else 1f, ownTvTween(FADE_MS))
    if (!guideOpen) {
        Box(
            Modifier.fillMaxWidth(0.62f).height(top - spacing.lg).padding(start = spacing.tvSafeHorizontal),
            contentAlignment = Alignment.BottomStart,
        ) {
            val emptyList = if (state.content.hasNoChannel) monoCategoryText(selectedLabel(state)) else null
            LiveHero(state.hero, state.liveVm, state.slot.now, monoLive.isOffline, emptyList)
        }
    }

    val area = Modifier
        .fillMaxWidth()
        .height(height - top)
        .align(Alignment.BottomCenter)
        .onFocusChanged { state.contentFocused = it.hasFocus }
        .padding(start = spacing.tvSafeHorizontal, end = spacing.tvSafeHorizontal)
    if (guideOpen) {
        MonoLiveGuideView(
            monoLive, state.page, state.hero, calls.previewEnabled, calls.restoreFocus, calls.onRestored,
            calls.onPlayChannel, calls.onPlayCatchup, calls.onOpenFullscreen, calls.onEntryHook,
            onClose = state::cardsAfterGuide,
            modifier = area.padding(bottom = spacing.tvSafeVertical),
        )
    } else {
        Column(area) {
            LivePillRow(state, Modifier.padding(bottom = spacing.sm))
            CompositionLocalProvider(LocalMonoHint provides hints) {
                LiveContentArea(state, Modifier.fillMaxWidth().weight(1f).padding(bottom = rememberHintRoom()))
            }
        }
        LiveHintBar(state, hints, Modifier.align(Alignment.BottomEnd).hintBarPlace())
    }
    Box(Modifier.fillMaxWidth().padding(top = spacing.tvSafeVertical).graphicsLayer { alpha = tabs.value }) { monoLive.topBar() }
}

/** What OK and holding OK do on the focused card; nothing while a menu is open over the page. */
@Composable
private fun LiveHintBar(state: LivePageState, hints: MonoHintState, modifier: Modifier) {
    val hint = hints.hint.takeUnless { state.overlay.hasAnyModal } ?: return
    val liveVm = state.liveVm
    val twoStep by liveVm.livePreviewOnOk.collectAsStateWithLifecycle()
    val enabled by liveVm.livePreviewEnabled.collectAsStateWithLifecycle()
    val blocked by liveVm.previewBlockedSingleSession.collectAsStateWithLifecycle()
    val pane by liveVm.paneChannel.collectAsStateWithLifecycle()
    val channel = state.cards.latest?.channel
    val previews = channel != null && okAction(twoStep, enabled && !blocked, pane?.id, channel.id) == OkAction.PREVIEW
    MonoHintBar(if (previews) MonoHint.PREVIEW else hint, modifier)
}
