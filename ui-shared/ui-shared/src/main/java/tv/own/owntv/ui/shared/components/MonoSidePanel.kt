package tv.own.owntv.ui.shared.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The one overlay pattern for menus and panels: its measures, fixed in one place. */
object MonoSidePanelDefaults {
    /** Every panel is this wide; a name that does not fit ellipsizes. */
    val Width: Dp = 380.dp

    /** The room between a popup's border and what is in it, the same on all four sides. */
    val EdgePadding: Dp = 16.dp

    /** From a popup's title to what is under it. */
    val TitleGap: Dp = 8.dp

    /** Every row is at least this tall: the same target in the sort list and the options. */
    val RowHeight: Dp = 42.dp

    /** A row of a category list. */
    val CompactRowHeight: Dp = 40.dp

    /** Between two rows. */
    val RowGap: Dp = 2.dp

    /** From a row's edge to its words; titles and section labels start on the same line. */
    val TextInset: Dp = 12.dp
    val RowPadding: Dp = 6.dp

    /** Above and below a dividing line. */
    val DividerGap: Dp = 6.dp

    /** Above a section's label, so its words stand as far from a line over it as a row's do. */
    val SectionGap: Dp = 10.dp

    /** Above a popup's buttons. */
    val ButtonsGap: Dp = 12.dp

    /** The room of an arrow above or below a list that scrolls. */
    val ArrowRoom: Dp = 14.dp

    const val SlideMs: Int = 220
}

/**
 * The side a panel stands on, in reading direction. [END] is the rule; [START] is for the category picker, beside its
 * pill; [CENTER] is for the search window, which fades in instead of sliding.
 */
enum class MonoPanelEdge { START, CENTER, END }

/**
 * The offset in px of a panel [slide] of the way off its [edge]: 1 is fully out, 0 is in place. The end
 * edge is the right one in left-to-right and the left one in right-to-left, so the sign follows [rtl]. A centred
 * panel never moves.
 */
fun sidePanelOffsetPx(slide: Float, panelWidthPx: Float, edgeGapPx: Float, rtl: Boolean, edge: MonoPanelEdge = MonoPanelEdge.END): Float =
    if (edge == MonoPanelEdge.CENTER) 0f else (panelWidthPx + edgeGapPx) * slide * if (rtl == (edge == MonoPanelEdge.END)) -1f else 1f

/**
 * A floating rounded card on the end edge ([edge]) over a dimmed page: the shape every menu, picker and options
 * panel of the TV shares. Title (with an optional count badge) on top, then the [content], sections and
 * rows from [MonoSidePanelSection] and [MonoSidePanelRow]. The window, Back and focus are the host's.
 *
 * [scrollable] scrolls the content in the card; pass false when the content scrolls itself (a lazy list
 * that takes `Modifier.weight(1f, fill = false)`). [scrollState] lets the host scroll the content.
 */
@Composable
fun MonoSidePanel(
    title: String,
    modifier: Modifier = Modifier,
    scrimModifier: Modifier = Modifier,
    count: Int? = null,
    titleMaxLines: Int = 1,
    scrollable: Boolean = true,
    scrollState: ScrollState = rememberScrollState(),
    enterSpec: AnimationSpec<Float> = tween(MonoSidePanelDefaults.SlideMs),
    /** Replaces the title line, for a panel about one thing with a picture (an episode). */
    header: (@Composable () -> Unit)? = null,
    edge: MonoPanelEdge = MonoPanelEdge.END,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shape = MonoThemeTokens.shapes.large
    val slide = remember { Animatable(1f) }
    LaunchedEffect(Unit) { slide.animateTo(0f, enterSpec) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val edgeGapPx = with(LocalDensity.current) { spacing.tvSafeHorizontal.toPx() }
    Box(
        scrimModifier.fillMaxSize().background(colors.scrim),
        contentAlignment = when (edge) {
            MonoPanelEdge.START -> Alignment.CenterStart
            MonoPanelEdge.CENTER -> Alignment.Center
            MonoPanelEdge.END -> Alignment.CenterEnd
        },
    ) {
        Column(
            modifier
                .padding(horizontal = spacing.tvSafeHorizontal, vertical = spacing.tvSafeVertical)
                .width(MonoSidePanelDefaults.Width)
                .graphicsLayer {
                    translationX = sidePanelOffsetPx(slide.value, size.width, edgeGapPx, rtl, edge)
                    if (edge == MonoPanelEdge.CENTER) alpha = 1f - slide.value
                }
                .background(colors.popupSurface, shape)
                .border(1.dp, colors.popupBorder, shape)
                .padding(MonoSidePanelDefaults.EdgePadding)
                .focusGroup(),
        ) {
            if (header != null) header() else MonoSidePanelHeader(title, count, titleMaxLines)
            if (scrollable) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(scrollState), Arrangement.spacedBy(MonoSidePanelDefaults.RowGap), content = content)
            } else {
                content()
            }
        }
    }
}

