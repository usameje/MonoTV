package tv.own.owntv.features.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.DownloadEntity
import tv.own.owntv.core.download.isServerDownload
import tv.own.owntv.core.model.DownloadStatus
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.features.downloads.DownloadDetails
import tv.own.owntv.features.downloads.DownloadsViewModel
import tv.own.owntv.features.downloads.downloadFraction
import tv.own.owntv.features.downloads.downloadProgressFacts
import tv.own.owntv.features.downloads.fileSize
import tv.own.owntv.features.shell.ShellContentState
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.MonoConfirmDialog
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.MonoOptionsPanel
import tv.own.owntv.ui.components.mono.PanelAction
import tv.own.owntv.ui.components.mono.PanelPages
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.components.mono.WatchedProgress
import tv.own.owntv.ui.components.mono.keyHint
import tv.own.owntv.ui.format.vodRuntime
import tv.own.owntv.ui.shared.format.westernDigits

/** A download and what is known about its title. */
internal data class DownloadCard(
    val download: DownloadEntity,
    val info: DownloadDetails?,
    /** Its file (finished or partial) is no longer on the drive. */
    val gone: Boolean,
) {
    val key get() = "download:${download.id}"
    val title get() = info?.title ?: download.title
    val onServer get() = isServerDownload(download.filePath)
    private val finished get() = download.status == DownloadStatus.COMPLETED

    /** Finished and here: a server copy plays from Files. */
    val playable get() = finished && !gone && !onServer
}

/** What is still on its way in queue order, the running one first, and what is finished. */
internal fun downloadRows(downloads: List<DownloadEntity>): Pair<List<DownloadEntity>, List<DownloadEntity>> {
    val (ready, waiting) = downloads.partition { it.status == DownloadStatus.COMPLETED }
    return waiting.sortedWith(compareBy<DownloadEntity> { it.status != DownloadStatus.RUNNING }.thenBy { it.createdAt }) to ready
}

@Composable
internal fun LibraryDownloadsPage(state: ShellContentState, host: LibraryPageHost, vm: DownloadsViewModel = koinViewModel()) {
    val external by vm.externalPlayerOn.collectAsStateWithLifecycle()
    val queue by vm.downloads.collectAsStateWithLifecycle()
    var held by remember { mutableStateOf<DownloadCard?>(null) }
    var deleting by remember { mutableStateOf<DownloadCard?>(null) }
    val awayInPlayer = rememberExternalPlayerReturn(state)
    val options = downloadOptions(vm)
    val play: (DownloadCard) -> Unit = { card ->
        state.libraryKey = card.key
        // Never mount the in-app player when playback is handed to another app.
        vm.play(card.download) { if (external) awayInPlayer() else state.host.playback.openFullscreen(MainSection.DOWNLOADS) }
    }
    LibraryRowsPage(
        rows = rememberDownloadRows(vm),
        keyOf = DownloadCard::key,
        host = host,
        content = { downloadContent(it, vm, queue.orEmpty()) },
        hintHidden = held != null || deleting != null || options.busy,
        empty = { modifier, button ->
            EmptyState(
                stringResource(R.string.library_downloads_empty_title), stringResource(R.string.library_downloads_empty_body), modifier,
                OwnTVIcon.DOWNLOADS, stringResource(R.string.library_browse_movies), { state.onSelectSection(MainSection.MOVIES) },
                Modifier.focusRequester(button), messageLines = 3,
            )
        },
        tool = options,
    ) { card -> DownloadPoster(card, vm, onClick = { if (card.playable) play(card) else if (!vm.step(card)) held = card }, onHold = { held = card }) }
    held?.let { card ->
        DownloadPanel(
            card, vm, onDismiss = { held = null }, onDelete = { deleting = card },
            onExternal = { state.libraryKey = card.key; awayInPlayer(); vm.playExternal(card.download) },
        )
    }
    deleting?.let { card -> DeleteDownloadDialog(card, onDelete = { vm.delete(card.download) }, onDismiss = { deleting = null }) }
}

/** Another app plays: call the result when it starts, and the page takes the focus back when the user returns. */
@Composable
internal fun rememberExternalPlayerReturn(state: ShellContentState): () -> Unit {
    var away by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (away) state.host.restoreFocus = true
        away = false
    }
    return remember { { away = true } }
}

@Composable
private fun rememberDownloadRows(vm: DownloadsViewModel): List<LibraryRow<DownloadCard>>? {
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val details by vm.details.collectAsStateWithLifecycle()
    val missing by vm.missingFiles.collectAsStateWithLifecycle()
    val waitingTitle = stringResource(R.string.content_downloads_group_downloading)
    val readyTitle = stringResource(R.string.content_downloads_ready)
    return remember(downloads, details, missing, waitingTitle, readyTitle) {
        val (waiting, ready) = downloadRows(downloads ?: return@remember null)
        val card = { d: DownloadEntity -> DownloadCard(d, details[d.id], d.filePath in missing) }
        listOf(LibraryRow("waiting", waitingTitle, waiting.map(card)), LibraryRow("ready", readyTitle, ready.map(card)))
            .filter { it.items.isNotEmpty() }
    }
}

