package tv.own.owntv.features.update

import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.update.UpdateManager
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoPanelNote
import tv.own.owntv.ui.components.mono.MonoWindow
import tv.own.owntv.ui.components.mono.MonoWindowButton
import tv.own.owntv.ui.shared.components.MonoProgressBar
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** How many update windows are on screen: while one is, the shell leaves the news to it. */
internal var openUpdateWindows by mutableIntStateOf(0)
    private set

/** Tall enough for a handful of notes; longer ones scroll. */
private val NotesMaxHeight = 200.dp
private const val NOTES_STEP = 120f

/**
 * Everything the app says about its own update, one window that follows [UpdateManager]: checking, up to date,
 * downloading, ready, what happens next, failed. [checkOnOpen] asks for a fresh check (Settings and About);
 * what it finds is downloaded at once, and the window can be closed meanwhile.
 */
@Composable
fun UpdateDialog(onDismiss: () -> Unit, checkOnOpen: Boolean = false) {
    val manager: UpdateManager = koinInject()
    val state by manager.state.collectAsStateWithLifecycle()
    DisposableEffect(Unit) { openUpdateWindows++; onDispose { openUpdateWindows-- } }
    LaunchedEffect(Unit) { if (checkOnOpen) manager.check() }
    LaunchedEffect(state is UpdateManager.State.Available) { manager.downloadInBackground() }
    UpdateWindow(
        state = state,
        currentVersion = manager.currentVersion,
        recording = isRecordingNow(),
        mayInstall = manager.mayInstall,
        onRetry = { manager.retry(manager::downloadInBackground) },
        // The window stays when the installer does not open, and says so.
        onInstall = { manager.openInstaller(); if (manager.state.value is UpdateManager.State.Ready) onDismiss() },
        onDismiss = onDismiss,
    )
}

@Composable
internal fun UpdateWindow(
    state: UpdateManager.State,
    currentVersion: String,
    recording: Boolean,
    mayInstall: Boolean,
    onRetry: () -> Unit,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    val close = MonoWindowButton(stringResource(R.string.settings_close), onDismiss, focused = state !is UpdateManager.State.Failed)
    when (state) {
        UpdateManager.State.Idle, UpdateManager.State.Checking -> MonoWindow(
            icon = OwnTVIcon.REFRESH,
            title = stringResource(R.string.update_checking),
            line = null,
            onDismiss = onDismiss,
            buttons = listOf(close),
        )
        UpdateManager.State.UpToDate -> MonoWindow(
            icon = OwnTVIcon.CHECK_CIRCLE,
            title = stringResource(R.string.window_update_latest),
            line = stringResource(R.string.settings_about_version, currentVersion).westernDigits(),
            onDismiss = onDismiss,
            buttons = listOf(close),
        )
        is UpdateManager.State.Available -> DownloadingWindow(0, onDismiss)
        is UpdateManager.State.Downloading -> DownloadingWindow(state.percent, onDismiss)
        is UpdateManager.State.Ready -> ReadyWindow(state.info, currentVersion, recording, mayInstall, onInstall, onDismiss)
        is UpdateManager.State.Failed -> MonoWindow(
            icon = OwnTVIcon.WARNING,
            title = stringResource(R.string.window_update_failed),
            line = updateFailureText(state.failure).westernDigits(),
            onDismiss = onDismiss,
            buttons = listOf(close, MonoWindowButton(stringResource(R.string.update_try_again), onRetry, focused = true)),
        )
    }
}

@Composable
private fun DownloadingWindow(percent: Int, onDismiss: () -> Unit) {
    MonoWindow(
        icon = OwnTVIcon.DOWNLOADS,
        title = stringResource(R.string.window_update_downloading),
        line = stringResource(R.string.window_update_downloading_line),
        onDismiss = onDismiss,
        buttons = listOf(MonoWindowButton(stringResource(R.string.window_continue_background), onDismiss, focused = true)),
    ) {
        MonoProgressBar(
            progress = percent / 100f,
            modifier = Modifier.fillMaxWidth().padding(horizontal = MonoSidePanelDefaults.TextInset, vertical = MonoThemeTokens.spacing.sm),
        )
    }
}