/** The place of a panel's title, or of what replaces it. */
fun Modifier.monoPanelTitle(): Modifier =
    fillMaxWidth().padding(start = MonoSidePanelDefaults.TextInset, end = MonoSidePanelDefaults.TextInset, bottom = MonoSidePanelDefaults.TitleGap)

@Composable
private fun MonoSidePanelHeader(title: String, count: Int?, maxLines: Int) {
    val spacing = MonoThemeTokens.spacing
    Row(
        Modifier.monoPanelTitle(),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoText(
            text = title,
            style = MonoThemeTokens.typography.heading,
            color = MonoThemeTokens.colors.onBackground,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Start,
            modifier = Modifier.weight(1f),
        )
        if (count != null) MonoCountBadge(count, focused = false)
    }
}

/**
 * A section heading inside a panel, with an optional one-line [hint] under it. The label is primary text
 * (SemiBold) with an optional [icon] in the same column as the rows' icons, so label and rows line up.
 * Everything starts on the panel's start edge (right in RTL, left in LTR) whatever script the words are
 * in; the direction is the layout's, never the text's. The hint stays muted and sits under the label text.
 */
@Composable
fun MonoSidePanelSection(text: String, hint: String? = null, icon: (@Composable (tint: Color) -> Unit)? = null) {
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    Column(Modifier.fillMaxWidth().padding(start = MonoSidePanelDefaults.TextInset, end = MonoSidePanelDefaults.TextInset, top = MonoSidePanelDefaults.SectionGap, bottom = spacing.xs)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            icon?.let { Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) { it(colors.onBackground) } }
            MonoText(
                text = text,
                style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start,
                modifier = Modifier.weight(1f),
            )
        }
        if (!hint.isNullOrBlank()) {
            MonoText(
                text = hint,
                style = MonoThemeTokens.typography.meta,
                color = colors.onSurfaceMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth().padding(start = if (icon != null) 28.dp else 0.dp),
            )
        }
    }
}

/** A thin rule between the parts of a panel. */
@Composable
fun MonoSidePanelDivider() {
    Box(
        Modifier
            .padding(vertical = MonoSidePanelDefaults.DividerGap)
            .fillMaxWidth()
            .height(1.dp)
            .background(MonoThemeTokens.colors.surfaceVariant),
    )
}

/**
 * One row. Focused it takes `focusFill` and every ink on it switches to `onFocus` / `onFocusMuted` (§3);
 * the check is a white disc on the panel and `onFocus` on the fill. [leading] and [trailing] get the tint
 * to draw an icon with. Order at the end: [value], [trailing], the check, then the count badge.
 * [wrapText] gives a long [text] a second line instead of cutting it after one; the row grows with it. [label]
 * is a badge right after the text's last line ([MonoLabelledName]). [compact] is a low row with less room around it.
 * [lit] marks the chosen row of a list that stays open: a soft fill in place of a check, until the row is focused.
 */
