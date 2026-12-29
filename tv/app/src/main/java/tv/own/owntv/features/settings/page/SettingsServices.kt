package tv.own.owntv.features.settings.page

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.health.ServiceFinding
import tv.own.owntv.core.health.ServiceFix
import tv.own.owntv.core.health.ServiceKind
import tv.own.owntv.core.health.ServiceReport
import tv.own.owntv.core.health.ServiceState
import tv.own.owntv.features.downloads.fileSize
import tv.own.owntv.ui.components.OwnTVIcon

// The service check at the top of "Fix problems": a line for each service with a problem or not set up, one for the rest.

/** What the rows of the check do. */
internal class ServiceActions(val run: () -> Unit, val fix: (ServiceFix, ServiceReport) -> Unit)

/** What the rows and the result page do on OK. */
internal fun serviceActions(state: SettingsPageState, services: ServiceCheckViewModel, openDownloads: () -> Unit): ServiceActions =
    ServiceActions(run = services::run) { fix, report ->
        services.onRepair()
        when (fix) {
            ServiceFix.PLAYLISTS -> state.open(SettingsSub.PLAYLISTS, report.key)
            ServiceFix.GUIDES -> state.open(SettingsSub.GUIDES, report.key)
            ServiceFix.REFRESH_GUIDE -> services.updateGuide(report.guides)
            ServiceFix.TMDB_KEY -> state.open(SettingsSub.TMDB, report.key)
            ServiceFix.SUBTITLE_ACCOUNT -> state.open(SettingsSub.OPEN_SUBTITLES, report.key)
            ServiceFix.DOWNLOADS -> openDownloads()
        }
    }

@Composable
internal fun serviceCard(env: SettingsEnv): SettingsCard {
    val ui by env.services.ui.collectAsStateWithLifecycle()
    val actions = serviceActions(env.state, env.services, env.openDownloads)
    return SettingsCard(stringResource(R.string.settings_service_title), serviceRows(ui, actions, env.opens(SettingsSub.SERVICES, "services")))
}

@Composable
internal fun serviceRows(ui: ServicesUi, actions: ServiceActions, open: () -> Unit = {}): List<SettingsRow> {
    val (working, others) = ui.reports.partition { it.state == ServiceState.WORKS }
    return others.map { serviceRow(it, ui.updatingGuide, actions) } + workingRow(working, others.isEmpty(), ui.running, open)
}

@Composable
private fun serviceRow(report: ServiceReport, updatingGuide: Boolean, actions: ServiceActions): SettingsRow {
    val fix = report.finding.fix
    val updating = updatingGuide && fix == ServiceFix.REFRESH_GUIDE
    return SettingsRow(
        key = report.key,
        icon = report.kind.icon,
        title = report.title(),
        help = stringResource(report.finding.help(report.kind)),
        value = when {
            updating -> stringResource(R.string.settings_service_updating)
            report.state == ServiceState.NOT_SET_UP -> stringResource(R.string.settings_service_not_set_up)
            else -> stringResource(R.string.settings_service_problem, report.reason())
        },
        status = report.state,
        okHint = report.fixHint(),
        onClick = report.fixAction(updatingGuide, actions),
    )
}

internal fun ServiceReport.fixAction(updatingGuide: Boolean, actions: ServiceActions): () -> Unit {
    val fix = finding.fix
    val updating = updatingGuide && fix == ServiceFix.REFRESH_GUIDE
    return { if (fix == null) actions.run() else if (!updating) actions.fix(fix, this) }
}

@StringRes
internal fun ServiceReport.fixHint(): Int = when (finding.fix) {
    // Nothing here repairs it, so OK only asks again.
    null -> R.string.settings_service_run
    ServiceFix.REFRESH_GUIDE -> R.string.settings_service_update
    else -> R.string.settings_key_open
}

/** The services that work, in one line; OK opens the full result page. */
@Composable
private fun workingRow(working: List<ServiceReport>, all: Boolean, running: Boolean, onOpen: () -> Unit): SettingsRow {
    val names = working.map { it.title() }.joinToString(stringResource(R.string.settings_customize_metadata_separator))
    val help = stringResource(R.string.settings_service_help)
    return SettingsRow(
        key = "services",
        icon = OwnTVIcon.CHECK_CIRCLE,
        title = stringResource(if (all) R.string.settings_service_all else R.string.settings_service_others),
        help = if (working.isEmpty() || running) help else stringResource(R.string.settings_service_working_help, names),
        value = stringResource(R.string.settings_service_checking).takeIf { running } ?: stringResource(R.string.settings_service_working, working.size),
        status = ServiceState.WORKS.takeIf { !running && working.isNotEmpty() },
        okHint = R.string.settings_key_open,
        onClick = onOpen,
    )
}

