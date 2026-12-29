package tv.own.owntv.features.settings.page

import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.health.ServiceFix
import tv.own.owntv.core.health.ServiceReport
import tv.own.owntv.core.health.ServiceState
import tv.own.owntv.features.settings.SettingHelp
import tv.own.owntv.features.settings.SettingValue
import tv.own.owntv.features.settings.StageFullPage
import tv.own.owntv.ui.components.OwnTVIcon

private const val CHECK_KEY = "service_check"
private const val FOCUS_FRAMES = 20

/** Every line of the service check: what each service said, why, and what OK does about it. */
@Composable
internal fun ServiceResultsPage(env: SettingsEnv, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val ui by env.services.ui.collectAsStateWithLifecycle()
    ServiceResults(ui, env.state, serviceActions(env.state, env.services, env.openDownloads), onBack, modifier)
}

@Composable
internal fun ServiceResults(
    ui: ServicesUi,
    state: SettingsPageState,
    actions: ServiceActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    val start = remember { state.row?.takeIf { key -> ui.reports.any { it.key == key } } ?: CHECK_KEY }
    LaunchedEffect(Unit) {
        for (i in 0 until FOCUS_FRAMES) {
            withFrameNanos { }
            if (state.focus(start)) {
                state.row = start
                break
            }
        }
        state.wantsRows = false
    }
    val runTitle = stringResource(R.string.settings_service_run)
    val runHelp = stringResource(R.string.settings_service_help)
    StageFullPage(
        parents = emptyList(),
        title = stringResource(R.string.settings_service_title),
        count = "",
        onBack = onBack,
        modifier = modifier,
        scroll = scroll,
    ) {
        SettingsInnerRow(
            icon = OwnTVIcon.REFRESH,
            title = runTitle,
            line = null,
            value = if (ui.running) SettingValue.Action(stringResource(R.string.settings_service_checking)) else null,
            onClick = { if (!ui.running) actions.run() },
            modifier = Modifier
                .focusRequester(state.requester(CHECK_KEY))
                .onFocusChanged { if (it.isFocused) state.row = CHECK_KEY },
            help = SettingHelp(runTitle, runHelp, okHint = R.string.settings_service_run),
        )
        ui.reports.forEach { report ->
            // A repaired service moves down the list; the focus and OK stay with the service.
            key(report.key) { ServiceResultRow(report, ui.updatingGuide, actions, state) }
        }
    }
}

@Composable
private fun ServiceResultRow(
    report: ServiceReport,
    updatingGuide: Boolean,
    actions: ServiceActions,
    state: SettingsPageState,
) {
    val title = report.title()
    val works = report.state == ServiceState.WORKS
    val updating = updatingGuide && report.finding.fix == ServiceFix.REFRESH_GUIDE
    val helpText = if (works) {
        stringResource(R.string.settings_service_works_help)
    } else {
        stringResource(report.finding.help(report.kind))
    }
    val line = if (report.state == ServiceState.PROBLEM) report.reason() else null
    val value = if (updating) SettingValue.Action(stringResource(R.string.settings_service_updating)) else null
    SettingsInnerRow(
        icon = report.kind.icon,
        title = title,
        line = line,
        value = value,
        onClick = if (works) ({}) else report.fixAction(updatingGuide, actions),
        modifier = Modifier
            .focusRequester(state.requester(report.key))
            .onFocusChanged { if (it.isFocused) state.row = report.key },
        help = SettingHelp(title, helpText, okHint = if (works) null else report.fixHint()),
        fact = works,
        badge = serviceBadge(report.state),
    )
}

@Composable
private fun serviceBadge(state: ServiceState): SettingsBadge = when (state) {
    ServiceState.WORKS -> SettingsBadge(stringResource(R.string.settings_service_state_works), BadgeTone.GOOD, check = true)
    ServiceState.PROBLEM -> SettingsBadge(stringResource(R.string.settings_service_state_problem), BadgeTone.BAD)
    ServiceState.NOT_SET_UP -> SettingsBadge(stringResource(R.string.settings_service_not_set_up), BadgeTone.NEUTRAL)
}