@Composable
fun MonoSidePanelRow(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    count: Int? = null,
    checked: Boolean = false,
    enabled: Boolean = true,
    danger: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    wrapText: Boolean = false,
    compact: Boolean = false,
    lit: Boolean = false,
    label: String? = null,
    leading: (@Composable (tint: Color, focused: Boolean) -> Unit)? = null,
    trailing: (@Composable (tint: Color) -> Unit)? = null,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ink = when {
        focused -> colors.onFocus
        danger -> colors.error
        else -> colors.onBackground
    }
    val muted = when {
        focused -> colors.onFocusMuted
        danger -> colors.error
        // Muted ink would be too faint on the fill.
        lit -> colors.onBackground
        else -> colors.onSurfaceMuted
    }
    Row(
        modifier
            .fillMaxWidth()
            .then(if (lit) Modifier.semantics { selected = true } else Modifier)
            .heightIn(min = if (compact) MonoSidePanelDefaults.CompactRowHeight else MonoSidePanelDefaults.RowHeight)
            .alpha(if (enabled) 1f else 0.45f)
            .background(if (focused) colors.focusFill else if (lit) colors.buttonFill else Color.Transparent, MonoThemeTokens.shapes.medium)
            .onPreviewKeyEvent { e ->
                if (onLongClick != null && enabled && e.type == KeyEventType.KeyDown && e.key == Key.Menu) {
                    onLongClick(); true
                } else {
                    false
                }
            }
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = if (compact) 10.dp else MonoSidePanelDefaults.TextInset, vertical = if (compact) spacing.xs else MonoSidePanelDefaults.RowPadding),
        horizontalArrangement = Arrangement.spacedBy(if (compact) spacing.sm else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalOnFocusFill provides focused) { leading?.invoke(muted, focused) }
        // The name keeps to the row's start edge and reads in its own direction, so an Arabic name in a
        // left-to-right app (or the reverse) never drifts toward the count.
        Column(Modifier.weight(1f)) {
            val style = MonoThemeTokens.typography.label.copy(
                fontWeight = if (focused || checked || lit) FontWeight.SemiBold else FontWeight.Medium,
            ).control()
            if (wrapText || label != null) {
                CompositionLocalProvider(LocalOnFocusFill provides focused) {
                    MonoLabelledName(text, label, style, ink, maxLines = if (wrapText) 2 else 1)
                }
            } else {
                MonoText(
                    text = text,
                    style = style,
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
            if (!subtitle.isNullOrBlank()) {
                MonoText(
                    text = subtitle,
                    style = MonoThemeTokens.typography.meta,
                    color = muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
        }
        if (!value.isNullOrBlank()) {
            MonoText(
                text = value,
                style = MonoThemeTokens.typography.meta,
                color = muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
            )
        }
        CompositionLocalProvider(LocalOnFocusFill provides focused) { trailing?.invoke(muted) }
        if (checked) MonoCheckMark(if (focused) colors.onFocus else Color.White, Modifier.size(18.dp))
        if (count != null && count > 0) MonoCountBadge(count, focused, lit = lit)
    }
}

/** A solid disc with the check cut out of it, on a 24-unit grid. The app's one check mark: it reads over anything. */
const val MONO_CHECK_DISC = "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0zM8.37 11.6L10.63 13.79L15.56 8.175L17.44 9.825L10.77 17.41L6.63 13.4Z"

/** The check that marks the chosen row, in every panel. White in every theme, `onFocus` on the light fill. */
@Composable
fun MonoCheckMark(tint: Color, modifier: Modifier = Modifier) {
    val disc = remember { PathParser().parsePathString(MONO_CHECK_DISC).toPath() }
    Canvas(modifier) {
        val s = size.minDimension / 24f
        scale(s, s, pivot = Offset.Zero) { drawPath(disc, tint) }
    }
}

/**
 * A small rounded pill holding an item count, the same in a panel and on a chip: tabular numbers so a
 * column of badges lines up, a soft ink tint that shows on the panel and on a chip alike, and a softer
 * ink-coloured fill on a focused (light) row or chip.
 */
@Composable
fun MonoCountBadge(count: Int, focused: Boolean, modifier: Modifier = Modifier, lit: Boolean = false) {
    val colors = MonoThemeTokens.colors
    val fill = if (focused) colors.onFocus.copy(alpha = 0.12f) else colors.onBackground.copy(alpha = 0.14f)
    val ink = if (focused) colors.onFocus else if (lit) colors.onBackground else colors.onSurfaceMuted
    MonoText(
        text = count.toString().westernDigits(),
        style = MonoThemeTokens.typography.meta.merge(TextStyle(fontFeatureSettings = "tnum")).control(),
        color = ink,
        maxLines = 1,
        modifier = modifier
            .background(fill, MonoThemeTokens.shapes.small)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
