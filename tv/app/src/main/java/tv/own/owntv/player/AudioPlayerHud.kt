package tv.own.owntv.player

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.files.AudioTags
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.format.localizedDecimal
import tv.own.owntv.ui.shared.components.MonoProgressBar
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val ARTWORK_SIZE = 260.dp
private val LIVE_RED = Color(0xFFEF4444)

/**
 * Editorial Apple TV+ / Music style Audio-Only stage:
 * - Subtle dark tonal vignette with zero live blur / RenderEffect.
 * - Large sharp rounded artwork on start, generous typography on end.
 * - Razor-thin strictly LTR progress bar + frameless bottom transport bar.
 */
@Composable
internal fun AudioPlayerHud(
    player: PlaybackEngine,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    onReturnToVideo: (() -> Unit)? = null,
) {
    val meta by player.currentMeta.collectAsStateWithLifecycle()
    val nav by player.nav.collectAsStateWithLifecycle()
    val position by player.position.collectAsStateWithLifecycle()
    val duration by player.duration.collectAsStateWithLifecycle()
    val playing by player.isPlaying.collectAsStateWithLifecycle()
    val speed by player.speed.collectAsStateWithLifecycle()
    val volume by player.volume.collectAsStateWithLifecycle()
    val sleepTimer = koinInject<SleepTimer>()
    val context = LocalContext.current
    val settings = koinInject<SettingsRepository>()
    val http = koinInject<okhttp3.OkHttpClient>()
    val onlineCovers by settings.onlineCovers.collectAsStateWithLifecycle(null)
    val file = meta.localFile
    val tags by produceState<AudioTags?>(null, file) { value = audioTags(context, meta) }
    val artwork by produceState<Bitmap?>(null, file, tags, onlineCovers) {
        value = audioArtwork(context, meta, tags, onlineCovers == true, http)
    }
    val streamInfo by produceState(emptyList<StreamInfoRow>(), file, playing) { value = player.streamInfo() }
    val audioSpec = streamInfo.firstNotNullOfOrNull { it.value as? StreamInfoValue.Audio }

    var dialog by remember { mutableStateOf(HudDialog.NONE) }
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(dialog) {
        if (dialog == HudDialog.NONE) runCatching { playFocus.requestFocus() }
    }

    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val isLive = player.isLiveContent
    val title = cleanHudTitle(tags?.title ?: meta.title)
    val subtitle = tags?.artist ?: meta.localizedSubtitle()
    val techLine = audioStageTechLine(audioSpec, isLive, file?.extension?.uppercase())

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to colors.background,
                    0.5f to colors.surface.copy(alpha = 0.65f),
                    1f to colors.background,
                ),
            )
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.MediaPlayPause -> { player.togglePlayPause(); true }
                    Key.MediaNext -> { player.next(); true }
                    Key.MediaPrevious -> { player.previous(); true }
                    else -> false
                }
            }
            .padding(horizontal = spacing.tvSafeHorizontal, vertical = spacing.tvSafeVertical),
    ) {
        Row(
            modifier = Modifier.align(Alignment.CenterStart).fillMaxWidth().padding(bottom = 72.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(48.dp),
        ) {
            EditorialArtworkCard(artwork = artwork, logoUrl = meta.logoUrl)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AudioStageEyebrow(isLive = isLive, playing = playing)
                MonoText(
                    text = title,
                    style = MonoThemeTokens.typography.display,
                    color = colors.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
                if (!subtitle.isNullOrBlank()) {
                    MonoText(
                        text = subtitle,
                        style = MonoThemeTokens.typography.heading,
                        color = colors.onBackground.copy(alpha = 0.78f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textDirection = TextDirection.Content,
                    )
                }
                if (techLine.isNotBlank()) {
                    MonoText(
                        text = techLine,
                        style = MonoThemeTokens.typography.meta,
                        color = colors.onSurfaceMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textDirection = TextDirection.Ltr,
                    )
                }
            }
        }

        Column(
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!isLive && duration > 0L) {
                EditorialAudioTimeline(position, duration)
            }
            EditorialAudioTransportRow(
                playing = playing,
                canPrev = nav.hasPrev,
                canNext = nav.hasNext,
                playFocus = playFocus,
                onPrev = { player.previous() },
                onTogglePlay = { player.togglePlayPause() },
                onNext = { player.next() },
                onReturnToVideo = onReturnToVideo,
                onMinimize = onMinimize,
                onSleepTimer = { dialog = HudDialog.SLEEP_TIMER },
                onMore = { dialog = HudDialog.MORE },
            )
        }
    }

    AudioStagePanels(
        dialog = dialog,
        player = player,
        sleepTimer = sleepTimer,
        speed = speed,
        volume = volume,
        onSwitchDialog = { dialog = it },
        onClose = onClose,
        onDismiss = { dialog = HudDialog.NONE },
    )
}

@Composable
private fun EditorialArtworkCard(artwork: Bitmap?, logoUrl: String?) {
    val colors = MonoThemeTokens.colors
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .size(ARTWORK_SIZE)
            .clip(shape)
            .background(colors.surfaceVariant)
            .border(1.dp, colors.popupBorder, shape),
        contentAlignment = Alignment.Center,
    ) {
        when {
            artwork != null -> Image(
                bitmap = artwork.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            !logoUrl.isNullOrBlank() -> AsyncImage(
                model = logoUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(24.dp),
            )
            else -> OwnTVIcon(OwnTVIcon.HEADPHONES, tint = colors.onSurfaceMuted, modifier = Modifier.size(64.dp))
        }
    }
}

