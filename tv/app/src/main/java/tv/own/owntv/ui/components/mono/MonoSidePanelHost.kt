package tv.own.owntv.ui.components.mono

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.features.library.rememberLibraryTop
import tv.own.owntv.features.settings.page.SettingsExplanation
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.longPressMenuGuard
import tv.own.owntv.ui.components.restoreAfterDialogClose
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.components.LocalSettledPanel
import tv.own.owntv.ui.shared.components.MonoPanelEdge
import tv.own.owntv.ui.shared.components.MonoSidePanel
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.components.MonoSidePanelRow
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

/**
 * The window around [MonoSidePanel] for the TV: the app's popup, Back, focus held inside, and the first
 * focus. Every menu, picker and options panel opens through here; it is the only overlay pattern
 * (`docs/design/prime-ux-spec.md`, "One overlay pattern").
 *
 * [onBack] runs on Back and on a click outside: close, or step back a page. [initialFocus] is focused one
 * frame after the panel opens and again whenever [focusKey] changes (a second page of rows).
 */
/**
 * Keys an open side panel hands to what it floats over before its rows see them (the player's media keys:
 * seek and play / pause while a picker stays open). True when taken. Null: the panel keeps every key.
 */
val LocalSidePanelKeys = staticCompositionLocalOf<((KeyEvent) -> Boolean)?> { null }

@Composable
fun MonoSidePanelHost(
    title: String,
    onBack: () -> Unit,
    count: Int? = null,
    titleMaxLines: Int = 1,
    scrollable: Boolean = true,
    initialFocus: FocusRequester? = null,
    focusKey: Any? = Unit,
    /**
     * The first row, for a panel that must open at its top (first section label and first row fully shown).
     * Focusing a lower row makes the list scroll it into view, an animation that runs for many frames and
     * would win over any scroll-to-top issued meanwhile. So the host lets that scroll settle: if the list
     * did not move, the focus stays where it is; if it moved, the row was not fully visible, so the list
     * goes back to the top and the focus to [topFocus].
     */
    topFocus: FocusRequester? = null,
    /** With an icon the panel explains itself: the icon beside the title, and [line] under it. */
    icon: OwnTVIcon? = null,
    line: String? = null,
    /** Replaces the title line ([MonoSidePanel]). */
    header: (@Composable () -> Unit)? = null,
    edge: MonoPanelEdge = MonoPanelEdge.END,
    /** For a panel whose rows can be held: their hints, shown in the page's own lower end corner beside a panel at the start. */
    hints: MonoHintState? = null,
    hintHidden: Boolean = false,
    /** For a panel that holds a keyboard; every other panel keeps the shared width. */
    width: Dp = MonoSidePanelDefaults.Width,
    /** In a panel that has the screen for itself: what stands at the end side in place of [icon] and [line], and how wide the rows are. */
    aside: (@Composable () -> Unit)? = null,
    settledWidth: Dp = MonoSidePanelDefaults.SettledWidth,
    settledAsideWidth: Dp = MonoSidePanelDefaults.SettledAsideWidth,
    /** Optional overlay rendered inside the popup ABOVE the background scrim (e.g. live subtitle sample). */
    overlay: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    LaunchedEffect(focusKey) {
        if (initialFocus == null) return@LaunchedEffect
        restoreAfterDialogClose(initialFocus)
        if (topFocus != null) {
            repeat(3) { withFrameNanos { } }
            var frames = 0
            while (scrollState.isScrollInProgress && frames++ < 60) withFrameNanos { }
            if (scrollState.value > 0) {
                scrollState.scrollTo(0)
                runCatching { topFocus.requestFocus() }
            }
        }
    }
    BackHandler { onBack() }
    val passKeys = LocalSidePanelKeys.current
    val settled = LocalSettledPanel.current && edge == MonoPanelEdge.END
    OwnTVPopup(onDismissRequest = onBack, stageLayout = true, stageScaled = false) {
        CompositionLocalProvider(LocalMonoHint provides hints) {
            MonoSidePanel(
                title = title,
                count = count,
                titleMaxLines = titleMaxLines,
                scrollable = scrollable,
                scrollState = scrollState,
                scrimModifier = Modifier.longPressMenuGuard(),
                modifier = (if (passKeys != null) Modifier.onPreviewKeyEvent(passKeys) else Modifier).trapAllFocusExit()
                    // The panel sets its own width inside the safe margins; fixing the outer width overrules it.
                    .then(if (settled) Modifier else Modifier.width(width + MonoThemeTokens.spacing.tvSafeHorizontal * 2)),
                enterSpec = ownTvTween(MonoSidePanelDefaults.SlideMs),
                // With the screen for itself the panel has the icon and the line at its end side.
                header = header ?: icon?.let { { MonoPanelHeading(it.takeUnless { settled }, title, line.takeUnless { settled }) } },
                edge = edge,
                aside = aside ?: icon?.let { { SettingsExplanation(it, title, line.orEmpty()) } },
                settledWidth = settledWidth,
                settledAsideWidth = settledAsideWidth,
                settledTop = rememberLibraryTop(),
                content = content,
            )
        }
        if (overlay != null) {
            Box(Modifier.fillMaxSize(), content = overlay)
        }
        if (hints != null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
                MonoHintBar(hints.hint.takeUnless { hintHidden }, Modifier.hintBarPlace())
            }
        }
    }
}

