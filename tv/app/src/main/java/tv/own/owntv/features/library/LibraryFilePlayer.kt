package tv.own.owntv.features.library

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.io.File
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.core.categorylock.FileCategories
import tv.own.owntv.core.categorylock.PlaybackGate
import tv.own.owntv.core.customize.ItemCategory
import tv.own.owntv.core.files.FilesDownload
import tv.own.owntv.core.files.LocalFile
import tv.own.owntv.core.files.LocalFileKind
import tv.own.owntv.core.files.LocalFiles
import tv.own.owntv.core.files.RemoteFiles
import tv.own.owntv.features.shell.ShellContentState
import tv.own.owntv.features.shell.host.PlayerMode
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.player.playLocalFiles
import tv.own.owntv.core.nav.MainSection

/** Plays, downloads and deletes Files' files. */
internal class LibraryFilePlayer(
    private val state: ShellContentState,
    private val context: Context,
    val player: PlaybackEngine,
    private val gate: PlaybackGate,
    private val categories: FileCategories,
    private val remote: RemoteFiles,
    private val downloads: FilesDownload,
) {
    /** [file] of [folder] from [position], with the folder's other files after it. */
    fun play(folder: LoadedFolder, file: LocalFile, position: Long, profile: Long?) {
        val listing = folder.listing ?: return
        state.scope.launch {
            whenAllowed(folder.files, file) { queue ->
                val server = (folder.place as? ServerPlace)?.server
                val headers = server?.let { remote.webdavHeaders(it) }
                state.libraryKey = file.name
                state.host.playback.openFullscreen(MainSection.FILES)
                state.liveVm.stopPreview()
                if (server == null) {
                    player.playLocalFiles(context, listing, queue, file, position, profile)
                } else {
                    player.playLocalFiles(context, listing, queue, file, position, profile, headers) { subtitle ->
                        remote.webdavSidecar(server, subtitle, File(context.cacheDir, "webdav_subtitles"))
                    }
                }
                if (file.kind == LocalFileKind.AUDIO) {
                    player.enterAudioOnly()
                    state.shellVm.playerMode.value = PlayerMode.AUDIO_HUD
                }
            }
        }
    }

    fun download(place: ServerPlace, file: LocalFile) {
        state.scope.launch {
            val category = categories.ofPaths(listOf(file.location))[file.location]
            gate.run(category ?: ItemCategory.Found(null)) { downloads.webdav(place.server, file) }
        }
    }

    /** False when the file is still there. */
    suspend fun delete(file: LocalFile): Boolean =
        player.deleteLocalFile(file) { LocalFiles.delete(context.contentResolver, file) }

    /**
     * Runs [play] when the category lock and the profile allow [file], with those of [entries] they allow too: a
     * download or a recording keeps its category in Files.
     */
    private suspend fun whenAllowed(entries: List<LocalFile>, file: LocalFile, play: suspend (queue: List<LocalFile>) -> Unit) {
        val found = categories.ofPaths(entries.map { it.location } + file.location)
        gate.run(found[file.location] ?: ItemCategory.Found(null)) {
            play(entries.filter { e -> found[e.location]?.let { gate.allows(it) } != false })
        }
    }
}

@Composable
internal fun rememberFilePlayer(state: ShellContentState): LibraryFilePlayer {
    val context = LocalContext.current
    val player = koinInject<PlaybackEngine>()
    val gate = koinInject<PlaybackGate>()
    val categories = koinInject<FileCategories>()
    val remote = koinInject<RemoteFiles>()
    val downloads = koinInject<FilesDownload>()
    return remember(state, context) { LibraryFilePlayer(state, context, player, gate, categories, remote, downloads) }
}