@Composable
private fun AudioStageEyebrow(isLive: Boolean, playing: Boolean) {
    val colors = MonoThemeTokens.colors
    val sep = stringResource(R.string.player_metadata_separator)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (isLive) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(LIVE_RED))
            MonoText(
                text = stringResource(R.string.player_live_radio),
                style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                color = colors.onBackground,
                maxLines = 1,
            )
        }
        Equalizer(playing = playing, color = colors.accent, modifier = Modifier.size(18.dp, 14.dp))
        MonoText(
            text = sep + stringResource(R.string.player_audio_only_mode),
            style = MonoThemeTokens.typography.meta,
            color = colors.onSurfaceMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun EditorialAudioTimeline(positionMs: Long, durationMs: Long) {
    val frac = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            MonoText(
                text = formatTime(positionMs).westernDigits(),
                style = MonoThemeTokens.typography.meta,
                color = MonoThemeTokens.colors.onSurfaceMuted,
                maxLines = 1,
            )
            MonoProgressBar(progress = frac, modifier = Modifier.weight(1f), height = 3.dp, alwaysLtr = true)
            MonoText(
                text = formatTime(durationMs).westernDigits(),
                style = MonoThemeTokens.typography.meta,
                color = MonoThemeTokens.colors.onSurfaceMuted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun EditorialAudioTransportRow(
    playing: Boolean,
    canPrev: Boolean,
    canNext: Boolean,
    playFocus: FocusRequester,
    onPrev: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onReturnToVideo: (() -> Unit)?,
    onMinimize: () -> Unit,
    onSleepTimer: () -> Unit,
    onMore: () -> Unit,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = Modifier.fillMaxWidth().focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (canPrev) HudIconAction(icon = OwnTVIcon.SKIP_PREVIOUS, onClick = onPrev)
            HudIconAction(
                icon = if (playing) OwnTVIcon.PAUSE else OwnTVIcon.PLAY,
                onClick = onTogglePlay,
                modifier = Modifier.focusRequester(playFocus),
            )
            if (canNext) HudIconAction(icon = OwnTVIcon.SKIP_NEXT, onClick = onNext)
            Spacer(Modifier.width(8.dp))
            if (onReturnToVideo != null) {
                HudTextAction(
                    label = stringResource(R.string.player_return_to_video),
                    icon = OwnTVIcon.VIDEO,
                    onClick = onReturnToVideo,
                )
            }
            HudTextAction(
                label = stringResource(R.string.audio_minimize),
                icon = OwnTVIcon.PIP,
                onClick = onMinimize,
            )
            Spacer(Modifier.weight(1f))
            HudTextAction(
                label = stringResource(R.string.player_sleep_timer),
                icon = OwnTVIcon.BEDTIME,
                onClick = onSleepTimer,
            )
            HudTextAction(
                label = stringResource(R.string.common_nav_more),
                icon = OwnTVIcon.MORE,
                onClick = onMore,
            )
        }
    }
}

@Composable
private fun AudioStagePanels(
    dialog: HudDialog,
    player: PlaybackEngine,
    sleepTimer: SleepTimer,
    speed: Double,
    volume: Int,
    onSwitchDialog: (HudDialog) -> Unit,
    onClose: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (dialog) {
        HudDialog.SLEEP_TIMER -> MonoSleepTimerPanel(sleepTimer, null, onBack = onDismiss)
        HudDialog.SPEED -> MonoSpeedPanel(speed, { player.setSpeed(it); onDismiss() }, onBack = onDismiss)
        HudDialog.VOLUME -> MonoVolumePanel(player, onBack = onDismiss)
        HudDialog.MORE -> PlayerMorePanel(
            MorePanelArgs(
                player = player,
                zoomMode = ZoomMode.FIT,
                speed = speed,
                volume = volume,
                hasSources = false,
                backendToggleLabel = null,
                backendToggleActive = false,
                infoOn = false,
                favorite = false,
                recordingThis = false,
                otherChannelsCount = 0,
                onToggleBackend = null,
                onOpenDialog = onSwitchDialog,
                onPip = null,
                onAudioMode = null,
                onMultiview = null,
                onRecordThis = null,
                onToggleFavorite = null,
                onPreviousChannel = null,
                onOtherChannels = null,
                onToggleInfo = onClose,
                onReport = {},
                onDismiss = onDismiss,
            ),
        )
        else -> Unit
    }
}

@Composable
private fun audioStageTechLine(audio: StreamInfoValue.Audio?, isLive: Boolean, ext: String?): String {
    val sep = stringResource(R.string.player_metadata_separator)
    val parts = buildList {
        audio?.codec?.takeIf { it.isNotBlank() }?.let { add(it.uppercase()) } ?: ext?.let { add(it) }
        audio?.sampleRateHz?.let { rate ->
            add(stringResource(R.string.player_stream_khz, localizedDecimal(rate / 1000.0)).westernDigits())
        }
        if (isLive) add(stringResource(R.string.player_video_decode_paused))
    }
    return parts.joinToString(sep)
}