internal val ServiceKind.icon: OwnTVIcon
    get() = when (this) {
        ServiceKind.INTERNET -> OwnTVIcon.NETWORK
        ServiceKind.PLAYLIST -> OwnTVIcon.PLAYLIST
        ServiceKind.GUIDE -> OwnTVIcon.EPG
        ServiceKind.FILM_INFO -> OwnTVIcon.IMAGE
        ServiceKind.TRAILERS -> OwnTVIcon.PLAY_CIRCLE
        ServiceKind.SUBTITLES -> OwnTVIcon.SUBTITLE
        ServiceKind.SKIPS -> OwnTVIcon.CLOCK
        ServiceKind.STORAGE -> OwnTVIcon.DOWNLOADS
    }

@Composable
internal fun ServiceReport.title(): String = name?.takeIf { it.isNotBlank() } ?: stringResource(
    when (kind) {
        ServiceKind.INTERNET -> R.string.settings_service_internet
        ServiceKind.PLAYLIST -> R.string.settings_page_playlists
        ServiceKind.GUIDE -> R.string.settings_page_guide
        ServiceKind.FILM_INFO -> R.string.settings_service_film_info
        ServiceKind.TRAILERS -> R.string.settings_service_trailers
        ServiceKind.SUBTITLES -> R.string.settings_service_subtitles
        ServiceKind.SKIPS -> R.string.settings_skip_group
        ServiceKind.STORAGE -> R.string.settings_service_storage
    },
)

/** The problem in a few words, after "Problem:". */
@Composable
internal fun ServiceReport.reason(): String = when (finding) {
    ServiceFinding.OFFLINE -> stringResource(R.string.settings_service_offline)
    ServiceFinding.PLAYLIST_ENDED -> stringResource(R.string.settings_service_ended)
    ServiceFinding.PLAYLIST_REFUSED -> stringResource(R.string.settings_service_refused)
    ServiceFinding.GUIDE_FAILED -> stringResource(R.string.settings_service_guide_failed)
    ServiceFinding.GUIDE_OLD -> when (val d = days) {
        null -> stringResource(R.string.settings_service_guide_never)
        else -> stringResource(R.string.settings_service_guide_old, pluralStringResource(R.plurals.settings_epg_guide_days_value, d, d))
    }
    ServiceFinding.TMDB_KEY_REFUSED -> stringResource(R.string.settings_service_key_refused)
    ServiceFinding.SIGNED_OUT -> stringResource(R.string.settings_service_signed_out)
    ServiceFinding.STORAGE_LOW -> stringResource(R.string.settings_service_space, fileSize(freeBytes))
    else -> stringResource(R.string.settings_service_silent)
}

@StringRes
internal fun ServiceFinding.help(kind: ServiceKind): Int = when (this) {
    ServiceFinding.OFFLINE -> R.string.settings_service_offline_help
    ServiceFinding.NO_PLAYLIST -> R.string.settings_service_no_playlist_help
    ServiceFinding.PLAYLIST_ENDED -> R.string.settings_service_ended_help
    ServiceFinding.PLAYLIST_REFUSED -> R.string.settings_service_refused_help
    ServiceFinding.PLAYLIST_SILENT -> R.string.settings_service_silent_playlist_help
    ServiceFinding.NO_GUIDE -> R.string.settings_service_no_guide_help
    ServiceFinding.GUIDE_FAILED, ServiceFinding.GUIDE_OLD -> R.string.settings_service_guide_help
    ServiceFinding.NO_FILM_INFO -> R.string.settings_service_no_film_info_help
    ServiceFinding.TMDB_KEY_REFUSED -> R.string.settings_service_key_refused_help
    ServiceFinding.NO_SUBTITLE_ACCOUNT -> R.string.settings_service_no_subtitles_help
    ServiceFinding.SIGNED_OUT -> R.string.settings_service_signed_out_help
    ServiceFinding.STORAGE_LOW -> R.string.settings_service_space_help
    ServiceFinding.SERVICE_SILENT, ServiceFinding.WORKS -> if (kind == ServiceKind.PLAYLIST) R.string.settings_service_silent_playlist_help else R.string.settings_service_silent_help
}
