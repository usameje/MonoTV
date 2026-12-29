package tv.own.owntv.features.settings

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.network.ProxyConfig
import tv.own.owntv.ui.components.OwnTVIcon

/** This screen's rows as Settings search finds them (the host/port fields are found by the proxy keywords). */
internal val PROXY_SEARCH_ROWS: List<Int> = listOf(R.string.settings_use_proxy, R.string.settings_test_proxy)

/**
 * Network → Proxy: one app-wide HTTP proxy. Enabling it routes all app traffic (playlist,
 * Xtream API, EPG, images, downloads, updates, ExoPlayer) and mpv playback through the proxy.
 */
@Composable
fun NetworkSettingsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: SettingsViewModel = koinViewModel()
    val config by vm.proxyConfig.collectAsStateWithLifecycle()
    val testState by vm.proxyTest.collectAsStateWithLifecycle()
    NetworkSettingsContent(
        config = config,
        testState = testState,
        onSave = { on, host, port, user, pass ->
            vm.saveProxy(on, host, port, user, pass)
            vm.resetProxyTest()
        },
        onTest = { host, port, user, pass -> vm.testProxy(host, port, user, pass) },
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
internal fun NetworkSettingsContent(
    config: ProxyConfig,
    testState: SettingsViewModel.ProxyTestState,
    onSave: (Boolean, String, Int, String, String) -> Unit,
    onTest: (String, Int, String, String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var seeded by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(false) }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    LaunchedEffect(config) {
        if (!seeded) {
            enabled = config.enabled
            host = config.host
            port = if (config.port > 0) config.port.toString() else ""
            user = config.username
            pass = config.password
            seeded = true
        }
    }

    val rowsFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { rowsFocus.requestFocus() } }
    val save = { onSave(enabled, host, port.trim().toIntOrNull() ?: 0, user, pass) }

    // Use proxy, the four fields as rows and Test proxy; the privacy notes in the panel.
    val privacy = stringResource(R.string.settings_proxy_privacy)
    val limits = stringResource(R.string.settings_proxy_limitations)
    val about = stringResource(R.string.settings_proxy_description)
    val text = listOf(about, privacy, limits).joinToString("\n\n")
    StageFullPage(
        parents = listOf(stringResource(R.string.settings_group_app)),
        title = stringResource(R.string.common_proxy),
        count = "",
        onBack = onBack,
        modifier = modifier,
        rowsFocus = rowsFocus,
    ) {
        ProxySettingRows(
            enabled, host, port, user, pass, testState, about, text,
            onToggle = { enabled = !enabled; save() },
            onHostChange = { host = it },
            onPortChange = { port = it.filter { c -> c.isDigit() }.take(5) },
            onUserChange = { user = it },
            onPassChange = { pass = it },
            onSave = save,
            onTest = { onTest(host, port.trim().toIntOrNull() ?: 0, user, pass) },
        )
    }
}

@Composable
private fun ColumnScope.ProxySettingRows(
    enabled: Boolean, host: String, port: String, user: String, pass: String,
    testState: SettingsViewModel.ProxyTestState, about: String, helpText: String,
    onToggle: () -> Unit, onHostChange: (String) -> Unit, onPortChange: (String) -> Unit,
    onUserChange: (String) -> Unit, onPassChange: (String) -> Unit, onSave: () -> Unit,
    onTest: () -> Unit,
) {
    val fieldHelp: (String) -> SettingHelp = { label -> SettingHelp(label, helpText) }
    val useTitle = stringResource(R.string.settings_use_proxy)
    StageSettingRow(
        OwnTVIcon.NETWORK, useTitle, about, SettingValue.Switch(enabled), onToggle,
        help = fieldHelp(useTitle),
    )
    val hostLabel = stringResource(R.string.settings_host)
    StageFieldRow(
        OwnTVIcon.PENCIL, hostLabel, host, onHostChange,
        help = fieldHelp(hostLabel), placeholder = stringResource(R.string.settings_proxy_host_hint),
        onDone = onSave, enabled = enabled,
    )
    val portLabel = stringResource(R.string.settings_port)
    StageFieldRow(
        OwnTVIcon.PENCIL, portLabel, port, onPortChange,
        help = fieldHelp(portLabel), placeholder = stringResource(R.string.settings_proxy_port_hint),
        keyboardType = KeyboardType.Number, onDone = onSave, enabled = enabled,
    )
    val userLabel = stringResource(R.string.settings_username_optional)
    StageFieldRow(
        OwnTVIcon.PENCIL, userLabel, user, onUserChange,
        help = fieldHelp(userLabel), onDone = onSave, enabled = enabled,
    )
    val passLabel = stringResource(R.string.settings_password_optional)
    StageFieldRow(
        OwnTVIcon.PENCIL, passLabel, pass, onPassChange,
        help = fieldHelp(passLabel), password = true, onDone = onSave, enabled = enabled,
    )
    val testTitle = stringResource(if (testState is SettingsViewModel.ProxyTestState.Testing) R.string.settings_testing else R.string.settings_test_proxy)
    StageSettingRow(
        OwnTVIcon.REFRESH, testTitle, proxyTestText(testState), null, onTest,
        help = SettingHelp(testTitle, stringResource(R.string.settings_proxy_test_help), okHint = R.string.settings_key_test),
        enabled = enabled,
    )
}

@Composable
private fun proxyTestText(state: SettingsViewModel.ProxyTestState): String? = when (state) {
    is SettingsViewModel.ProxyTestState.Ok -> stringResource(R.string.settings_proxy_connected, state.millis)
    is SettingsViewModel.ProxyTestState.Fail -> when (val failure = state.failure) {
        SettingsViewModel.ProxyFailure.InvalidAddress -> stringResource(R.string.settings_proxy_invalid_address)
        SettingsViewModel.ProxyFailure.HostUnreachable -> stringResource(R.string.settings_proxy_host_unreachable)
        SettingsViewModel.ProxyFailure.TimedOut -> stringResource(R.string.settings_proxy_timed_out)
        SettingsViewModel.ProxyFailure.ConnectionFailed -> stringResource(R.string.settings_proxy_connection_failed)
        is SettingsViewModel.ProxyFailure.Http -> stringResource(R.string.settings_proxy_http, failure.code)
        is SettingsViewModel.ProxyFailure.Unknown -> failure.rawMessage ?: stringResource(R.string.settings_proxy_failed)
    }
    else -> null
}