/** The update is on the device: first what is new, then what will happen, then Android's own installer. */
@Composable
private fun ReadyWindow(
    info: UpdateManager.UpdateInfo,
    currentVersion: String,
    recording: Boolean,
    mayInstall: Boolean,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    var explaining by remember { mutableStateOf(false) }
    if (explaining) {
        ClosingWindow(recording, mayInstall, onInstall, onDismiss)
        return
    }
    val notes = rememberScrollState()
    val scope = rememberCoroutineScope()
    MonoWindow(
        icon = OwnTVIcon.DOWNLOADS,
        title = stringResource(R.string.window_update_ready),
        line = stringResource(R.string.window_update_versions, info.version, currentVersion).westernDigits(),
        onDismiss = onDismiss,
        buttons = listOf(
            MonoWindowButton(stringResource(R.string.update_later), onDismiss),
            MonoWindowButton(stringResource(R.string.update_now), { explaining = true }, focused = true),
        ),
        // The focus stays on the buttons, so Up and Down scroll the notes.
        modifier = Modifier.onPreviewKeyEvent { e ->
            val step = when (e.key) {
                Key.DirectionDown -> NOTES_STEP
                Key.DirectionUp -> -NOTES_STEP
                else -> return@onPreviewKeyEvent false
            }
            val room = if (step > 0) notes.canScrollForward else notes.canScrollBackward
            if (e.type == KeyEventType.KeyDown && room) scope.launch { notes.animateScrollBy(step) }
            room
        },
    ) {
        if (info.notes.isNotBlank()) {
            ReleaseNotes(
                info.notes,
                Modifier.fillMaxWidth().padding(horizontal = MonoSidePanelDefaults.TextInset).heightIn(max = NotesMaxHeight).verticalScroll(notes),
            )
        }
    }
}

/** What happens next. While something records it says that this ends it, and the focus is on "Later". */
@Composable
private fun ClosingWindow(recording: Boolean, mayInstall: Boolean, onInstall: () -> Unit, onDismiss: () -> Unit) {
    MonoWindow(
        icon = OwnTVIcon.INSTALL,
        title = stringResource(R.string.window_update_closing),
        line = stringResource(R.string.window_update_takes),
        onDismiss = onDismiss,
        buttons = listOf(
            MonoWindowButton(stringResource(R.string.update_later), onDismiss, focused = recording),
            MonoWindowButton(stringResource(R.string.setup_continue), onInstall, focused = !recording),
        ),
        focusKey = recording,
    ) {
        installSteps(mayInstall).forEachIndexed { index, step -> StepLine(index + 1, stringResource(step)) }
        if (recording) MonoPanelNote(stringResource(R.string.window_update_recording), error = true)
    }
}

/** What the user does in Android's own screens, which first ask for a permission until it was given once. */
internal fun installSteps(mayInstall: Boolean): List<Int> = listOfNotNull(
    R.string.window_update_step_allow.takeUnless { mayInstall },
    R.string.window_update_step_install,
    R.string.window_update_step_wait,
    R.string.window_update_step_open,
)

@Composable
private fun StepLine(number: Int, text: String) {
    val colors = MonoThemeTokens.colors
    val type = MonoThemeTokens.typography
    Row(
        Modifier.fillMaxWidth().padding(horizontal = MonoSidePanelDefaults.TextInset, vertical = MonoThemeTokens.spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp).border(1.5.dp, colors.onSurfaceMuted, CircleShape), contentAlignment = Alignment.Center) {
            MonoText(number.toString(), style = type.meta.control(), color = colors.onBackground, maxLines = 1)
        }
        MonoText(text, style = type.body, color = colors.onBackground, modifier = Modifier.weight(1f))
    }
}
