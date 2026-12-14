package tv.own.owntv.mobile.ui.player

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.scale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.core.files.AudioDetails
import tv.own.owntv.core.files.AudioLyrics
import tv.own.owntv.core.files.AudioTags
import tv.own.owntv.core.files.AudioWaveform
import kotlin.math.abs
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.player.AudioRepeat
import tv.own.owntv.player.MediaKind
import tv.own.owntv.player.OwnTVPlayer
import tv.own.owntv.player.audioArtwork
import tv.own.owntv.player.audioLyrics
import tv.own.owntv.player.audioTags
import tv.own.owntv.player.StreamInfoLabel
import tv.own.owntv.player.StreamInfoRow
import tv.own.owntv.player.displayText
import tv.own.owntv.player.titleRes

private enum class AudioSheet { LYRICS, QUEUE, INFO }

private val AudioWhite = Color(0xFFEEF4F2)
private val AudioMuted = Color(0xFF9FB0AC)
private val AudioCream = Color(0xFFF1E6D4)
private val AudioBlack = Color(0xFF0B0F0E)
private val AudioCyan = Color(0xFF2DD4CF)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AudioPlayerScreen(player: OwnTVPlayer, onMinimize: () -> Unit, onClose: () -> Unit) {
    val activity = LocalActivity.current
    LaunchedEffect(activity) {
        activity?.let { it.requestedOrientation = ScreenOrientation.player(it, turned = false) }
    }
    val meta by player.currentMeta.collectAsStateWithLifecycle()
    val queue by player.audioQueue.collectAsStateWithLifecycle()
    val shuffle by player.audioShuffle.collectAsStateWithLifecycle()
    val repeat by player.audioRepeat.collectAsStateWithLifecycle()
    val nav by player.nav.collectAsStateWithLifecycle()
    val playing by player.isPlaying.collectAsStateWithLifecycle()
    val position by player.position.collectAsStateWithLifecycle()
    val duration by player.duration.collectAsStateWithLifecycle()
    val engine by player.engineChip.collectAsStateWithLifecycle()
    val failure by player.errorInfo.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val settings = koinInject<SettingsRepository>()
    val onlineLyrics by settings.onlineLyrics.collectAsStateWithLifecycle(null)
    val onlineCovers by settings.onlineCovers.collectAsStateWithLifecycle(null)
    val file = meta.localFile
    val track = meta.jellyfinTrack
    val http = koinInject<okhttp3.OkHttpClient>()
    val tags by produceState<AudioTags?>(null, file, track) {
        value = null
        value = player.audioTags(meta)
    }
    val artwork by produceState<Bitmap?>(null, file, track, tags, onlineCovers) {
        value = null
        value = player.audioArtwork(meta, tags, onlineCovers == true, http)
    }
    val lyrics by produceState<AudioLyrics?>(null, file, track, tags, onlineLyrics) {
        value = null
        value = player.audioLyrics(meta, tags, onlineLyrics == true, http)
    }
    val waveform by produceState(emptyList<Float>(), file) {
        value = emptyList()
        file?.let { value = AudioWaveform.load(context, it) }
    }
    val accent = remember(artwork) { AudioDetails.accent(artwork)?.let { Color(it) } ?: AudioCyan }
    var sheet by remember { mutableStateOf<AudioSheet?>(null) }
    var menu by remember { mutableStateOf(false) }
    val backKeepsPlaying by settings.audioBackKeepsPlaying.collectAsStateWithLifecycle(true)
    // Back shrinks the player to the mini player, or stops the music, as the user chose.
    BackHandler {
        when {
            sheet == AudioSheet.LYRICS -> sheet = null
            backKeepsPlaying -> onMinimize()
            else -> onClose()
        }
    }
    val title = tags?.title ?: meta.title.orEmpty()
    val artist = tags?.artist.orEmpty()
    val hasModes = queue.items.isNotEmpty() && queue.items.all { it.kind == MediaKind.AUDIO }
    val info by produceState(emptyList<StreamInfoRow>(), sheet, file, engine) {
        if (sheet == AudioSheet.INFO) value = player.streamInfo()
    }
    val playLabel = stringResource(if (playing) R.string.content_downloads_pause else R.string.content_play)
    val playIcon = if (playing) MobileIcons.Pause else MobileIcons.PlayArrow
    val blurred = remember(artwork) {
        artwork?.let { it.scale(7, 7).asImageBitmap() }
    }

    Box(Modifier.fillMaxSize().background(AudioBlack)) {
        blurred?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.46f) }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            listOf(if (blurred != null) Color.Black.copy(alpha = 0.26f) else Color(0xFF12302E),
                Color.Black.copy(alpha = 0.76f)),
        )))
        BoxWithConstraints(
            Modifier.fillMaxSize().safeDrawingPadding(),
            contentAlignment = Alignment.Center,
        ) {
            val artSize = minOf(maxWidth - 44.dp, maxHeight * 0.42f, 340.dp)
            if (sheet == AudioSheet.LYRICS) {
                Column(Modifier.widthIn(max = 440.dp).fillMaxHeight().padding(horizontal = 22.dp, vertical = 20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PhoneCover(artwork, accent, Modifier.size(44.dp), 8.dp)
                        Column(Modifier.weight(1f)) {
                            PhoneLabel(title, 14, weight = FontWeight.Bold)
                            PhoneLabel(artist, 12, color = AudioMuted)
                        }
                        IconButton(onClick = { sheet = null }) {
                            Icon(MobileIcons.KeyboardArrowDown, stringResource(R.string.common_back), tint = AudioMuted)
                        }
                    }
                    val current = lyrics
                    if (current == null) {
                        Box(Modifier.weight(1f).fillMaxWidth().padding(top = 20.dp)) {
                            PhoneLabel(stringResource(R.string.audio_no_lyrics), 13, color = AudioMuted)
                        }
                    } else {
                        val index = current.currentLine(position)
                        val scroll = rememberLazyListState()
                        LaunchedEffect(index) {
                            if (index >= 0 && !scroll.isScrollInProgress) scroll.animateScrollToItem((index - 2).coerceAtLeast(0))
                        }
                        LazyColumn(
                            Modifier.weight(1f).fillMaxWidth().padding(top = 20.dp), state = scroll,
                            verticalArrangement = Arrangement.spacedBy(13.dp),
                        ) {
                            itemsIndexed(current.lines) { i, line ->
                                val time = line.timestampMs
                                val color = when {
                                    i == index -> accent
                                    index >= 0 && i < index -> AudioWhite.copy(alpha = 0.24f)
                                    time == null -> AudioCream
                                    else -> AudioWhite.copy(alpha = 0.48f)
                                }
                                PhoneLabel(line.text, if (i == index) 24 else 19, color = color, weight = FontWeight.SemiBold, maxLines = 4,
                                    modifier = Modifier.fillMaxWidth().then(
                                        if (time != null) Modifier.clickable { player.seekTo(time) } else Modifier,
                                    ),
                                )
                            }
                        }
                        PhoneLabel(stringResource(current.source.labelRes), 10, color = AudioMuted)
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        PhoneAudioControl(MobileIcons.SkipPrevious, stringResource(R.string.settings_remote_button_previous), 42.dp, nav.hasPrev, onClick = player::previous)
                        PhoneAudioControl(playIcon, playLabel, 62.dp, primary = accent, onClick = player::togglePlayPause)
                        PhoneAudioControl(MobileIcons.SkipNext, stringResource(R.string.settings_remote_button_next), 42.dp, nav.hasNext, onClick = player::next)
                    }
                }
            } else {
                Column(Modifier.widthIn(max = 440.dp).fillMaxHeight().padding(horizontal = 22.dp, vertical = 14.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        IconButton(onClick = onMinimize) {
                            Icon(MobileIcons.KeyboardArrowDown, stringResource(R.string.audio_minimize), tint = AudioMuted)
                        }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            PhoneLabel(tags?.album.orEmpty(), 12, color = AudioMuted)
                        }
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(MobileIcons.MoreHoriz, stringResource(R.string.common_nav_more), tint = AudioMuted)
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.player_tool_info)) },
                                    onClick = { menu = false; sheet = AudioSheet.INFO })
                                DropdownMenuItem(text = { Text(engine.orEmpty()) }, onClick = { menu = false; player.toggleVodEngine() })
                                DropdownMenuItem(text = { Text(stringResource(R.string.content_close)) }, onClick = { menu = false; onClose() })
                            }
                        }
                    }
                    Spacer(Modifier.height(15.dp))
                    PhoneCover(
                        artwork, accent,
                        Modifier.align(Alignment.CenterHorizontally).size(artSize).pointerInput(player, lyrics != null) {
                            var displacement = Offset.Zero
                            detectDragGestures(
                                onDragStart = { displacement = Offset.Zero },
                                onDragEnd = {
                                    val threshold = 36.dp.toPx()
                                    when {
                                        abs(displacement.x) >= threshold && abs(displacement.x) > abs(displacement.y) ->
                                            if (displacement.x < 0) player.next() else player.previous()
                                        displacement.y <= -threshold -> sheet = if (lyrics != null) AudioSheet.LYRICS else AudioSheet.QUEUE
                                    }
                                },
                            ) { change, amount -> change.consume(); displacement += amount }
                        },
                        16.dp,
                    )
                    Spacer(Modifier.height(22.dp))
                    PhoneLabel(title, 21, weight = FontWeight.Bold, maxLines = 2)
                    if (artist.isNotBlank()) PhoneLabel(artist, 13, color = AudioCream)
                    if (failure != null) PhoneLabel(stringResource(R.string.player_playback_error), 12, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(9.dp))
                    PhoneWaveform(position, duration, waveform, accent, file, player::seekTo)
                    Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        PhoneAudioControl(MobileIcons.SwapHoriz, stringResource(R.string.audio_shuffle), 34.dp, hasModes,
                            active = accent.takeIf { shuffle }, onClick = player::toggleAudioShuffle)
                        PhoneAudioControl(MobileIcons.SkipPrevious, stringResource(R.string.settings_remote_button_previous), 42.dp, nav.hasPrev, onClick = player::previous)
                        PhoneAudioControl(playIcon, playLabel, 62.dp, primary = accent, onClick = player::togglePlayPause)
                        PhoneAudioControl(MobileIcons.SkipNext, stringResource(R.string.settings_remote_button_next), 42.dp, nav.hasNext, onClick = player::next)
                        PhoneAudioControl(MobileIcons.Refresh, stringResource(R.string.audio_repeat), 34.dp, hasModes,
                            active = accent.takeIf { repeat != AudioRepeat.OFF }, onClick = player::cycleAudioRepeat)
                    }
                    Spacer(Modifier.weight(1f))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                        TextButton(onClick = { sheet = AudioSheet.LYRICS }) { PhoneLabel(stringResource(R.string.audio_lyrics), 11, color = AudioMuted) }
                        TextButton(onClick = { sheet = AudioSheet.QUEUE }) { PhoneLabel(stringResource(R.string.audio_up_next), 11, color = AudioMuted) }
                        TextButton(onClick = { sheet = AudioSheet.INFO }) { PhoneLabel(stringResource(R.string.player_tool_info), 11, color = AudioMuted) }
                    }
                }
            }
        }
    }

    if (sheet == AudioSheet.QUEUE || sheet == AudioSheet.INFO) ModalBottomSheet(
        onDismissRequest = { sheet = null }, containerColor = Color(0xFF191613), contentColor = AudioWhite,
    ) {
        if (sheet == AudioSheet.QUEUE) {
            PhoneLabel(stringResource(R.string.audio_up_next), 16, weight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 22.dp))
            LazyColumn(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                itemsIndexed(queue.items) { index, item ->
                    val details by produceState<AudioTags?>(null, item.localFile) {
                        value = item.localFile?.let { AudioDetails.tags(context, it) }
                    }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .background(if (index == queue.index) accent.copy(alpha = 0.18f) else Color.Transparent)
                            .clickable { player.playAudioQueueItem(index); sheet = null }.padding(9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        PhoneCover(details?.artwork ?: artwork, accent, Modifier.size(32.dp), 5.dp)
                        PhoneLabel(details?.title ?: item.title.orEmpty(), 13, color = if (index == queue.index) accent else AudioWhite,
                            modifier = Modifier.weight(1f))
                        details?.durationMs?.let { PhoneLabel(audioTime(it), 11, color = AudioMuted) }
                    }
                }
            }
        } else {
            Column(Modifier.padding(horizontal = 22.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PhoneLabel(stringResource(R.string.player_tool_info), 16, weight = FontWeight.Bold)
                tags?.album?.let { PhoneDetail(stringResource(R.string.audio_album), it) }
                if (queue.items.isNotEmpty()) PhoneDetail(stringResource(R.string.audio_track),
                    stringResource(R.string.player_time_progress, (queue.index + 1).toString(), queue.items.size.toString()))
                info.filter { it.label in setOf(StreamInfoLabel.FORMAT, StreamInfoLabel.AUDIO, StreamInfoLabel.BITRATE) }
                    .forEach { PhoneDetail(stringResource(it.label.titleRes), it.value.displayText(resources)) }
                file?.name?.let { PhoneDetail(stringResource(R.string.audio_file), it) }
                TextButton(onClick = player::toggleVodEngine) { PhoneLabel(engine.orEmpty(), 12, color = accent) }
            }
        }
    }
}