/** A [MonoSidePanelRow] with the app's icons: [icon] leads, [locked] puts the lock before the check. */
@Composable
fun MonoSidePanelItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: OwnTVIcon? = null,
    iconFilled: Boolean = false,
    subtitle: String? = null,
    value: String? = null,
    count: Int? = null,
    checked: Boolean = false,
    enabled: Boolean = true,
    danger: Boolean = false,
    locked: Boolean = false,
    favourite: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    /** A long [text] takes a second line before it is cut. */
    wrapText: Boolean = false,
    /** A low row ([MonoSidePanelDefaults.CompactRowHeight]). */
    compact: Boolean = false,
    /** The chosen row of a list that stays open: a soft fill instead of the check. */
    lit: Boolean = false,
    /** A badge right after [text]. */
    label: String? = null,
    /** The row opens more rows: a small arrow at its end, in reading direction. */
    opens: Boolean = false,
    /** Replaces [icon] with other leading content, drawn in the icon column. */
    leadingContent: (@Composable (tint: Color, focused: Boolean) -> Unit)? = null,
) {
    MonoSidePanelRow(
        text = text,
        onClick = onClick,
        modifier = modifier,
        subtitle = subtitle,
        value = value,
        count = count,
        checked = checked,
        enabled = enabled,
        danger = danger,
        onLongClick = onLongClick,
        wrapText = wrapText,
        compact = compact,
        lit = lit,
        label = label,
        leading = leadingContent ?: icon?.let { { tint: Color, _: Boolean -> OwnTVIcon(it, tint, Modifier.size(18.dp), filled = iconFilled) } },
        trailing = when {
            locked || favourite -> ({ tint: Color ->
                if (locked && favourite) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MonoFavouriteMark()
                        OwnTVIcon(OwnTVIcon.LOCK, tint, Modifier.size(16.dp))
                    }
                } else {
                    if (favourite) MonoFavouriteMark() else OwnTVIcon(OwnTVIcon.LOCK, tint, Modifier.size(16.dp))
                }
            })
            opens -> ({ tint: Color -> OpensArrow(tint) })
            else -> null
        },
    )
}

/** Points the way the page is read: right in English, left in Arabic. */
@Composable
private fun OpensArrow(tint: Color) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    OwnTVIcon(OwnTVIcon.CHEVRON, tint, Modifier.size(16.dp).graphicsLayer { rotationZ = if (rtl) 180f else 0f })
}
