package tv.own.owntv.features.settings.page

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.BuildConfig
import tv.own.owntv.R
import tv.own.owntv.core.i18n.SupportedLocales
import tv.own.owntv.features.shell.components.GITHUB_REPO
import tv.own.owntv.core.update.UpdateManager
import tv.own.owntv.features.downloads.recordingWhen
import tv.own.owntv.features.shell.mono.LocalMonoThemeId
import tv.own.owntv.features.settings.mono.MonoThemeIconPreview
import tv.own.owntv.ui.shared.settings.MonoThemePreviews
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.format.westernDigits

/** The app itself: its version, whose work is in it and what leaves the device. It never asks for the PIN. */
@Composable
internal fun aboutCards(env: SettingsEnv): List<SettingsCard> {
    val languages = SupportedLocales.all.count { it.packaged }
    val app = facts(
        key = "about_app",
        icon = OwnTVIcon.INFO,
        title = stringResource(R.string.settings_about_app),
        help = stringResource(R.string.more_about_description),
        value = stringResource(R.string.settings_about_version, BuildConfig.VERSION_NAME).westernDigits(),
        preview = { MonoThemeIconPreview(MonoThemePreviews.of(LocalMonoThemeId.current), size = 76.dp) },
    )
    val spoken = SettingsRow(
        key = "about_languages",
        icon = OwnTVIcon.LANGUAGE,
        title = stringResource(R.string.settings_language),
        help = stringResource(R.string.settings_language_description),
        value = pluralStringResource(R.plurals.more_about_languages, languages, languages).westernDigits(),
        okHint = R.string.settings_key_open,
        onClick = { env.state.closeInto(SettingsPlace.APP) },
    )
    val code = facts(
        key = "about_code",
        icon = OwnTVIcon.CODE,
        title = stringResource(R.string.settings_about_code),
        help = listOf(stringResource(R.string.more_about_license), stringResource(R.string.about_upstream_attribution)).joinToString("\n\n"),
        value = GITHUB_REPO,
    )
    return listOf(SettingsCard(null, listOf(app, updateRow(env), spoken)), SettingsCard(null, listOf(dataRow(), sentRow(), code)))
}

@Composable
private fun updateRow(env: SettingsEnv): SettingsRow {
    val manager: UpdateManager = koinInject()
    val update by manager.state.collectAsStateWithLifecycle()
    val checkedAt by env.counts.lastUpdateCheckAt.collectAsStateWithLifecycle()
    val checked = checkedAt?.let { stringResource(R.string.more_about_checked, recordingWhen(it)).westernDigits() }
    return SettingsRow(
        key = "about_update",
        icon = OwnTVIcon.REFRESH,
        title = stringResource(R.string.settings_check_updates),
        help = checked ?: stringResource(R.string.settings_about_version, BuildConfig.VERSION_NAME).westernDigits(),
        value = when (update) {
            UpdateManager.State.UpToDate -> stringResource(R.string.more_about_up_to_date)
            is UpdateManager.State.Available, is UpdateManager.State.Downloading, is UpdateManager.State.Ready -> stringResource(R.string.update_available)
            else -> checked
        },
        okHint = R.string.settings_check_now,
        onClick = env.opens(SettingsSheet.UPDATE, "about_update"),
    )
}

/** TMDB asks for its logo and these words. */
@Composable
private fun dataRow() = facts(
    key = "about_data",
    icon = OwnTVIcon.IMAGE,
    title = stringResource(R.string.settings_about_data),
    help = listOf(stringResource(R.string.settings_tmdb_attribution), stringResource(R.string.about_justwatch_credit), stringResource(R.string.audio_service_credits)).joinToString("\n\n"),
    value = "TMDB",
    preview = {
        Image(painterResource(R.drawable.ic_tmdb_logo), contentDescription = null, modifier = Modifier.height(24.dp), contentScale = ContentScale.FillHeight)
    },
)

@Composable
private fun sentRow() = facts(
    key = "about_sent",
    icon = OwnTVIcon.LOCK,
    title = stringResource(R.string.settings_about_sent),
    help = stringResource(R.string.settings_about_sent_help),
    value = null,
)

/** A row that is only there to be read. */
private fun facts(key: String, icon: OwnTVIcon, title: String, help: String, value: String?, preview: (@Composable () -> Unit)? = null) =
    SettingsRow(key = key, icon = icon, title = title, help = help, value = value, okHint = null, preview = preview, onClick = {})