@Composable
private fun PhoneLabel(
    label: String, size: Int, modifier: Modifier = Modifier, color: Color = AudioWhite,
    weight: FontWeight = FontWeight.Normal, maxLines: Int = 1,
) {
    Text(label, modifier, color = color, fontSize = size.sp, fontWeight = weight,
        maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun PhoneDetail(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PhoneLabel(label, 12, color = AudioMuted, modifier = Modifier.width(80.dp), maxLines = 2)
        PhoneLabel(value, 13, color = AudioCream, maxLines = 3)
    }
}

@Composable
private fun PhoneCover(artwork: Bitmap?, accent: Color, modifier: Modifier, radius: Dp) {
    val shape = RoundedCornerShape(radius)
    Box(modifier.shadow(12.dp, shape).clip(shape).background(Color(0xFF132826)), contentAlignment = Alignment.Center) {
        if (artwork != null) Image(artwork.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(MobileIcons.MusicNote, null, Modifier.fillMaxSize(0.35f), tint = accent)
    }
}

@Composable
private fun PhoneAudioControl(
    icon: ImageVector, label: String, size: Dp, enabled: Boolean = true,
    primary: Color? = null, active: Color? = null, onClick: () -> Unit,
) {
    val tint = if (primary != null) Color(0xFF1A1205) else active ?: AudioWhite
    Box(
        Modifier.size(size)
            .shadow(if (primary != null) 10.dp else 0.dp, CircleShape, ambientColor = primary ?: Color.Black, spotColor = primary ?: Color.Black)
            .clip(CircleShape).background(primary ?: Color.White.copy(alpha = if (enabled) 0.12f else 0.06f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, Modifier.size(if (primary != null) 25.dp else 16.dp), tint = tint.copy(alpha = if (enabled) 1f else 0.35f))
        if (active != null) Box(Modifier.align(Alignment.BottomCenter).offset(y = (-2).dp).size(4.dp).clip(CircleShape).background(active))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhoneWaveform(
    position: Long, duration: Long, waveform: List<Float>, accent: Color,
    file: tv.own.owntv.core.files.LocalFile?, onSeek: (Long) -> Unit,
) {
    var dragging by remember(file) { mutableStateOf<Float?>(null) }
    val fraction = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val progress = dragging ?: fraction
    Box(Modifier.fillMaxWidth().height(36.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxWidth().height(28.dp)) {
            if (waveform.isEmpty()) {
                val top = center.y - 2.dp.toPx()
                val height = 4.dp.toPx()
                val curve = CornerRadius(2.dp.toPx())
                drawRoundRect(Color.White.copy(alpha = 0.18f), Offset(0f, top), Size(size.width, height), curve)
                drawRoundRect(accent, Offset(0f, top), Size(size.width * progress, height), curve)
            } else {
                val step = size.width / waveform.size
                waveform.forEachIndexed { index, peak ->
                    val height = (0.12f + peak * 0.88f) * size.height
                    val tint = if ((index + 0.5f) * step <= size.width * progress) accent else Color.White.copy(alpha = 0.22f)
                    drawRoundRect(tint, Offset(index * step, center.y - height / 2),
                        Size(step * 0.52f, height), CornerRadius(2.dp.toPx()))
                }
            }
        }
        Slider(
            modifier = Modifier.fillMaxWidth(),
            value = progress,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { onSeek((it * duration).toLong()) }
                dragging = null
            },
            enabled = duration > 0,
            colors = SliderDefaults.colors(
                thumbColor = Color.Transparent, activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent,
                disabledThumbColor = Color.Transparent, disabledActiveTrackColor = Color.Transparent, disabledInactiveTrackColor = Color.Transparent,
            ),
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        PhoneLabel(audioTime(position), 11, color = AudioMuted)
        PhoneLabel(audioTime(duration), 11, color = AudioMuted)
    }
}

private fun audioTime(ms: Long): String = android.text.format.DateUtils.formatElapsedTime(ms / 1000)
