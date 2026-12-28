package tv.own.owntv.player

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.files.AudioTags
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.MonoProgressBar
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.animationsOn

private val PILL_LIVE_RED = Color(0xFFEF4444)
private const val EQ_BARS = 5

/**
 * Minimized top-bar Audio-Only pill matching the editorial Mono stage, preserving the two-stage
 * D-pad focus trap (Stage 1: whole pill focus → OK enters Stage 2 trapped controls → Back returns).
 */
@Composable
fun AudioNowPlayingBar(
    player: PlaybackEngine,
    isLive: Boolean,
    canPrev: Boolean,
    canNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onExpand: () -> Unit,
    onClose: () -> Unit,
    focusable: Boolean,
    modifier: Modifier = Modifier,
    entryFocusRequester: FocusRequester? = null,
    favorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
) {
    val colors = MonoThemeTokens.colors
    val layoutDirection = LocalLayoutDirection.current
    val isPlaying by player.isPlaying.collectAsStateWithLifecycle()
    val meta by player.currentMeta.collectAsStateWithLifecycle()
    val volume by player.volume.collectAsStateWithLifecycle()
    val audioFile = meta.localFile?.takeIf { meta.kind == MediaKind.AUDIO }
    val localAudio = audioFile != null
    val context = LocalContext.current
    val http = koinInject<okhttp3.OkHttpClient>()
    val onlineCovers by koinInject<SettingsRepository>().onlineCovers.collectAsStateWithLifecycle(null)
    val details by produceState<AudioTags?>(null, audioFile) { value = audioTags(context, meta) }
    val artwork by produceState<Bitmap?>(null, audioFile, details, onlineCovers) {
        value = audioArtwork(context, meta, details, onlineCovers == true, http)
    }
    val positionState = player.position.collectAsStateWithLifecycle()
    val duration by player.duration.collectAsStateWithLifecycle()
    val seekStep by player.seekStepMs.collectAsStateWithLifecycle()

    var hasFocus by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(false) }
    var pendingReturn by remember { mutableStateOf(false) }
    val pillFocus = remember { FocusRequester() }

    val slotCount = 7
    val requesters = remember { List(slotCount) { FocusRequester() } }
    val seekable = !isLive && duration > 0L
    val skipsTracks = isLive || localAudio
    val canBack = if (skipsTracks) canPrev else seekable
    val canForward = if (skipsTracks) canNext else seekable
    val enabled = booleanArrayOf(canBack, true, canForward, !localAudio && onToggleFavorite != null, true, true, true)
    val navSlots = (0 until slotCount).filter { enabled[it] }
    var focusedSlot by remember { mutableIntStateOf(1) }

    val expanded = (hasFocus || active) && focusable
    val hasTime = !isLive && duration > 0L
    val displayTitle = cleanHudTitle(details?.title ?: meta.title)

    fun moveFocus(dir: Int) {
        val pos = navSlots.indexOf(focusedSlot)
        val next = pos + dir
        if (pos >= 0 && next in navSlots.indices) {
            focusedSlot = navSlots[next]
            runCatching { requesters[focusedSlot].requestFocus() }
        }
    }

    LaunchedEffect(active) {
        if (active) {
            focusedSlot = if (1 in navSlots) 1 else navSlots.first()
            runCatching { requesters[focusedSlot].requestFocus() }
        } else if (pendingReturn) {
            pendingReturn = false
            runCatching { pillFocus.requestFocus() }
        }
    }
    LaunchedEffect(focusable) { if (!focusable) { active = false; pendingReturn = false } }
    if (active) BackHandler { pendingReturn = true; active = false }

    Box(
        modifier = modifier
            .onFocusChanged { hasFocus = it.hasFocus }
            .onPreviewKeyEvent { ev ->
                if (!active || ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.key.horizontalDirection(layoutDirection)) {
                    HorizontalDirection.START -> { moveFocus(-1); true }
                    HorizontalDirection.END -> { moveFocus(1); true }
                    null -> ev.key == Key.DirectionUp || ev.key == Key.DirectionDown
                }
            }
            .focusGroup(),
    ) {
        if (!expanded) {
            MinimizedAudioPill(
                title = displayTitle,
                artwork = artwork,
                logoUrl = meta.logoUrl,
                isPlaying = isPlaying,
                isLive = isLive,
            )
        } else {
            ExpandedAudioPill(
                title = displayTitle,
                subtitle = if (isLive) meta.localizedSubtitle() else details?.artist,
                artwork = artwork,
                logoUrl = meta.logoUrl,
                isPlaying = isPlaying,
                isLive = isLive,
                hasTime = hasTime,
                position = { positionState.value },
                duration = duration,
                active = active,
                hasFocus = hasFocus,
                localAudio = localAudio,
                skipsTracks = skipsTracks,
                muted = volume <= 0,
                favorite = favorite,
                enabled = enabled,
                requesters = requesters,
                onFocusedSlot = { focusedSlot = it },
                onBackStep = { if (skipsTracks) onPrev() else player.seekBy(-seekStep) },
                onTogglePlay = { player.togglePlayPause() },
                onForwardStep = { if (skipsTracks) onNext() else player.seekBy(seekStep) },
                onToggleFavorite = onToggleFavorite,
                onToggleMute = player::toggleMute,
                onExpand = onExpand,
                onClose = onClose,
            )
        }

        Box(
            Modifier
                .matchParentSize()
                .focusRequester(pillFocus)
                .then(entryFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                .focusProperties { canFocus = focusable && !active }
                .clickable(remember { MutableInteractionSource() }, null) { active = true },
        )
    }
}

