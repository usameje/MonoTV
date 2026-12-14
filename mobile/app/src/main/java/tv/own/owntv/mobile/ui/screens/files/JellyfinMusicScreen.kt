package tv.own.owntv.mobile.ui.screens.files

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.jellyfin.JellyfinClient
import tv.own.owntv.core.jellyfin.JellyfinMusicFolder
import tv.own.owntv.core.jellyfin.JellyfinMusicItem
import tv.own.owntv.core.jellyfin.JellyfinProgress
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileBottomSheet
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.player.rememberResumeGate
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageButton
import tv.own.owntv.mobile.ui.stage.StageButtonStyle
import tv.own.owntv.mobile.ui.stage.StageIcon
import tv.own.owntv.mobile.ui.stage.StageMenuItem
import tv.own.owntv.mobile.ui.stage.StageRadii
import tv.own.owntv.mobile.ui.stage.StageRow
import tv.own.owntv.mobile.ui.stage.StageSearchField
import tv.own.owntv.mobile.ui.stage.StageSettingRow
import tv.own.owntv.mobile.ui.stage.StageSheetHeader
import tv.own.owntv.mobile.ui.stage.StageTag
import tv.own.owntv.mobile.ui.stage.StageTagTone
import tv.own.owntv.mobile.ui.stage.StageTool
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageClickable
import tv.own.owntv.mobile.ui.stage.stageText
import tv.own.owntv.player.OwnTVPlayer

private enum class MusicTab(val label: Int) {
    ARTISTS(R.string.jellyfin_music_artists),
    RECENT(R.string.jellyfin_music_recent),
    PLAYED(R.string.jellyfin_music_recently_played),
}

/** One step of the browser, kept while deeper steps are open so Back shows it again without a reload. */
private class MusicLevel(val folder: JellyfinMusicFolder, val opener: JellyfinMusicItem? = null) {
    var entries by mutableStateOf(emptyList<JellyfinMusicItem>())
    var page by mutableIntStateOf(0)
    var loadedPage by mutableIntStateOf(-1)
    var more by mutableStateOf(false)
    var failed by mutableStateOf(false)
    val loaded: Boolean get() = loadedPage >= 0
}

private const val ARTIST = "MusicArtist"
private const val ALBUM = "MusicAlbum"

/**
 * The television's music browser for a thumb: the same levels (library view, artist, album), the same search,
 * playing mark, empty and loading states, with tool chips for the views and tiles sized for a phone.
 */
