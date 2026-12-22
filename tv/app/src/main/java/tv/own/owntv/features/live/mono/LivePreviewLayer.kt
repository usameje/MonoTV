package tv.own.owntv.features.live.mono

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.features.live.LivePerf
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.player.ExoPreviewSurface
import tv.own.owntv.player.LivePreviewEngine
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

/** The channel the hero and the preview show: the focused one after its rest. Only those two read it. */
@Stable
internal class LiveHeroState {
    var channel by mutableStateOf<ChannelEntity?>(null)
}

/** A failure must stay this long before it is said, so the one of the channel just left never flashes up. */
private const val NOTE_DELAY_MS = 250L
private const val FADE_MS = 180

/**
 * The preview behind the whole page: one surface for the cards and the guide, so it never starts over. Until a
 * picture plays, and when none can, the page's colour is there; the hero names the channel with its logo, so a
 * logo stands here only over the timetable, which has no hero. [guide] is 1 while the timetable is open, where
 * the scrims are stronger.
 */
@Composable
internal fun LivePreviewLayer(hero: LiveHeroState, engine: LivePreviewEngine, showVideo: Boolean, guide: State<Float>, modifier: Modifier = Modifier) {
    val state by engine.state.collectAsStateWithLifecycle()
    LaunchedEffect(state) { if (state == LivePreviewEngine.State.PLAYING) LivePerf.previewPlaying() }
    val background = MonoThemeTokens.colors.background
    val playing = showVideo && state == LivePreviewEngine.State.PLAYING
    val cover = animateFloatAsState(if (playing) 0f else 1f, if (playing) ownTvTween(FADE_MS) else snap())
    Box(modifier.fillMaxSize().background(background)) {
        if (showVideo && state != LivePreviewEngine.State.IDLE && state != LivePreviewEngine.State.ERROR) {
            ExoPreviewSurface(engine = engine, centerCrop = true, modifier = Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = cover.value }.background(background)) {
            hero.channel?.let { PreviewLogo(it, Modifier.graphicsLayer { alpha = guide.value }) }
        }
        PreviewScrims(background, guide)
    }
}

/** At the end side, in the upper half. */
@Composable
private fun PreviewLogo(channel: ChannelEntity, modifier: Modifier) {
    val colors = MonoThemeTokens.colors
    Box(modifier.fillMaxWidth().fillMaxHeight(LOGO_AREA), contentAlignment = Alignment.CenterEnd) {
        Box(Modifier.fillMaxWidth(0.5f), contentAlignment = Alignment.Center) {
            ChannelLogoTile(
                logoUrl = channel.displayLogoUrl,
                modifier = Modifier.size(160.dp, 96.dp),
                fill = Color.Transparent,
                surface = colors.background,
            ) { OwnTVIcon(OwnTVIcon.LIVE_TV, colors.onSurfaceMuted.copy(alpha = 0.45f), Modifier.size(40.dp)) }
        }
    }
}

private const val LOGO_AREA = 0.46f

@Composable
private fun PreviewScrims(background: Color, guide: State<Float>) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Behind the hero's text, from the start edge.
    val start = arrayOf(0f to background.copy(alpha = 0.90f), 0.34f to background.copy(alpha = 0.72f), 0.66f to Color.Transparent)
    val side = if (rtl) start.map { (at, color) -> 1f - at to color }.reversed().toTypedArray() else start
    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(*side)))
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                0f to background.copy(alpha = 0.72f), 0.16f to background.copy(alpha = 0.10f),
                0.33f to background.copy(alpha = 0.20f), 0.515f to background.copy(alpha = 0.90f), 0.66f to background, 1f to background,
            ),
        ),
    )
    // The timetable begins higher: the picture stays bright above it only.
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = guide.value }.background(
            Brush.verticalGradient(0f to Color.Transparent, 0.12f to background.copy(alpha = 0.20f), 0.27f to background.copy(alpha = 0.86f), 0.45f to background.copy(alpha = 0.95f)),
        ),
    )
}

/** Why the preview of [channel] shows no picture; null while it plays or is starting. */
@Composable
internal fun rememberPreviewNote(liveVm: LiveViewModel, channel: ChannelEntity?, offline: Boolean): PreviewNote? {
    val enabled by liveVm.livePreviewEnabled.collectAsStateWithLifecycle()
    val state by liveVm.previewEngine.state.collectAsStateWithLifecycle()
    val failure by liveVm.previewEngine.error.collectAsStateWithLifecycle()
    val info by liveVm.previewEngine.errorInfo.collectAsStateWithLifecycle()
    val blocked by liveVm.previewBlockedSingleSession.collectAsStateWithLifecycle()
    val noLink by liveVm.previewNoLink.collectAsStateWithLifecycle()
    val now = if (channel == null) null else LivePreviewPolicy.note(
        PreviewFacts(
            enabled = enabled,
            offline = offline,
            playing = state == LivePreviewEngine.State.PLAYING,
            blocked = blocked,
            noLink = noLink,
            failed = state == LivePreviewEngine.State.ERROR,
            failure = failure,
            reason = info?.reason,
        ),
    )
    val note by produceState<PreviewNote?>(null, channel?.id, now) {
        value = null
        if (now == null) return@produceState
        delay(NOTE_DELAY_MS)
        value = now
    }
    return note
}
