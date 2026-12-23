package tv.own.owntv.features.shell.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.features.settings.lock.MenuChangeGate
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoMenuHeader
import tv.own.owntv.ui.components.mono.MonoMenuItem
import tv.own.owntv.ui.components.mono.MonoMenuPopupHost
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** What the hold-OK menu of a category can hold; Back closes it, so there is no "Cancel". */
internal enum class CategoryMenuRow { SORT, MOVE, HIDE, LOCK, RESTORE }

/** One page: [sorts] is Live's "Sort channels". */
internal fun categoryMenuRows(sorts: Boolean, canMove: Boolean, canHide: Boolean, canLock: Boolean, restores: Boolean): List<CategoryMenuRow> =
    CategoryMenuRow.entries.filter {
        when (it) {
            CategoryMenuRow.SORT -> sorts
            CategoryMenuRow.MOVE -> canMove
            CategoryMenuRow.HIDE -> canHide
            CategoryMenuRow.LOCK -> canLock
            CategoryMenuRow.RESTORE -> restores
        }
    }

/** Long-press quick actions for a category (move / hide / lock / restore) in near-opaque Mono menu. */
@Composable
fun CategoryContextMenu(
    categoryName: String,
    canHide: Boolean,
    canMove: Boolean = true,
    onHide: () -> Unit,
    onMove: () -> Unit,
    onDismiss: () -> Unit,
    resetLabel: String? = null,
    resetLines: List<String>? = null,
    onReset: () -> Unit = {},
    locked: Boolean? = null,
    onToggleLock: () -> Unit = {},
    /** Live's "Sort channels", with the order in use; null leaves it out. */
    sortValue: String? = null,
    onSort: () -> Unit = {},
    /** The category's label badge, beside its name. */
    badge: String? = null,
) {
    val focus = remember { FocusRequester() }
    var confirmingReset by remember { mutableStateOf(false) }
    val gate: MenuChangeGate = koinInject()
    if (!confirmingReset) {
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        MonoMenuPopupHost(width = 340.dp, onDismiss = onDismiss, alignment = Alignment.Center) {
            MonoMenuHeader(title = categoryName, badge = badge)
            categoryMenuRows(sorts = sortValue != null, canMove = canMove, canHide = canHide, canLock = locked != null, restores = resetLabel != null)
                .forEachIndexed { index, row ->
                    val modifier = if (index == 0) Modifier.focusRequester(focus) else Modifier
                    when (row) {
                        CategoryMenuRow.SORT -> MonoMenuItem(
                            text = stringResource(R.string.live_sort_channels_title), icon = OwnTVIcon.SORT, value = sortValue,
                            onClick = onSort, modifier = modifier,
                        )
                        CategoryMenuRow.MOVE -> MonoMenuItem(
                            text = stringResource(R.string.content_move), icon = OwnTVIcon.MOVE, onClick = { gate.run(onMove) }, modifier = modifier,
                        )
                        CategoryMenuRow.HIDE -> MonoMenuItem(
                            text = stringResource(R.string.common_hide), icon = OwnTVIcon.EYE_OFF, onClick = { gate.run(onHide) }, modifier = modifier,
                        )
                        CategoryMenuRow.LOCK -> MonoMenuItem(
                            text = stringResource(if (locked == true) R.string.settings_customize_remove_lock else R.string.content_category_lock),
                            icon = OwnTVIcon.LOCK, onClick = { gate.run(onToggleLock) }, modifier = modifier,
                        )
                        CategoryMenuRow.RESTORE -> MonoMenuItem(
                            text = resetLabel.orEmpty(), icon = OwnTVIcon.REFRESH, onClick = { gate.run { confirmingReset = true } }, modifier = modifier,
                        )
                    }
                }
        }
    }
    if (confirmingReset) {
        RestoreConfirmPopup(
            categoryName = categoryName,
            badge = badge,
            restoreLabel = resetLabel,
            lines = resetLines,
            onRestore = onReset,
            onDismiss = { confirmingReset = false },
        )
    }
}

@Composable
private fun RestoreConfirmPopup(
    categoryName: String,
    badge: String?,
    restoreLabel: String?,
    lines: List<String>?,
    onRestore: () -> Unit,
    onDismiss: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    val nothing = lines?.isEmpty() == true
    val focusManager = LocalFocusManager.current
    LaunchedEffect(lines?.isEmpty()) {
        withFrameNanos { }
        focusManager.clearFocus(force = true)
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    MonoMenuPopupHost(width = 360.dp, onDismiss = onDismiss, alignment = Alignment.Center) {
        MonoMenuHeader(title = categoryName, badge = badge)
        MonoText(
            text = stringResource(
                if (nothing) R.string.content_category_restore_nothing
                else R.string.content_category_restore_question,
            ),
            style = MonoThemeTokens.typography.body,
            color = colors.onBackground,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
            modifier = Modifier.padding(horizontal = spacing.sm, vertical = spacing.xs),
        )
        lines?.forEach { line ->
            Row(
                modifier = Modifier.padding(start = spacing.md, end = spacing.sm, bottom = spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Box(Modifier.size(5.dp).clip(CircleShape).background(colors.onSurfaceMuted))
                MonoText(line, style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, textDirection = TextDirection.Content, textAlign = TextAlign.Start)
            }
        }
        Spacer(Modifier.height(spacing.md))
        if (!lines.isNullOrEmpty()) {
            MonoMenuItem(
                text = restoreLabel ?: stringResource(R.string.common_reset),
                icon = OwnTVIcon.REFRESH,
                onClick = onRestore,
                modifier = Modifier.focusRequester(focus),
            )
        }
        MonoMenuItem(
            text = stringResource(R.string.common_cancel),
            icon = OwnTVIcon.CLOSE,
            onClick = onDismiss,
            modifier = if (lines.isNullOrEmpty()) Modifier.focusRequester(focus) else Modifier,
        )
    }
}
