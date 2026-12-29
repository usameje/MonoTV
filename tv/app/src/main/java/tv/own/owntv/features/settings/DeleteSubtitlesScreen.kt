package tv.own.owntv.features.settings

import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.dao.LinkedSubtitle
import androidx.compose.ui.res.pluralStringResource
import tv.own.owntv.features.settings.page.SettingsFact
import tv.own.owntv.ui.components.rememberDialogFocusRestore
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.restoreAfterDialogClose

/**
 * Settings → OpenSubtitles account → Delete subtitles. A Movies/Series toggle at
 * the top, the downloaded subtitles for the selected section below (tap to delete one), and a
 * Delete all action (all / all movies / all series).
 */
@Composable
fun DeleteSubtitlesScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: DeleteSubtitlesViewModel = koinViewModel()
    val items by vm.items.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf<LinkedSubtitle?>(null) }
    var showDeleteAll by remember { mutableStateOf(false) }
    val rowsFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rowsFocus.requestFocus() }
    }
    // A window that closes gives the focus back to its row; the row of a deleted file is gone, then the page's first one gets it.
    val scrollState = rememberScrollState()
    val dialogFocus = rememberDialogFocusRestore(showDeleteAll || confirmDelete != null, scrollState)
    val deleteAllFocus = remember { FocusRequester() }
    val total = items.values.sumOf { it.size }
    // Removing the last subtitle detaches Delete all asynchronously; put focus on the empty-state rows once the list empties.
    LaunchedEffect(total == 0, items.isNotEmpty(), showDeleteAll || confirmDelete != null) {
        if (total == 0 && items.isNotEmpty() && !showDeleteAll && confirmDelete == null) {
            restoreAfterDialogClose(rowsFocus)
        }
    }
    StageFullPage(
        parents = emptyList(),
        settingsRoot = false,
        title = stringResource(R.string.settings_delete_subtitles),
        count = "",
        onBack = onBack,
        modifier = modifier,
        scroll = scrollState,
        rowsFocus = rowsFocus,
    ) {
        if (total > 0) {
            val deleteAllTitle = stringResource(R.string.settings_delete_all)
            StageSettingRow(
                OwnTVIcon.TRASH, deleteAllTitle,
                pluralStringResource(R.plurals.settings_subtitle_file_count, total, total), null,
                { dialogFocus.value = deleteAllFocus; showDeleteAll = true },
                Modifier.focusRequester(deleteAllFocus),
                help = SettingHelp(deleteAllTitle, stringResource(R.string.player_subtitles_delete_description), okHint = R.string.common_delete),
            )
        }
        items.forEach { (section, files) ->
            SubtitleFiles(section, files) { item, rowFocus -> dialogFocus.value = rowFocus; confirmDelete = item }
        }
    }

    confirmDelete?.let { item ->
        ConfirmDialog(
            title = stringResource(R.string.settings_delete_subtitle),
            message = stringResource(
                R.string.settings_delete_subtitle_message,
                item.languageName ?: item.language ?: item.fileName,
                item.displayTitle(),
            ),
            onConfirm = {
                dialogFocus.value = if (total > 1) deleteAllFocus else rowsFocus
                vm.deleteOne(item)
                confirmDelete = null
            },
            onDismiss = { confirmDelete = null },
        )
    }

    if (showDeleteAll) {
        PickerDialog(
            title = stringResource(R.string.settings_delete_all_subtitles),
            options = listOf(
                "ALL" to stringResource(R.string.settings_delete_all),
                "MOVIES" to stringResource(R.string.settings_delete_all_movies),
                "SERIES" to stringResource(R.string.settings_delete_all_series),
            ),
            selected = "",
            onSelect = { choice ->
                when (choice) {
                    "ALL" -> vm.deleteAll()
                    "MOVIES" -> vm.deleteAllMovies()
                    "SERIES" -> vm.deleteAllSeries()
                }
                showDeleteAll = false
            },
            onDismiss = { showDeleteAll = false },
        )
    }
}

/** The files of one section under its name; OK on one asks before it goes. */
@Composable
private fun SubtitleFiles(section: DeleteSubtitlesViewModel.Section, files: List<LinkedSubtitle>, onDelete: (LinkedSubtitle, FocusRequester) -> Unit) {
    val name = stringResource(if (section == DeleteSubtitlesViewModel.Section.MOVIES) R.string.settings_movies else R.string.settings_series)
    StageSettingsHeading(name, null)
    if (files.isEmpty()) {
        SettingsFact(OwnTVIcon.SUBTITLE, stringResource(R.string.settings_no_downloaded_subtitles, name.lowercase()))
        return
    }
    val help = stringResource(R.string.settings_subtitle_delete_help)
    val separator = dotSeparator()
    files.forEach { item ->
        key(item.cacheId, item.contentKey) {
            val rowFocus = remember { FocusRequester() }
            val title = item.displayTitle()
            StageSettingRow(
                icon = OwnTVIcon.SUBTITLE,
                title = title,
                desc = listOfNotNull(item.languageName ?: item.language, item.releaseName).joinToString(separator),
                value = null,
                onClick = { onDelete(item, rowFocus) },
                modifier = Modifier.focusRequester(rowFocus),
                help = SettingHelp(title, help, okHint = R.string.common_delete),
            )
        }
    }
}

@Composable
private fun LinkedSubtitle.displayTitle(): String {
    val episodeTitle = episodeDisplayTitleParts(mediaType, contentTitle, contentKey) ?: return contentTitle
    return stringResource(
        R.string.player_episode_context_title,
        episodeTitle.baseTitle,
        episodeTitle.season,
        episodeTitle.episode,
    )
}

internal data class EpisodeDisplayTitleParts(
    val baseTitle: String,
    val season: Int,
    val episode: Int,
)

/**
 * Normalizes subtitle links written by both schema generations. Pre-i18n rows persisted the English
 * display suffix in [contentTitle]; current rows persist only the raw series title. Strip the old
 * suffix only when its numbers exactly match [contentKey], then let Compose format it for the locale.
 */
internal fun episodeDisplayTitleParts(
    mediaType: String,
    contentTitle: String,
    contentKey: String,
): EpisodeDisplayTitleParts? {
    if (mediaType != "SERIES") return null
    val match = Regex(":S(\\d+)E(\\d+)$").find(contentKey) ?: return null
    val season = match.groupValues[1].toInt()
    val episode = match.groupValues[2].toInt()
    val legacySuffix = " · S${season}E${episode}"
    return EpisodeDisplayTitleParts(
        baseTitle = contentTitle.removeSuffix(legacySuffix),
        season = season,
        episode = episode,
    )
}
