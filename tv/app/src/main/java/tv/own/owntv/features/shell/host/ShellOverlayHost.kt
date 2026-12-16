package tv.own.owntv.features.shell.host

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import tv.own.owntv.core.settings.RemoteShortcutBindings
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.weather.WeatherInfo
import tv.own.owntv.features.shell.LocalShowChannelNumbers
import tv.own.owntv.features.shell.ShellViewModel
import tv.own.owntv.features.shell.components.ExitDialog
import tv.own.owntv.features.shell.components.LocalClockWeather
import tv.own.owntv.ui.components.LocalRemoteShortcuts
import tv.own.owntv.ui.components.RemoteShortcutEnvironment

/**
 * Holds what sits over any shell, so a second shell can run under the same overlays. [content] is the
 * shell; it registers its [ShellNavigationHooks] on the [ShellHostScope] it is given.
 *
 * Everything passed in is owned by the caller; the host keeps no copy.
 * [onExitApp]: what confirming the exit dialog does.
 * [weatherInfo], [weatherFahrenheit]: the weather shown by the shell's clock cluster and by Settings.
 */
@Composable
internal fun ShellOverlayHost(
    weatherInfo: WeatherInfo?,
    weatherFahrenheit: Boolean,
    onExitApp: () -> Unit,
    content: @Composable ShellHostScope.() -> Unit,
) {
    val shellVm = koinViewModel<ShellViewModel>()
    val state = remember { ShellOverlayState(shellVm.playerMode) }
    // Registered before [content], so every handler the shell and its screens add wins over it.
    BackHandler(enabled = state.isHostOverlayActive) { state.showExit = false }
    val settingsRepo = koinInject<SettingsRepository>()
    val directTuneEnabled by settingsRepo.directTune.collectAsStateWithLifecycle(initialValue = true)
    val remoteShortcutsEnabled by settingsRepo.chNavEnabled.collectAsStateWithLifecycle(initialValue = true)
    val remoteShortcutBindings by settingsRepo.remoteShortcutBindings.collectAsStateWithLifecycle(
        initialValue = RemoteShortcutBindings.defaults,
    )
    val remoteShortcutEnvironment = remember(remoteShortcutsEnabled, remoteShortcutBindings) {
        RemoteShortcutEnvironment(
            enabled = remoteShortcutsEnabled,
            bindings = remoteShortcutBindings,
            dispatch = { action -> state.hooks?.onRemoteShortcut?.invoke(action) },
        )
    }

    CompositionLocalProvider(
        LocalRemoteShortcuts provides remoteShortcutEnvironment,
        LocalShowChannelNumbers provides directTuneEnabled,
        LocalClockWeather provides (weatherInfo to weatherFahrenheit),
    ) {
        Box(
            modifier = Modifier.fillMaxSize()
                .onPreviewKeyEvent { e -> state.hooks?.onPreviewKey?.invoke(e) ?: false }
                .onKeyEvent { e -> state.hooks?.onKey?.invoke(e) ?: false },
        ) {
            state.content()

            if (state.showExit) {
                ExitDialog(onConfirm = onExitApp, onDismiss = { state.showExit = false })
            }
        }
    }
}
