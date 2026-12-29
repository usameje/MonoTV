package tv.own.owntv.features.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.files.FilePlacePicker
import tv.own.owntv.core.files.LocalFile
import tv.own.owntv.core.files.LocalFileKind
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.files.FilePlacesPanel
import tv.own.owntv.features.shell.ShellContentState
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.components.mono.ErrorState
import tv.own.owntv.ui.components.mono.LocalMonoHint
import tv.own.owntv.ui.components.mono.MonoHintBar
import tv.own.owntv.ui.components.mono.MonoHintState
import tv.own.owntv.ui.components.mono.hintBarPlace
import tv.own.owntv.ui.components.mono.rememberHintRoom
import tv.own.owntv.ui.components.mono.towardsStart
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val PLACES_WIDTH = 252.dp

/** Files: the places beside the menu, the open folder beside them. OK plays on or opens, Back goes up a folder. */
@Composable
internal fun LibraryFilesPage(state: ShellContentState, host: LibraryPageHost, settings: SettingsRepository = koinInject()) {
    val picker = koinInject<FilePlacePicker>()
    val browser = rememberFilesBrowser(settings)
    val progress = rememberFileProgress(settings)
    val files = rememberFilePlayer(state)
    val allow = rememberStorageAccessRequest(browser::refresh)
    val awayInPlayer = rememberExternalPlayerReturn(state)
    var held by remember { mutableStateOf<LocalFile?>(null) }
    val sorting = fileSortTool(browser.sort, settings)
    val pill = remember { FocusRequester() }
    val up = upFrom(sorting, pill, host)
    val hints = remember { MonoHintState() }
    // Focus comes in on the open place, next to the menu; the files only take it back after the player.
    val inFolder = LibraryPageHost(host.restoreKey, host.onRestored, setEntry = {}, host.onUp, host.onMenu)
    DisposableEffect(host.setEntry) {
        host.setEntry { runCatching { browser.chosenPlace.requestFocus() }.getOrDefault(false) }
        onDispose { host.setEntry(null) }
    }
    val added by settings.activeFilePlaces.collectAsStateWithLifecycle(null)
    var inside by remember { mutableStateOf(false) }
    BackHandler(enabled = inside && browser.canGoUp) { browser.goUp() }
    FilePlacesPanel(picker)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val layout = rememberLibraryLayout(maxHeight, tool = true)
        CompositionLocalProvider(LocalMonoHint provides hints) {
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(start = layout.start, end = MonoThemeTokens.spacing.tvSafeHorizontal)
                    .padding(top = layout.contentTop.dp, bottom = rememberHintRoom())
                    .onFocusChanged { inside = it.hasFocus },
                horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xl),
            ) {
                PlaceList(
                    browser.places, browser.at?.place, browser.chosenPlace,
                    onOpen = { browser.open(OpenFolder(it.key)) },
                    // With folders there already, the panel starts with them: that is where one is removed.
                    onAdd = { if (added?.places.isNullOrEmpty()) picker.add() else picker.open() },
                    onUp = up,
                    modifier = Modifier.width(PLACES_WIDTH).fillMaxHeight(),
                )
                val covers by settings.onlineCovers.collectAsStateWithLifecycle(false)
                val pictures = rememberFilePictures(browser.shown, covers)
                FolderPane(
                    browser, inFolder, up, allow,
                    back = towardsStart(),
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) { file, folder, focus ->
                    val left = progress.of(file)
                    FileRow(
                        file, pictures, left,
                        onClick = { if (file.kind == LocalFileKind.FOLDER) browser.openChild(file) else files.play(folder, file, left?.positionMs ?: 0L, progress.profile) },
                        onHold = { if (file.kind != LocalFileKind.FOLDER) held = file },
                        modifier = focus,
                    )
                }
            }
        }
        if (sorting != null) LibraryToolRow(sorting, pill, layout, onDown = { runCatching { browser.chosenPlace.requestFocus() } }, onUp = host.onUp)
        MonoHintBar(hints.hint.takeUnless { held != null || sorting?.busy == true }, Modifier.align(Alignment.BottomEnd).hintBarPlace())
    }
    val folder = browser.shown ?: return
    val file = held ?: return
    FileOptions(
        folder, file, progress, files, settings,
        onExternal = { state.libraryKey = file.name; awayInPlayer() }, onGone = browser::refresh, onDismiss = { held = null },
    )
}

/** The folder that is open, a [row] for each of its files, under the way to it. */
@Composable
internal fun FolderPane(
    browser: FilesBrowser,
    host: LibraryPageHost,
    onUp: () -> Unit,
    onAllow: () -> Unit,
    back: FocusDirection,
    modifier: Modifier,
    row: @Composable (LocalFile, LoadedFolder, Modifier) -> Unit,
) {
    val shown = browser.shown
    LaunchedEffect(shown, browser.fresh, browser.arriving) { browser.arrive() }
    Column(modifier) {
        FocusParkSpot(browser.park)
        MonoText(
            shown?.path.orEmpty().joinToString(if (back == FocusDirection.Left) "  ›  " else "  ‹  "),
            Modifier.padding(start = MonoThemeTokens.spacing.sm, bottom = MonoThemeTokens.spacing.sm),
            style = MonoThemeTokens.typography.meta,
            color = MonoThemeTokens.colors.onSurfaceMuted,
            maxLines = 1,
            overflow = TextOverflow.StartEllipsis,
        )
        Box(Modifier.weight(1f)) {
            key(browser.list) {
                LibraryList(
                    groups = remember(shown) { listOf(LibraryRow("files", "", shown?.files.orEmpty())).filter { it.items.isNotEmpty() } },
                    keyOf = LocalFile::name,
                    host = host,
                    enterEmpty = browser::enterEmpty,
                    modifier = Modifier.fillMaxSize(),
                    exits = setOf(back),
                    onUp = onUp,
                    state = browser.list,
                ) { file, focus -> if (shown != null) row(file, shown, focus) }
            }
            if (shown != null && shown.files.isEmpty()) FolderMessage(shown, browser, onAllow, Modifier.align(Alignment.Center))
        }
    }
}

@Composable
private fun FolderMessage(shown: LoadedFolder, browser: FilesBrowser, onAllow: () -> Unit, modifier: Modifier) {
    if (shown.locked) {
        EmptyState(
            stringResource(R.string.library_files_hidden), stringResource(R.string.library_files_hidden_help), modifier, OwnTVIcon.LOCK,
            stringResource(R.string.library_files_allow), onAllow,
            Modifier.focusRequester(browser.retryButton).onFocusChanged { browser.asking = it.isFocused },
            messageLines = 3,
        )
    } else if (shown.listing == null) {
        ErrorState(
            stringResource(R.string.files_folder_unavailable), shown.path.last(), modifier,
            stringResource(R.string.common_retry), browser::retry, Modifier.focusRequester(browser.retryButton),
        )
    } else {
        EmptyState(shown.path.last(), stringResource(R.string.files_empty), modifier, OwnTVIcon.FOLDER, messageLines = 2)
    }
}