/** Pause, go on or try again, whichever [card] can do; false when it can do none of them. */
private fun DownloadsViewModel.step(card: DownloadCard): Boolean {
    when (card.download.status) {
        DownloadStatus.RUNNING, DownloadStatus.QUEUED -> pause(card.download)
        DownloadStatus.PAUSED -> resume(card.download)
        DownloadStatus.FAILED -> retry(card.download)
        DownloadStatus.COMPLETED -> return false
    }
    return true
}

private val DownloadCard.hint: MonoHint
    get() = when (download.status) {
        DownloadStatus.RUNNING, DownloadStatus.QUEUED -> MonoHint(R.string.content_downloads_pause, R.string.content_key_options)
        DownloadStatus.PAUSED -> MonoHint(R.string.common_resume, R.string.content_key_options)
        DownloadStatus.FAILED -> MonoHint(R.string.common_retry, R.string.content_key_options)
        DownloadStatus.COMPLETED -> if (playable) MonoHint.PLAY else MonoHint(R.string.content_key_options)
    }

@Composable
private fun DownloadPoster(card: DownloadCard, vm: DownloadsViewModel, onClick: () -> Unit, onHold: () -> Unit) {
    val active by vm.active.collectAsStateWithLifecycle()
    val waiting = card.download.status != DownloadStatus.COMPLETED
    PosterCard(
        title = card.title,
        image = card.info?.posterUrl ?: card.download.posterUrl,
        onClick = onClick,
        modifier = Modifier.keyHint(card.hint),
        showCaption = false,
        onLongClick = onHold,
        fallbackImage = card.info?.backdropUrl,
        mark = if (waiting) ({ WatchedProgress(false, downloadFraction(card.download, active?.takeIf { it.id == card.download.id })) }) else null,
    )
}

/** Where it stands first, then the title's own facts. */
@Composable
private fun downloadContent(card: DownloadCard, vm: DownloadsViewModel, queue: List<DownloadEntity>): HeroContent {
    val active by vm.active.collectAsStateWithLifecycle()
    val d = card.download
    val info = card.info
    val facts = buildList {
        if (card.gone) add(stringResource(R.string.content_downloads_file_missing))
        else addAll(downloadProgressFacts(d, active?.takeIf { it.id == d.id }, queue))
        if (d.status == DownloadStatus.COMPLETED && card.onServer) add(stringResource(R.string.settings_metadata_server_label))
        info?.season?.let { add(stringResource(R.string.content_season, it)) }
        info?.episode?.let { add(stringResource(R.string.player_episode_number, it)) }
        info?.year?.let { add(it.toString()) }
        info?.runtimeSecs?.takeIf { it >= 60 }?.let { add(vodRuntime(it)) }
        info?.quality?.let { add(it) }
        if (d.totalBytes > 0) add(fileSize(d.totalBytes))
    }
    return HeroContent(title = card.title, backdrop = info?.backdropUrl, description = info?.overview, details = facts.map { it.westernDigits() }, id = card.key)
}

@Composable
private fun DownloadPanel(card: DownloadCard, vm: DownloadsViewModel, onDismiss: () -> Unit, onDelete: () -> Unit, onExternal: () -> Unit) {
    val step = when (card.download.status) {
        DownloadStatus.RUNNING, DownloadStatus.QUEUED -> R.string.content_downloads_pause to OwnTVIcon.PAUSE
        DownloadStatus.PAUSED -> R.string.common_resume to OwnTVIcon.PLAY
        DownloadStatus.FAILED -> R.string.common_retry to OwnTVIcon.REFRESH
        DownloadStatus.COMPLETED -> null
    }
    val rows = listOfNotNull(
        step?.let { (label, icon) -> PanelAction("step", stringResource(label), icon) { onDismiss(); vm.step(card) } },
        PanelAction("external", stringResource(R.string.content_play_external_short), OwnTVIcon.EXTERNAL) { onDismiss(); onExternal() }
            .takeIf { card.playable },
        PanelAction("delete", stringResource(R.string.common_delete), OwnTVIcon.TRASH) { onDismiss(); onDelete() },
    )
    // A server download's stored path is a sealed reference, not a place anyone can read.
    MonoOptionsPanel(card.title, PanelPages(rows), onDismiss, subtitle = card.download.filePath?.takeUnless { card.onServer }?.let(StorageAccess::folderLabel))
}

/** Delete takes the file off the drive for good, so it asks first. */
@Composable
private fun DeleteDownloadDialog(card: DownloadCard, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val body = when {
        // An unfinished server file is removed from the server, a finished one is kept.
        card.onServer && card.download.status != DownloadStatus.COMPLETED -> R.string.files_delete_message
        card.onServer -> R.string.content_downloads_delete_message_server
        else -> R.string.content_downloads_delete_message
    }
    DeleteDialog(card.title, stringResource(body), onDelete, onDismiss)
}

@Composable
internal fun DeleteDialog(title: String, body: String, onDelete: () -> Unit, onDismiss: () -> Unit) {
    MonoConfirmDialog(
        icon = OwnTVIcon.TRASH,
        title = stringResource(R.string.content_downloads_delete_title, title),
        body = body,
        confirmLabel = stringResource(R.string.common_delete),
        onConfirm = { onDismiss(); onDelete() },
        onCancel = onDismiss,
        focusCancel = true,
    )
}