@Composable
internal fun JellyfinMusicScreen(
    sources: List<SourceEntity>,
    player: OwnTVPlayer,
    onClose: () -> Unit,
    onPlay: suspend (Long, List<JellyfinMusicItem>, JellyfinMusicItem, Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var source by remember(sources.map { it.id }) { mutableStateOf(sources.singleOrNull()) }
    val server = source
    if (server != null) {
        key(server.id) {
            MusicLibrary(server, player, { if (sources.size > 1) source = null else onClose() }, onPlay, modifier)
        }
        return
    }
    BackHandler { onClose() }
    Column(modifier) {
        MusicHeader(stringResource(R.string.jellyfin_music), null, onClose)
        sources.forEach { option ->
            StageSettingRow(
                title = option.name,
                icon = MobileIcons.Storage,
                subtitle = option.url.toUri().host,
                onClick = { source = option },
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun MusicLibrary(
    server: SourceEntity,
    player: OwnTVPlayer,
    onBack: () -> Unit,
    onPlay: suspend (Long, List<JellyfinMusicItem>, JellyfinMusicItem, Long) -> Unit,
    modifier: Modifier,
    client: JellyfinClient = koinInject(),
    progress: JellyfinProgress = koinInject(),
) {
    val scope = rememberCoroutineScope()
    val resumeGate = rememberResumeGate()
    var tab by remember { mutableStateOf(MusicTab.ARTISTS) }
    val stack = remember { mutableStateListOf(MusicLevel(JellyfinMusicFolder.Artists)) }
    var query by remember { mutableStateOf("") }
    val trimmed = query.trim()
    val search = remember(trimmed) { trimmed.takeIf { it.isNotEmpty() }?.let { MusicLevel(JellyfinMusicFolder.Search(it)) } }
    // A search shows in place of the library view; an artist or album opened from it sits on top.
    val level = if (stack.size == 1 && search != null) search else stack.last()
    var retry by remember { mutableIntStateOf(0) }
    var playFailed by remember { mutableStateOf(false) }
    val nowPlaying by player.currentMeta.collectAsStateWithLifecycle()
    val playingId = nowPlaying.jellyfinTrack?.id

    fun back() = when {
        stack.size > 1 -> { stack.removeAt(stack.lastIndex); Unit }
        query.isNotEmpty() -> query = ""
        else -> onBack()
    }

    fun select(next: MusicTab) {
        tab = next
        query = ""
        stack.clear()
        stack.add(MusicLevel(when (next) {
            MusicTab.ARTISTS -> JellyfinMusicFolder.Artists
            MusicTab.RECENT -> JellyfinMusicFolder.Recent
            MusicTab.PLAYED -> JellyfinMusicFolder.Played(progress.recentlyPlayedMusic(server))
        }))
    }

    fun open(item: JellyfinMusicItem) {
        val folder = item.openFolder()
        if (folder != null) {
            stack.add(MusicLevel(folder, item))
            return
        }
        val shown = level
        scope.launch {
            try {
                val queue = if (shown.folder is JellyfinMusicFolder.Album) shown.entries
                    else item.albumId?.let { client.musicAlbum(server, it) }.orEmpty().ifEmpty { listOf(item) }
                resumeGate(progress.musicPosition(server, item)) { at -> scope.launch { onPlay(server.id, queue, item, at) } }
            } catch (_: IOException) {
                playFailed = true
            }
        }
    }

    fun playAlbum(shuffle: Boolean) {
        val queue = level.entries.takeIf { it.isNotEmpty() } ?: return
        // Play is the album in order and Shuffle in a random one, whatever the queue was set to before.
        if (player.audioShuffle.value != shuffle) player.toggleAudioShuffle()
        scope.launch { onPlay(server.id, queue, if (shuffle) queue.random() else queue.first(), 0L) }
    }

    LaunchedEffect(level, level.page, retry) {
        if (level.page <= level.loadedPage) return@LaunchedEffect
        val folder = level.folder
        if (folder is JellyfinMusicFolder.Search) delay(300)
        try {
            if (folder is JellyfinMusicFolder.Album) {
                level.entries = client.musicAlbum(server, folder.id)
                level.more = false
            } else {
                val result = client.music(server, folder, level.page)
                level.entries = (if (level.page == 0) result.items else level.entries + result.items).distinctBy { it.id }
                level.more = result.hasMore
            }
            level.failed = false
            level.loadedPage = level.page
        } catch (_: IOException) {
            level.failed = true
        }
    }
    BackHandler { back() }

    Column(modifier) {
        MusicHeader(
            if (stack.size == 1) stringResource(R.string.jellyfin_music) else level.opener?.title.orEmpty(),
            server.name.takeIf { stack.size == 1 },
            ::back,
        )
        if (stack.size == 1) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MusicTab.entries.forEach { option ->
                    StageTool(onClick = { if (option != tab || query.isNotEmpty()) select(option) },
                        label = stringResource(option.label), on = option == tab)
                }
            }
            StageSearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(R.string.common_search),
                onClear = { query = "" },
                clearLabel = stringResource(R.string.common_clear),
                modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 6.dp),
            )
        }
        key(level) {
            val shown = level
            val gridState = rememberLazyGridState()
            val listState = rememberLazyListState()
            val grid = shown.folder is JellyfinMusicFolder.Artists || shown.folder is JellyfinMusicFolder.Recent ||
                shown.folder is JellyfinMusicFolder.Artist
            when {
                shown.entries.isEmpty() && shown.failed -> MusicState(MobileIcons.Warning, stringResource(R.string.files_music_unreachable)) {
                    StageButton(onClick = { shown.failed = false; retry++ }, text = stringResource(R.string.common_retry))
                }
                shown.entries.isEmpty() && !shown.loaded -> MusicLoading(grid)
                shown.entries.isEmpty() -> MusicState(MobileIcons.MusicNote, when (val folder = shown.folder) {
                    JellyfinMusicFolder.Artists, JellyfinMusicFolder.Recent -> stringResource(R.string.files_music_empty_library)
                    is JellyfinMusicFolder.Played -> stringResource(R.string.files_music_empty_played)
                    is JellyfinMusicFolder.Search -> stringResource(R.string.search_nothing_found, folder.query)
                    else -> stringResource(R.string.files_music_empty_folder)
                })
                shown.folder is JellyfinMusicFolder.Album -> AlbumPage(shown, playingId, listState, ::open, ::playAlbum)
                grid -> {
                    LoadMore(shown) { gridState.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) to it.totalItemsCount } }
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(108.dp),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(shown.entries, key = { it.id }) { item -> MusicTile(item) { open(item) } }
                    }
                }
                else -> {
                    LoadMore(shown) { listState.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) to it.totalItemsCount } }
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 24.dp),
                    ) {
                        if (shown.folder is JellyfinMusicFolder.Search) {
                            musicGroup(R.string.jellyfin_music_artists, shown.entries.filter { it.type == ARTIST }, playingId, ::open)
                            musicGroup(R.string.files_music_albums, shown.entries.filter { it.type == ALBUM }, playingId, ::open)
                            musicGroup(R.string.files_music_songs, shown.entries.filter { it.type != ARTIST && it.type != ALBUM }, playingId, ::open)
                        } else {
                            items(shown.entries, key = { it.id }) { item -> MusicRow(item, item.id == playingId, null) { open(item) } }
                        }
                    }
                }
            }
        }
    }
    if (playFailed) {
        MobileBottomSheet(onDismissRequest = { playFailed = false }) {
            StageSheetHeader(stringResource(R.string.files_music_unreachable))
            StageMenuItem(stringResource(R.string.common_ok), onClick = { playFailed = false }, icon = MobileIcons.Check)
        }
    }
}