/** Compact top-bar pill (`[art] ||| Title · ● LIVE`) matching mockup 08. */
@Composable
private fun MinimizedAudioPill(
    title: String,
    artwork: Bitmap?,
    logoUrl: String?,
    isPlaying: Boolean,
    isLive: Boolean,
) {
    val colors = MonoThemeTokens.colors
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .height(44.dp)
            .widthIn(max = 360.dp)
            .clip(shape)
            .background(colors.popupSurfaceBare)
            .border(1.dp, colors.popupBorder, shape)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AudioMiniThumb(artwork, logoUrl, size = 28)
        Equalizer(playing = isPlaying, color = colors.accent, modifier = Modifier.size(16.dp, 12.dp))
        MonoText(
            text = title,
            style = MonoThemeTokens.typography.label.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (isLive) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(PILL_LIVE_RED))
            MonoText(
                text = stringResource(R.string.player_live),
                style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.Bold),
                color = colors.onSurfaceMuted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ExpandedAudioPill(
    title: String,
    subtitle: String?,
    artwork: Bitmap?,
    logoUrl: String?,
    isPlaying: Boolean,
    isLive: Boolean,
    hasTime: Boolean,
    position: () -> Long,
    duration: Long,
    active: Boolean,
    hasFocus: Boolean,
    localAudio: Boolean,
    skipsTracks: Boolean,
    muted: Boolean,
    favorite: Boolean,
    enabled: BooleanArray,
    requesters: List<FocusRequester>,
    onFocusedSlot: (Int) -> Unit,
    onBackStep: () -> Unit,
    onTogglePlay: () -> Unit,
    onForwardStep: () -> Unit,
    onToggleFavorite: (() -> Unit)?,
    onToggleMute: () -> Unit,
    onExpand: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val shape = MonoThemeTokens.shapes.large
    val borderColor = if (active) colors.accent else if (hasFocus) colors.focusFill else colors.popupBorder
    Column(
        modifier = Modifier
            .clip(shape)
            .background(colors.popupSurfaceBare)
            .border(if (hasFocus || active) 2.dp else 1.dp, borderColor, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AudioMiniThumb(artwork, logoUrl, size = 40)
            Column(Modifier.width(210.dp)) {
                MonoText(
                    text = title,
                    style = MonoThemeTokens.typography.label.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                    modifier = if (hasFocus) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isLive) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(PILL_LIVE_RED))
                        MonoText(stringResource(R.string.player_live), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1)
                    } else if (hasTime) {
                        val timeText = stringResource(R.string.player_time_progress, formatTime(position()), formatTime(duration)).westernDigits()
                        MonoText(timeText, style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1)
                    } else if (!subtitle.isNullOrBlank()) {
                        MonoText(subtitle, style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                MonoAudioPillBtn(0, if (skipsTracks) OwnTVIcon.SKIP_PREVIOUS else OwnTVIcon.SEEK_BACK, active && enabled[0], enabled[0], requesters, onFocusedSlot, onClick = onBackStep)
                MonoAudioPillBtn(1, if (isPlaying) OwnTVIcon.PAUSE else OwnTVIcon.PLAY, active, true, requesters, onFocusedSlot, primary = true, onClick = onTogglePlay)
                MonoAudioPillBtn(2, if (skipsTracks) OwnTVIcon.SKIP_NEXT else OwnTVIcon.SEEK_FORWARD, active && enabled[2], enabled[2], requesters, onFocusedSlot, onClick = onForwardStep)
                if (!localAudio && onToggleFavorite != null) {
                    MonoAudioPillBtn(3, OwnTVIcon.FAVORITE, active && enabled[3], enabled[3], requesters, onFocusedSlot, filled = favorite, onClick = onToggleFavorite)
                }
                MonoAudioPillBtn(
                    4,
                    if (muted) OwnTVIcon.VOLUME_MUTE else OwnTVIcon.VOLUME_HIGH,
                    active,
                    true,
                    requesters,
                    onFocusedSlot,
                    description = stringResource(if (muted) R.string.player_unmute else R.string.player_mute),
                    onClick = onToggleMute,
                )
                MonoAudioPillBtn(5, OwnTVIcon.EXPAND, active, true, requesters, onFocusedSlot, onClick = onExpand)
                MonoAudioPillBtn(6, OwnTVIcon.CLOSE, active, true, requesters, onFocusedSlot, onClick = onClose)
            }
        }
        if (hasTime) {
            Spacer(Modifier.height(6.dp))
            val frac = (position().toFloat() / duration.toFloat()).coerceIn(0f, 1f)
            MonoProgressBar(progress = frac, modifier = Modifier.fillMaxWidth(), height = 3.dp, alwaysLtr = true)
        }
    }
}

@Composable
private fun AudioMiniThumb(artwork: Bitmap?, logoUrl: String?, size: Int) {
    val colors = MonoThemeTokens.colors
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(MonoThemeTokens.shapes.small)
            .background(colors.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        when {
            artwork != null -> Image(artwork.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            !logoUrl.isNullOrBlank() -> ChannelLogoTile(
                logoUrl = logoUrl,
                modifier = Modifier.fillMaxSize(),
                imageModifier = Modifier.fillMaxSize().padding(3.dp),
                fill = Color.Transparent,
                surface = colors.surfaceVariant,
            ) { OwnTVIcon(OwnTVIcon.HEADPHONES, tint = colors.onSurfaceMuted, modifier = Modifier.size((size * 0.55f).dp)) }
            else -> OwnTVIcon(OwnTVIcon.HEADPHONES, tint = colors.onSurfaceMuted, modifier = Modifier.size((size * 0.55f).dp))
        }
    }
}

@Composable
private fun MonoAudioPillBtn(
    slot: Int,
    icon: OwnTVIcon,
    focusable: Boolean,
    enabled: Boolean,
    requesters: List<FocusRequester>,
    onFocused: (Int) -> Unit,
    primary: Boolean = false,
    filled: Boolean = false,
    description: String? = null,
    onClick: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val size = if (primary) 38.dp else 34.dp
    val bg = when {
        focused -> colors.focusFill
        primary -> colors.buttonFill
        else -> Color.Transparent
    }
    val ink = if (focused) colors.onFocus else colors.onBackground
    Box(
        modifier = Modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.35f)
            .clip(CircleShape)
            .background(bg)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .focusRequester(requesters[slot])
            .onFocusChanged { if (it.isFocused) onFocused(slot) }
            .focusProperties { canFocus = focusable && enabled }
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        OwnTVIcon(icon, tint = ink, filled = filled || primary, modifier = Modifier.size(if (primary) 20.dp else 18.dp))
    }
}

/** Animated equalizer bars that dance while playing and freeze flat when paused or animations are off. */
@Composable
internal fun Equalizer(playing: Boolean, color: Color, modifier: Modifier) {
    if (playing && animationsOn) DancingEqualizer(color, modifier) else EqualizerBars(color, modifier) { 0.20f }
}

@Composable
private fun DancingEqualizer(color: Color, modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "eq")
    val heights = (0 until EQ_BARS).map { i ->
        transition.animateFloat(
            initialValue = 0.25f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(420 + i * 90, easing = LinearEasing), RepeatMode.Reverse),
            label = "eqBar$i",
        )
    }
    EqualizerBars(color, modifier) { heights[it].value }
}

@Composable
private fun EqualizerBars(color: Color, modifier: Modifier, heightOf: (Int) -> Float) {
    Canvas(modifier) {
        val gap = size.width * 0.12f
        val barW = (size.width - gap * (EQ_BARS - 1)) / EQ_BARS
        for (i in 0 until EQ_BARS) {
            val bh = size.height * heightOf(i)
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (barW + gap), size.height - bh),
                size = Size(barW, bh),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}
