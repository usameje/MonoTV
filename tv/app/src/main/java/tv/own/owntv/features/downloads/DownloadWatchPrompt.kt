package tv.own.owntv.features.downloads

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.download.DownloadWatchGuard
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoSwitchRow
import tv.own.owntv.ui.components.mono.MonoWindow
import tv.own.owntv.ui.components.mono.MonoWindowButton

/**
 * Core's question when playback opens on a one-stream playlist that a download was using — the
 * download is already paused by then. "Keep downloading" closes the player through [onClosePlayer].
 * Back is the same as watching: the picture is already on, and the download stays paused.
 */
@Composable
fun DownloadWatchPrompt(onClosePlayer: () -> Unit, guard: DownloadWatchGuard = koinInject()) {
    val prompt by guard.prompt.collectAsStateWithLifecycle()
    val p = prompt ?: return
    key(p) {
        var remember by remember { mutableStateOf(false) }
        val watch = { guard.answer(watch = true, remember = remember) }
        MonoWindow(
            icon = OwnTVIcon.DOWNLOADS,
            title = stringResource(R.string.content_download_watch_title),
            line = stringResource(R.string.content_download_watch_body, p.playlistName),
            onDismiss = watch,
            buttons = listOf(
                MonoWindowButton(
                    stringResource(R.string.content_download_watch_keep),
                    onClick = { guard.answer(watch = false, remember = remember); onClosePlayer() },
                ),
                MonoWindowButton(stringResource(R.string.content_download_watch_watch), watch, focused = true),
            ),
        ) {
            MonoSwitchRow(stringResource(R.string.content_download_watch_remember), on = remember, onToggle = { remember = !remember })
        }
    }
}