/** The way back, the level's name (16 / 800) and, at the top level, the server's name under it. */
@Composable
private fun MusicHeader(title: String, server: String?, onBack: () -> Unit) {
    val palette = LocalStagePalette.current
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 14.dp, top = 6.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StageTool(onClick = onBack, icon = MobileIcons.ArrowBack, contentDescription = stringResource(R.string.common_back))
        Column(Modifier.weight(1f)) {
            Text(title, style = stageText(16f, 800), color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (server != null) Text(server, style = stageText(11.5f, 500), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun LazyListScope.musicGroup(heading: Int, rows: List<JellyfinMusicItem>, playingId: String?, open: (JellyfinMusicItem) -> Unit) {
    if (rows.isEmpty()) return
    item(key = "heading-$heading") {
        Text(stringResource(heading), Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp),
            style = stageText(14f, 800), color = LocalStagePalette.current.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    items(rows, key = { it.id }) { item -> MusicRow(item, item.id == playingId, null) { open(item) } }
}

/** Asks for the next page while the list is within a screen of its end. */
@Composable
private fun LoadMore(level: MusicLevel, position: () -> Pair<Int, Int>) {
    LaunchedEffect(level) {
        snapshotFlow(position).collect { (last, total) ->
            if (level.more && !level.failed && level.loadedPage == level.page && last >= total - 12) level.page++
        }
    }
}

/** An artist or album: the square picture (12 dp corners), its name, and an album's artist under it. */
@Composable
private fun MusicTile(item: JellyfinMusicItem, onClick: () -> Unit) {
    val palette = LocalStagePalette.current
    val interaction = remember { MutableInteractionSource() }
    Column(Modifier.stageClickable(interaction, onClick, null)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(StageRadii.Poster))) {
            MusicArt(item.artwork, if (item.type == ARTIST) MobileIcons.Person else MobileIcons.MusicNote, 36.dp)
        }
        Text(item.title, Modifier.padding(top = 7.dp), style = stageText(12.5f, 700), color = palette.text,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (item.type == ALBUM) item.artist?.let {
            Text(it, style = stageText(11.5f, 500), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun AlbumPage(
    level: MusicLevel,
    playingId: String?,
    listState: LazyListState,
    open: (JellyfinMusicItem) -> Unit,
    playAlbum: (Boolean) -> Unit,
) {
    val palette = LocalStagePalette.current
    val tracks = level.entries
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = 24.dp)) {
        item(key = "album") {
            Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(120.dp).clip(RoundedCornerShape(StageRadii.Poster))) {
                        MusicArt(level.opener?.artwork ?: tracks.first().artwork, MobileIcons.MusicNote, 40.dp)
                    }
                    Column(Modifier.weight(1f)) {
                        (level.opener?.artist ?: tracks.first().artist)?.let {
                            Text(it, style = stageText(15f, 700), color = palette.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        val total = tracks.sumOf { it.durationMs ?: 0L }
                        Text(
                            listOfNotNull(
                                pluralStringResource(R.plurals.files_music_song_count, tracks.size, tracks.size),
                                total.takeIf { it > 0 }?.let { DateUtils.formatElapsedTime(it / 1000) },
                            ).joinToString(stringResource(R.string.content_epg_bits_separator)),
                            style = stageText(12f, 500), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StageButton(onClick = { playAlbum(false) }, text = stringResource(R.string.content_play), icon = MobileIcons.PlayArrow,
                        style = StageButtonStyle.PRIMARY, modifier = Modifier.weight(1f))
                    StageButton(onClick = { playAlbum(true) }, text = stringResource(R.string.audio_shuffle), icon = MobileIcons.SwapHoriz,
                        modifier = Modifier.weight(1f))
                }
            }
        }
        itemsIndexed(tracks, key = { _, it -> it.id }) { index, item -> MusicRow(item, item.id == playingId, index + 1) { open(item) } }
    }
}

/**
 * A song, an artist or an album as a row. With [number] it is an album's track: the number (an accent note
 * while it plays) and no picture. The playing song reads in the accent with "Now playing" in place of its length.
 */
@Composable
private fun MusicRow(item: JellyfinMusicItem, playing: Boolean, number: Int?, onClick: () -> Unit) {
    val palette = LocalStagePalette.current
    val accent = stageAccent.accent
    val separator = stringResource(R.string.content_epg_bits_separator)
    val line = when (item.type) {
        ARTIST -> null
        ALBUM -> item.artist
        else -> if (number != null) null else listOfNotNull(item.artist, item.album).joinToString(separator).ifEmpty { null }
    }
    StageRow(onClick = onClick, minHeight = if (number != null) 48.dp else 60.dp, current = playing) {
        if (number != null) {
            Box(Modifier.width(24.dp), contentAlignment = Alignment.CenterEnd) {
                if (playing) StageIcon(MobileIcons.MusicNote, 16.dp, accent)
                else Text(number.toString(), style = stageText(12.5f, 700), color = palette.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp))) {
                MusicArt(item.artwork, if (item.type == ARTIST) MobileIcons.Person else MobileIcons.MusicNote, 20.dp)
            }
        }
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(item.title, style = stageText(14f, 700), color = if (playing) accent else palette.text,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (line != null) Text(line, style = stageText(11.5f, 500), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (playing) {
            StageTag(stringResource(R.string.shell_now_playing), tone = StageTagTone.ACCENT)
        } else {
            item.durationMs?.takeIf { it > 0 && item.type != ARTIST && item.type != ALBUM }?.let {
                Text(DateUtils.formatElapsedTime(it / 1000), style = stageText(12f, 600), color = palette.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The item's picture, over the muted [fallback] glyph that shows while it loads or when there is none. */
@Composable
private fun BoxScope.MusicArt(url: String?, fallback: ImageVector, glyph: androidx.compose.ui.unit.Dp) {
    val palette = LocalStagePalette.current
    Box(Modifier.matchParentSize().background(palette.ink.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
        StageIcon(fallback, glyph, palette.muted)
    }
    if (url != null) {
        AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
    }
}

/** Flat placeholders in the shape of what is loading: tiles for a grid, rows for a list. */
@Composable
private fun MusicLoading(grid: Boolean) {
    val fill = LocalStagePalette.current.ink.copy(alpha = 0.06f)
    if (grid) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(108.dp),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            userScrollEnabled = false,
        ) {
            items(9) {
                Column {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).background(fill, RoundedCornerShape(StageRadii.Poster)))
                    Box(Modifier.padding(top = 7.dp).fillMaxWidth(0.62f).height(12.dp).background(fill, RoundedCornerShape(4.dp)))
                }
            }
        }
    } else {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
            repeat(6) {
                Row(Modifier.height(60.dp), horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).background(fill, RoundedCornerShape(8.dp)))
                    Box(Modifier.fillMaxWidth(0.55f).height(13.dp).background(fill, RoundedCornerShape(4.dp)))
                }
            }
        }
    }
}

/** An empty or failed view: the glyph in a 64 dp circle, the message, then [action] (Retry). */
@Composable
private fun MusicState(icon: ImageVector, message: String, action: (@Composable () -> Unit)? = null) {
    val palette = LocalStagePalette.current
    Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(64.dp).background(palette.ink.copy(alpha = 0.06f), CircleShape), contentAlignment = Alignment.Center) {
            StageIcon(icon, 28.dp, palette.muted)
        }
        Text(message, style = stageText(13f, 500), color = palette.muted)
        action?.invoke()
    }
}
