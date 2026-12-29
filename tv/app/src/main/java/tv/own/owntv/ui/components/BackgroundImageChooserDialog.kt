package tv.own.owntv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.companion.CompanionServerState
import androidx.compose.ui.unit.em
import java.io.File
import tv.own.owntv.ui.components.mono.MonoActionPanel
import tv.own.owntv.ui.components.mono.MonoWindow
import tv.own.owntv.ui.components.mono.MonoWindowButton
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.shared.text.MonoText
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.dp

/**
 * Background image picker chooser — mirrors Backup's Local/Remote chooser UX:
 * - **From device**: opens the StorageBrowser to pick an image file, which is then copied into
 *   app-private storage (so a USB unplug / source-folder delete can't blank it).
 * - **Remote**: opens the LAN companion upload flow (PIN + QR, same as Remote backup restore)
 *   so another device on the same Wi-Fi — phone, tablet or PC — can send a photo to the TV.
 * - **Clear**: removes the current background (panels return to solid).
 *
 * @param onPickLocal invoked when the user taps "From device" (the host opens the StorageBrowser).
 * @param onPickRemote invoked when the user taps "Remote" (the host opens [RemoteBackgroundDialog]).
 * @param onClear invoked when the user taps "Clear".
 * @param onDismiss invoked on Cancel / Back / outside.
 */
@Composable
fun BackgroundImageChooserDialog(
    hasImage: Boolean,
    onPickLocal: () -> Unit,
    onPickRemote: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    // The sources as rows: from this TV, from a phone, or none.
    val first = remember { FocusRequester() }
    MonoActionPanel(
        icon = OwnTVIcon.IMAGE,
        title = stringResource(R.string.setup_background_image),
        line = stringResource(R.string.setup_background_image_description),
        onDismiss = onDismiss,
        first = first,
    ) {
        MonoSidePanelItem(stringResource(R.string.setup_from_device), onPickLocal, Modifier.focusRequester(first), icon = OwnTVIcon.FOLDER)
        MonoSidePanelItem(stringResource(R.string.setup_from_phone), onPickRemote, icon = OwnTVIcon.PHONE)
        if (hasImage) MonoSidePanelItem(stringResource(R.string.common_clear), onClear, icon = OwnTVIcon.TRASH, danger = true)
    }
}

/**
 * Remote background upload: opens the LAN companion server in image-upload mode and shows the PIN,
 * a QR of the URL, and the URL text — the same flow as Remote backup restore. When an image arrives,
 * [onImageReceived] hands the saved cache file to the host (which ingests it as the background and
 * closes this dialog). The server stops automatically when the dialog leaves composition.
 */
@Composable
fun RemoteBackgroundDialog(
    state: CompanionServerState,
    images: kotlinx.coroutines.flow.Flow<File>,
    onStart: (port: Int) -> Unit,
    onStop: () -> Unit,
    onImageReceived: (File) -> Unit,
    onDismiss: () -> Unit,
) {
    // Open a fresh image-upload session on entry; stop it when the dialog leaves.
    LaunchedEffect(Unit) { onStart(tv.own.owntv.core.companion.CompanionLink.DEFAULT_PORT) }
    LaunchedEffect(images) { images.collect(onImageReceived) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { onStop() } }
    val restart = { onStart(tv.own.owntv.core.companion.CompanionLink.DEFAULT_PORT) }
    MonoWindow(
        icon = OwnTVIcon.PHONE,
        title = stringResource(R.string.setup_send_from_phone),
        line = stringResource(R.string.setup_phone_background_description),
        onDismiss = onDismiss,
        buttons = listOfNotNull(
            when (state) {
                is CompanionServerState.Failed -> MonoWindowButton(stringResource(R.string.setup_try_again), restart)
                // Restarting mints a fresh PIN, so this is the recovery path — not a retry of a failure.
                CompanionServerState.Locked -> MonoWindowButton(stringResource(R.string.setup_start_again_new_pin), restart)
                else -> null
            },
            MonoWindowButton(stringResource(R.string.common_cancel), onDismiss, focused = true),
        ),
    ) { MonoCompanionStatus(state) }
}

/**
 * The companion server's state inside a window: opening…, then the QR (on white, so it scans) beside the PIN in
 * large digits and the address to open; or what went wrong. Shared by every "send it from another device" window.
 */
@Composable
internal fun MonoCompanionStatus(state: CompanionServerState) {
    val colors = MonoThemeTokens.colors
    val type = MonoThemeTokens.typography
    val spacing = MonoThemeTokens.spacing
    Box(Modifier.fillMaxWidth().padding(vertical = spacing.sm), contentAlignment = Alignment.Center) {
        when (state) {
            CompanionServerState.Idle, CompanionServerState.Starting ->
                MonoText(stringResource(R.string.setup_opening_server), style = type.body, color = colors.onSurfaceMuted)
            is CompanionServerState.Listening -> Row(horizontalArrangement = Arrangement.spacedBy(spacing.lg), verticalAlignment = Alignment.CenterVertically) {
                state.qr?.let { qr ->
                    androidx.compose.foundation.Image(
                        bitmap = qr.asImageBitmap(),
                        contentDescription = stringResource(R.string.common_qr_code_companion_url),
                        // White backing: a QR on a dark panel may not scan.
                        modifier = Modifier.size(120.dp).clip(MonoThemeTokens.shapes.medium).background(Color.White).padding(6.dp),
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    )
                }
                Column(Modifier.weight(1f, fill = false)) {
                    MonoText(stringResource(R.string.setup_enter_pin_browser), style = type.body, color = colors.onSurfaceMuted)
                    MonoText(state.pin, style = type.display.copy(letterSpacing = 0.18.em), color = colors.onBackground)
                    MonoText(stringResource(R.string.setup_open_url), style = type.body, color = colors.onSurfaceMuted, modifier = Modifier.padding(top = spacing.xs))
                    state.urls.forEach { url -> MonoText(url, style = type.label, color = colors.onBackground) }
                }
            }
            is CompanionServerState.Failed -> MonoText(state.failure.displayText(), style = type.body, color = colors.error)
            CompanionServerState.Locked -> MonoText(companionLockedText(), style = type.body, color = colors.error)
        }
    }
}

/**
 * Copy a user-picked image [source] File into app-private storage under
 * [dir]/`background_<timestamp>.<ext>`, returning the new absolute path. The copy is what gets
 * persisted — the original may live on a USB stick / removable folder that could vanish, so owning
 * our own copy guarantees the background survives.
 *
 * The timestamp makes every ingest a NEW path. A fixed `background.<ext>` name meant picking a
 * second image of the same type produced an identical path: the settings Flow deduplicates, so
 * nothing recomposed, and Coil keyed its cache on the path and served the old bitmap — the
 * background only changed after an app restart.
 */
fun ingestBackgroundImage(source: File, dir: File): String {
    if (!dir.exists()) dir.mkdirs()
    // Wipe any previous ingest so the folder never accumulates old backgrounds.
    dir.listFiles()?.forEach { runCatching { it.delete() } }
    val ext = source.extension.ifBlank { "png" }.lowercase()
    val dest = File(dir, "background_${System.currentTimeMillis()}.$ext")
    source.inputStream().use { input -> dest.outputStream().use { output -> input.copyTo(output) } }
    return dest.absolutePath
}
