package tv.own.owntv.features.more

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.BuildConfig
import tv.own.owntv.R
import tv.own.owntv.core.i18n.SupportedLocales
import tv.own.owntv.core.update.UpdateManager
import tv.own.owntv.features.downloads.recordingWhen
import tv.own.owntv.features.settings.mono.MonoActionPill
import tv.own.owntv.features.settings.mono.MonoTag
import tv.own.owntv.features.settings.mono.MonoThemeIconPreview
import tv.own.owntv.features.shell.components.GITHUB_REPO
import tv.own.owntv.features.update.UpdateDialog
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.brand.MonoLogo
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.settings.MonoThemePreviews
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeId
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

@Composable
internal fun MonoAboutPane(
    vm: MoreCountsViewModel,
    activeTheme: MonoThemeId,
    entry: FocusRequester,
    onOpenLanguage: () -> Unit,
) {
    val manager: UpdateManager = koinInject()
    val updateState by manager.state.collectAsStateWithLifecycle()
    val checkedAt by vm.lastUpdateCheckAt.collectAsStateWithLifecycle()
    var showUpdate by remember { mutableStateOf(false) }
    val updateFocus = remember { FocusRequester() }
    var updateWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(showUpdate) {
        if (showUpdate) updateWasOpen = true
        else if (updateWasOpen) { updateWasOpen = false; withFrameNanos { }; runCatching { updateFocus.requestFocus() } }
    }

    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).focusGroup()) {
        MonoAboutHeader(activeTheme, updateState, checkedAt)
        MonoText(
            text = stringResource(R.string.more_about_description),
            style = MonoThemeTokens.typography.body,
            color = colors.onBackground,
            modifier = Modifier.padding(top = spacing.lg).widthIn(max = 620.dp),
        )
        MonoText(
            text = stringResource(R.string.audio_service_credits),
            style = MonoThemeTokens.typography.meta,
            color = colors.onSurfaceMuted,
            modifier = Modifier.padding(top = spacing.xs).widthIn(max = 620.dp),
        )
        MonoText(
            text = stringResource(R.string.about_upstream_attribution),
            style = MonoThemeTokens.typography.meta,
            color = colors.onSurfaceMuted,
            modifier = Modifier.padding(top = spacing.sm).widthIn(max = 620.dp),
        )
        MonoTmdbCreditCard(Modifier.padding(top = spacing.md).widthIn(max = 620.dp))
        MonoAboutActions(entry, updateFocus, onOpenLanguage) { showUpdate = true }
    }
    if (showUpdate) UpdateDialog(onDismiss = { showUpdate = false }, checkOnOpen = true)
}

@Composable
private fun MonoAboutHeader(
    activeTheme: MonoThemeId,
    updateState: UpdateManager.State,
    checkedAt: Long?,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val sep = stringResource(R.string.content_epg_bits_separator)
    val locale = LocalConfiguration.current.locales[0]
    val tag = when (updateState) {
        UpdateManager.State.UpToDate -> stringResource(R.string.more_about_up_to_date)
        is UpdateManager.State.Available, is UpdateManager.State.Downloading, is UpdateManager.State.Ready -> stringResource(R.string.update_available)
        else -> null
    }
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.xl), verticalAlignment = Alignment.CenterVertically) {
        MonoThemeIconPreview(MonoThemePreviews.of(activeTheme), size = 76.dp)
        Column {
            MonoLogo(width = 160.dp, letters = colors.onBackground, play = colors.accent)
            Row(Modifier.padding(top = spacing.sm), horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                MonoText(stringResource(R.string.settings_about_version, BuildConfig.VERSION_NAME).westernDigits(), style = MonoThemeTokens.typography.heading, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                tag?.let { MonoTag(it.uppercase(locale), accentTint = true) }
            }
            MonoText(
                listOfNotNull(
                    checkedAt?.let { stringResource(R.string.more_about_checked, recordingWhen(it)) },
                    stringResource(R.string.more_about_license),
                ).joinToString(sep).westernDigits(),
                style = MonoThemeTokens.typography.meta,
                color = colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = spacing.xs),
            )
        }
    }
}

@Composable
private fun MonoTmdbCreditCard(modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Column(
        modifier
            .fillMaxWidth()
            .background(colors.surface, MonoThemeTokens.shapes.medium)
            .padding(spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        Image(
            painter = painterResource(R.drawable.ic_tmdb_logo),
            contentDescription = stringResource(R.string.settings_tmdb_attribution),
            modifier = Modifier.height(16.dp),
            contentScale = ContentScale.FillHeight,
        )
        MonoText(stringResource(R.string.settings_tmdb_attribution), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted)
        MonoText(stringResource(R.string.about_justwatch_credit), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted)
        MonoText(stringResource(R.string.about_tmdb_privacy), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted)
    }
}

@Composable
private fun MonoAboutActions(
    entry: FocusRequester,
    updateFocus: FocusRequester,
    onOpenLanguage: () -> Unit,
    onCheckUpdates: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val languages = SupportedLocales.all.count { it.packaged }
    Row(
        Modifier.padding(top = spacing.lg, bottom = spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.height(40.dp).background(colors.surface, MonoThemeTokens.shapes.medium).padding(horizontal = spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OwnTVIcon(OwnTVIcon.NETWORK, colors.onSurfaceMuted, Modifier.size(16.dp))
            MonoText(GITHUB_REPO, style = MonoThemeTokens.typography.button, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MonoActionPill(
            text = pluralStringResource(R.plurals.more_about_languages, languages, languages).westernDigits(),
            icon = OwnTVIcon.LIST,
            onClick = onOpenLanguage,
            modifier = Modifier.focusRequester(entry),
        )
        MonoActionPill(
            text = stringResource(R.string.settings_check_updates),
            icon = OwnTVIcon.REFRESH,
            onClick = onCheckUpdates,
            modifier = Modifier.focusRequester(updateFocus),
        )
    }
}
