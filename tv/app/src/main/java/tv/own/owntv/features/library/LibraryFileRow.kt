package tv.own.owntv.features.library

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.io.File
import java.io.IOException
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.files.AudioDetails
import tv.own.owntv.core.files.LocalFile
import tv.own.owntv.core.files.LocalFileKind
import tv.own.owntv.core.files.LocalFileProgress
import tv.own.owntv.core.files.LocalFiles
import tv.own.owntv.features.downloads.fileSize
import tv.own.owntv.features.files.FilesMediaPreview
import tv.own.owntv.features.home.timeLeftText
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.format.vodRuntime
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Where the pictures of a folder's files come from: the files, [folderCover] beside them and, when [online], the web. */
@Stable
internal class FilePictures(val media: FilesMediaPreview, val folderCover: LocalFile?, val online: Boolean)

@Composable
internal fun rememberFilePictures(folder: LoadedFolder?, online: Boolean): FilePictures {
    val http = koinInject<OkHttpClient>()
    val media = remember(http) { FilesMediaPreview(http) }
    return remember(media, folder?.listing, online) { FilePictures(media, folder?.listing?.audioCover(), online) }
}

/** One file or folder. [progress] is where it was left, null when it starts from the beginning. */
@Composable
internal fun FileRow(
    file: LocalFile,
    pictures: FilePictures,
    progress: LocalFileProgress?,
    onClick: () -> Unit,
    onHold: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val folder = file.kind == LocalFileKind.FOLDER
    val picture = filePicture(file, pictures)
    LibraryListItem(
        title = file.name,
        line = if (folder) folderLine(file) else mediaLine(file, pictures.media),
        onClick = onClick,
        onHold = onHold,
        modifier = modifier,
        hint = when {
            folder -> MonoHint(R.string.settings_key_open)
            progress != null -> MonoHint(R.string.common_resume, R.string.content_key_options)
            else -> MonoHint.PLAY
        },
        status = progress?.let { p ->
            RowStatus(minutesLeft(p.positionMs, p.durationMs)?.let { timeLeftText(it) }, progress = playedPart(p.positionMs, p.durationMs))
        } ?: RowStatus(),
    ) {
        if (picture != null) {
            Image(picture.asImageBitmap(), contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            OwnTVIcon(file.icon, MonoThemeTokens.colors.onSurfaceMuted, Modifier.size(24.dp))
        }
    }
}

/** How much of a file was played, 0 to 1. */
internal fun playedPart(positionMs: Long, durationMs: Long): Float =
    if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

private val LocalFile.icon: OwnTVIcon
    get() = when (kind) {
        LocalFileKind.FOLDER -> OwnTVIcon.FOLDER
        LocalFileKind.AUDIO, LocalFileKind.AUDIO_SIDECAR -> OwnTVIcon.AUDIO
        LocalFileKind.VIDEO, LocalFileKind.SUBTITLE -> OwnTVIcon.VIDEO
    }

/** How many items are in folders already counted. A folder that changed has another date, so it is counted again. */
private val folderCounts = LruCache<LocalFile, Int>(512)

/** Rows that only rush past are not read. */
private const val SETTLE_MS = 150L

@Composable
private fun folderLine(folder: LocalFile): String {
    val count by produceState(folderCounts.get(folder), folder) {
        // A server is not asked for every folder it shows.
        if (value != null || folder.remote) return@produceState
        delay(SETTLE_MS)
        value = try {
            LocalFiles.list(File(folder.location)).itemCount().also { folderCounts.put(folder, it) }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }
    return count?.let { pluralStringResource(R.plurals.library_item_count, it, it) }.orEmpty()
}

/** "Video · 24 min · 1.2 GB"; a song's artist stands after its kind. */
@Composable
private fun mediaLine(file: LocalFile, media: FilesMediaPreview): String {
    val context = LocalContext.current
    val audio = file.kind == LocalFileKind.AUDIO
    val facts by produceState<Pair<String?, Long?>>(null to null, file) {
        delay(SETTLE_MS)
        val tags = if (audio) AudioDetails.tags(context, file) else null
        value = tags?.artist to (tags?.durationMs ?: media.details(file)?.durationMs)
    }
    val (artist, durationMs) = facts
    return listOfNotNull(
        stringResource(if (audio) R.string.player_stream_audio else R.string.player_stream_video),
        artist,
        durationMs?.let { vodRuntime(maxOf(60L, it / 1000).toInt()) },
        file.sizeBytes?.let { fileSize(it) },
    ).joinToString(stringResource(R.string.content_epg_bits_separator))
}

@Composable
private fun filePicture(file: LocalFile, pictures: FilePictures): Bitmap? {
    val context = LocalContext.current
    val picture by produceState<Bitmap?>(null, file, pictures) {
        value = when (file.kind) {
            LocalFileKind.AUDIO -> pictures.media.audioArtwork(context, AudioDetails.tags(context, file), pictures.folderCover, pictures.online)
                ?: pictures.media.thumbnail(file)
            else -> pictures.media.thumbnail(file)
        }
    }
    return picture
}
