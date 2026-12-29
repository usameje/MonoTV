package tv.own.owntv.features.downloads

import android.content.Context
import android.net.Uri
import android.os.storage.StorageManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.DownloadEntity
import tv.own.owntv.core.download.DownloadActivityTracker.ActiveDownload
import tv.own.owntv.core.download.DownloadQueue
import tv.own.owntv.core.download.DownloadReasons
import tv.own.owntv.core.model.DownloadStatus
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.features.epg.guideDayLabel
import tv.own.owntv.features.epg.localMidnight
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.format.vodRuntime
import java.io.File
import java.text.NumberFormat
import kotlin.math.ceil
import tv.own.owntv.ui.shared.format.westernDigits

/** "Today 21:10", "Tomorrow 06:00", "Thu 2 Oct 20:15" — the guide's own day words. */
@Composable
internal fun recordingWhen(atMs: Long): String = guideDayLabel(localMidnight(atMs)) + " " + rememberSystemTimeFormatter()(atMs)

/** 3.1 GB from a gigabyte up, 840.2 MB below it. */
@Composable
internal fun fileSize(bytes: Long): String =
    if (bytes >= BYTES_PER_GB) stringResource(R.string.common_size_gb, gigabytes(bytes))
    else stringResource(R.string.common_size_mb, decimal(bytes / BYTES_PER_MB))

internal fun gigabytes(bytes: Long): String = decimal(bytes.coerceAtLeast(0) / BYTES_PER_GB.toDouble())

private const val BYTES_PER_GB = 1_073_741_824L
private const val BYTES_PER_MB = 1_048_576.0

private fun decimal(value: Double): String = NumberFormat.getNumberInstance().apply {
    minimumFractionDigits = 1
    maximumFractionDigits = 1
}.format(value).westernDigits()

/**
 * The volume's own name as Android words it, in the user's language — "USB drive", "Internal shared
 * storage", a stick's label. [root] is the download folder (a path or a document-tree URI); blank or null = the
 * app's own folder. Null when the system cannot say.
 */
internal fun volumeName(context: Context, root: String?): String? = runCatching {
    val sm = context.getSystemService(StorageManager::class.java)
    val volume = if (root != null && root.startsWith("content://")) {
        val id = Uri.decode(root.substringAfterLast('/')).substringBefore(':')
        sm.storageVolumes.firstOrNull { if (id == "primary") it.isPrimary else it.uuid.equals(id, ignoreCase = true) }
    } else {
        sm.getStorageVolume(File(root?.takeIf { it.isNotBlank() } ?: StorageAccess.defaultRoot(context).absolutePath))
    }
    volume?.getDescription(context)
}.getOrNull()

/** How much of a transfer has arrived, 0 to 1; null while its size is not known. */
internal fun downloadFraction(d: DownloadEntity, live: ActiveDownload?): Float? {
    val total = live?.totalBytes?.takeIf { it > 0 } ?: d.totalBytes
    return if (total > 0) ((live?.downloadedBytes ?: d.downloadedBytes).toFloat() / total).coerceIn(0f, 1f) else null
}

/**
 * Where an unfinished download stands, as facts: "64%", "12.4 MB/s", "3 min left"; that it is paused, waits
 * or failed, and why.
 */
@Composable
internal fun downloadProgressFacts(d: DownloadEntity, live: ActiveDownload?, queue: List<DownloadEntity>): List<String> {
    // Why it failed, waits or was paused: core's wording, the same on the phone.
    val reason = DownloadReasons.displayTextOf(d, LocalResources.current)
    return when (d.status) {
        DownloadStatus.COMPLETED -> emptyList()
        DownloadStatus.FAILED -> listOfNotNull(stringResource(R.string.content_downloads_failed_group), reason)
        DownloadStatus.QUEUED -> listOf(
            reason
                ?: DownloadQueue.startsAfter(queue, d.id)?.let { stringResource(R.string.content_downloads_starts_after, it.title) }
                ?: stringResource(R.string.content_downloads_queued),
        )
        DownloadStatus.RUNNING, DownloadStatus.PAUSED -> buildList<String> {
            val fraction = downloadFraction(d, live)
            if (d.status == DownloadStatus.PAUSED) add(reason ?: stringResource(R.string.content_downloads_paused))
            add(fraction?.let { stringResource(R.string.content_progress_percent, (it * 100).toInt()) } ?: fileSize(live?.downloadedBytes ?: d.downloadedBytes))
            live?.bytesPerSecond?.takeIf { it > 0 }?.let { add(stringResource(R.string.content_downloads_speed, decimal(it / BYTES_PER_MB))) }
            live?.secondsLeft?.let { add(stringResource(R.string.home_time_left, vodRuntime(maxOf(60, (ceil(it / 60.0) * 60).toInt())))) }
        }.map { it.westernDigits() }
    }
}
