package tv.own.owntv.mobile.ui.screens.recordings

import tv.own.owntv.core.storage.StorageAccess

internal fun recordingExportName(title: String, remoteName: String?): String {
    val stem = StorageAccess.sanitize(title)
    val extension = remoteName?.substringAfterLast('.', "")?.lowercase()
    return if (extension == "mp4" || extension == "ts") "$stem.$extension" else stem
}
