package tv.own.owntv.features.setup

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.sync.ImportStage
import tv.own.owntv.core.sync.SyncPhase
import tv.own.owntv.core.sync.importProgressDisplay
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.formatCount
import tv.own.owntv.ui.components.mono.MonoWindow
import tv.own.owntv.ui.components.mono.MonoWindowButton
import tv.own.owntv.ui.components.primaryText
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val MarkSize = 18.dp

/**
 * While a new source is being fetched: what is arriving, kind by kind. The same window in the first setup and
 * in Settings › Playlists. [name] is null for what has no single name (several playlists linked at once).
 */
@Composable
internal fun SourceAddingWindow(name: String?, progress: ImportStage?, onCancel: () -> Unit, onBackground: () -> Unit) {
    MonoWindow(
        icon = OwnTVIcon.REFRESH,
        title = name?.let { stringResource(R.string.window_source_adding, it) } ?: stringResource(R.string.setup_importing_catalog),
        line = stringResource(R.string.window_source_adding_line),
        onDismiss = onCancel,
        buttons = listOf(
            MonoWindowButton(stringResource(R.string.common_cancel), onCancel),
            MonoWindowButton(stringResource(R.string.window_continue_background), onBackground, focused = true),
        ),
    ) {
        val rows = progress?.let(::sourceProgressRows).orEmpty()
        if (rows.isEmpty()) {
            val text = progress?.importProgressDisplay()?.primaryText() ?: stringResource(R.string.setup_preparing_catalog)
            WindowProgressRow(null, text, null, RowMark.WORKING)
        }
        rows.forEach { row ->
            WindowProgressRow(
                icon = when (row.phase) {
                    SyncPhase.LIVE -> OwnTVIcon.LIVE_TV
                    SyncPhase.MOVIES -> OwnTVIcon.MOVIES
                    SyncPhase.SERIES -> OwnTVIcon.SERIES
                },
                text = stringResource(
                    when (row.phase) {
                        SyncPhase.LIVE -> R.string.content_channel_overlay_title
                        SyncPhase.MOVIES -> R.string.common_nav_movies
                        SyncPhase.SERIES -> R.string.common_nav_series
                    },
                ),
                value = if (row.mark == RowMark.WAITING) stringResource(R.string.window_row_waiting) else formatCount(row.count),
                mark = row.mark,
            )
        }
    }
}

/** The new source is there: [line] says what arrived. [onAddGuide] is offered when it brought no TV guide. */
@Composable
internal fun SourceReadyWindow(title: String, line: String, doneLabel: String, onDone: () -> Unit, onAddGuide: (() -> Unit)?) {
    MonoWindow(
        icon = OwnTVIcon.CHECK_CIRCLE,
        title = title,
        line = line,
        onDismiss = onDone,
        buttons = listOfNotNull(
            onAddGuide?.let { MonoWindowButton(stringResource(R.string.setup_add_guide), it, icon = OwnTVIcon.EPG) },
            MonoWindowButton(doneLabel, onDone, focused = true),
        ),
    )
}

@Composable
internal fun SourceFailedWindow(reason: String, onBack: () -> Unit, onRetry: () -> Unit) {
    MonoWindow(
        icon = OwnTVIcon.WARNING,
        title = stringResource(R.string.window_source_failed),
        line = reason,
        onDismiss = onBack,
        buttons = listOf(
            MonoWindowButton(stringResource(R.string.common_back), onBack),
            MonoWindowButton(stringResource(R.string.setup_try_again), onRetry, focused = true),
        ),
    )
}

internal enum class RowMark { WAITING, WORKING, DONE }

internal data class SourceProgressRow(val phase: SyncPhase, val count: Int, val mark: RowMark)

/** The kinds this run fetches, in the app's order. Empty until the first one has something to show. */
internal fun sourceProgressRows(stage: ImportStage): List<SourceProgressRow> {
    if (stage.measuringConnections || (stage.totalProcessed == 0 && stage.finished.isEmpty())) return emptyList()
    return listOf(
        Triple(SyncPhase.LIVE, stage.liveActive, stage.liveProcessed),
        Triple(SyncPhase.MOVIES, stage.moviesActive, stage.moviesProcessed),
        Triple(SyncPhase.SERIES, stage.seriesActive, stage.seriesProcessed),
    ).filter { it.second }.map { (phase, _, count) ->
        val mark = when {
            phase in stage.finished -> RowMark.DONE
            count > 0 -> RowMark.WORKING
            else -> RowMark.WAITING
        }
        SourceProgressRow(phase, count, mark)
    }
}

/** A line of a working window: never focused, only read. */
@Composable
private fun WindowProgressRow(icon: OwnTVIcon?, text: String, value: String?, mark: RowMark) {
    val colors = MonoThemeTokens.colors
    val type = MonoThemeTokens.typography
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = MonoSidePanelDefaults.RowHeight)
            .alpha(if (mark == RowMark.WAITING) 0.5f else 1f)
            .padding(horizontal = MonoSidePanelDefaults.TextInset, vertical = MonoSidePanelDefaults.RowPadding),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) OwnTVIcon(icon, colors.onSurfaceMuted, Modifier.size(18.dp))
        MonoText(
            text,
            style = type.label.copy(fontWeight = FontWeight.Medium),
            color = colors.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (value != null) MonoText(value, style = type.meta, color = colors.onSurfaceMuted, maxLines = 1)
        when (mark) {
            RowMark.WAITING -> Box(Modifier.size(MarkSize).border(2.dp, colors.onSurfaceMuted, CircleShape))
            RowMark.WORKING -> OwnTVSpinner(sizeDp = MarkSize.value.toInt(), color = colors.onBackground)
            RowMark.DONE -> OwnTVIcon(OwnTVIcon.CHECK_CIRCLE, colors.onBackground, Modifier.size(MarkSize))
        }
    }
}
