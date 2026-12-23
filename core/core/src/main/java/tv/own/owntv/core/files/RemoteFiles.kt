package tv.own.owntv.core.files

import tv.own.owntv.core.download.DownloadServer
import tv.own.owntv.core.download.DownloadServerProfile

/**
 * Files' WebDAV tab: a server folder read into the same [FileListing] a device folder gives, so both
 * apps draw, sort and play both tabs with one set of code.
 */
class RemoteFiles(private val webdav: DownloadServer) {
    /** The folders and media files of [path] on [server], with same-name subtitles and lyrics beside them. */
    suspend fun webdav(server: DownloadServerProfile, path: List<String>): FileListing =
        FileListing(webdav.entries(server, path).mapNotNull { entry ->
            val kind = LocalFiles.classify(entry.name, entry.folder) ?: return@mapNotNull null
            LocalFile(webdav.fileUrl(server, path, entry.name), entry.name, kind, entry.sizeBytes, entry.modifiedAt)
        })

    /** The sign-in the player sends with each of [server]'s files. */
    suspend fun webdavHeaders(server: DownloadServerProfile): String? = webdav.readHeaders(server)

    /** A subtitle, lyrics or cover beside a WebDAV file copied into [directory] for the player; null when it cannot be read. */
    suspend fun webdavSidecar(server: DownloadServerProfile, subtitle: LocalFile, directory: java.io.File): java.io.File? = try {
        // Named after the file and its version, so a film opened again reuses the copy.
        val target = java.io.File(directory, "${subtitle.location.hashCode()}_${subtitle.modifiedAt}_${subtitle.sizeBytes}.${subtitle.extension}")
        if (target.isFile) target else webdav.read(server, subtitle.location, MAX_SUBTITLE_BYTES)?.let { bytes ->
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                directory.mkdirs()
                target.writeBytes(bytes)
                target
            }
        }
    } catch (_: java.io.IOException) { null }

    companion object {
        private const val MAX_SUBTITLE_BYTES = 16L * 1024 * 1024
    }
}
