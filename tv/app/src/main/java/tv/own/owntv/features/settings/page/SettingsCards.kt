package tv.own.owntv.features.settings.page

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.core.health.ServiceState
import tv.own.owntv.features.library.onUpKey
import tv.own.owntv.features.settings.mono.MonoToggle
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.edgeScrollSpec
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.keyHint
import tv.own.owntv.ui.shared.components.MonoListRhythm
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.inPageDirection
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val ROW_INSET_H = 4.dp
private val ARROW_SIZE = 18.dp
private val FOOT_FADE = 56.dp
private val DOT = 8.dp

/**
 * The settings of one place: a card for each group of them under a small heading. The focus moves through all the
 * cards as through one list; Up from the first row goes to [onUp].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SettingsCards(
    cards: List<SettingsCard>,
    state: SettingsPageState,
    scroll: ScrollState,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    val first = cards.firstOrNull()?.rows?.firstOrNull()?.key
    // The heading over the first card comes back with its first row.
    LaunchedEffect(state.row == first) { if (state.row == first) scroll.animateScrollTo(0) }
    CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {
        Column(
            modifier.softFoot(scroll, MonoThemeTokens.colors.background).verticalScroll(scroll).padding(bottom = MonoListRhythm.ScreenEdge),
            verticalArrangement = Arrangement.spacedBy(MonoListRhythm.GroupGap),
        ) {
            cards.forEach { card ->
                Column(Modifier.fillMaxWidth()) {
                    if (card.title != null) SettingsCardHeading(card.title)
                    Column(Modifier.fillMaxWidth().clip(MonoThemeTokens.shapes.large).background(MonoThemeTokens.colors.surface)) {
                        card.rows.forEach { row ->
                            SettingsRowItem(
                                row,
                                Modifier
                                    .then(if (row.key == first) Modifier.onUpKey(onUp) else Modifier)
                                    .focusRequester(state.requester(row.key))
                                    .onFocusChanged { if (it.isFocused) state.row = row.key },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The small heading over a card. */
@Composable
internal fun SettingsCardHeading(text: String, modifier: Modifier = Modifier) = MonoText(
    text,
    style = MonoThemeTokens.typography.meta,
    color = MonoThemeTokens.colors.onSurfaceMuted,
    modifier = modifier.padding(start = MonoThemeTokens.spacing.lg, bottom = MonoListRhythm.HeadingToRows),
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)

/** A setting's line: its name over what it is set to, or its name and a toggle. White with the focus. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SettingsRowItem(
    row: SettingsRow,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    end: (@Composable (focused: Boolean) -> Unit)? = null,
    below: (@Composable (focused: Boolean) -> Unit)? = null,
    expanded: Boolean? = null,
) {
    val colors = MonoThemeTokens.colors
    val type = MonoThemeTokens.typography
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val toggle = row.on
    // Outer inset keeps rows touching for innerRow()/cardRuns while giving air between focused fields.
    Row(
        modifier
            .keyHint(MonoHint(row.okHint, row.holdHint))
            .fillMaxWidth()
            .padding(horizontal = ROW_INSET_H, vertical = MonoListRhythm.RowGap / 2)
            .heightIn(min = MonoListRhythm.RowMinHeight)
            .clip(MonoThemeTokens.shapes.medium)
            .background(if (focused) colors.focusFill else Color.Transparent)
            .semantics { if (toggle != null) { role = Role.Switch; toggleableState = ToggleableState(toggle) } }
            .alpha(if (enabled) 1f else 0.5f)
            .combinedClickable(interactionSource = interaction, indication = null, enabled = enabled, onLongClick = row.onHold, onClick = row.onClick)
            .padding(horizontal = spacing.lg - ROW_INSET_H, vertical = MonoListRhythm.RowPadding),
        horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        verticalAlignment = if (below == null) Alignment.CenterVertically else Alignment.Top, // an opened row keeps its badge beside the title
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MonoListRhythm.LineGap)) {
            MonoText(
                row.title.westernDigits().inPageDirection(),
                style = type.label,
                color = if (focused) colors.onFocus else colors.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!row.value.isNullOrBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                    if (row.status != null) StatusDot(row.status, focused)
                    MonoText(
                        row.value.westernDigits().inPageDirection(),
                        style = type.meta,
                        color = if (focused) colors.onFocusMuted else colors.onSurfaceMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (below != null) below(focused)
        }
        if (row.badge != null) SettingsBadgeView(row.badge, focused)
        end?.invoke(focused)
        if (toggle != null) MonoToggle(toggle, onFocusSurface = focused)
        if (expanded != null) RowArrow(expanded, focused)
    }
}

@Composable
private fun RowArrow(expanded: Boolean, focused: Boolean) {
    val colors = MonoThemeTokens.colors
    OwnTVIcon(
        if (expanded) OwnTVIcon.CHEVRON_UP else OwnTVIcon.CHEVRON_DOWN,
        if (focused) colors.onFocus else colors.onBackground,
        Modifier.size(ARROW_SIZE).testTag("row_arrow"),
    )
}

/** Red, green or grey; the words beside it say the same. */
@Composable
private fun StatusDot(status: ServiceState, focused: Boolean) {
    val colors = MonoThemeTokens.colors
    val scale = if (focused) colors.ratingScaleOnFocus else colors.ratingScale
    val color = when (status) {
        ServiceState.PROBLEM -> scale.poor
        ServiceState.WORKS -> scale.excellent
        ServiceState.NOT_SET_UP -> if (focused) colors.onFocusMuted else colors.onSurfaceMuted
    }
    Box(Modifier.size(DOT).background(color, CircleShape))
}

/** What goes on past either end of the list fades out; nothing does when the list ends there. */
internal fun Modifier.softFoot(scroll: ScrollState, color: Color): Modifier = drawWithContent {
    drawContent()
    if (scroll.maxValue == Int.MAX_VALUE) return@drawWithContent
    val fade = FOOT_FADE.toPx()
    val above = scroll.value.toFloat()
    if (above > 0f) {
        drawRect(
            Brush.verticalGradient(
                listOf(color.copy(alpha = (above / fade).coerceAtMost(1f)), color.copy(alpha = 0f)),
                startY = 0f,
                endY = fade,
            ),
            topLeft = Offset.Zero,
            size = Size(size.width, fade),
        )
    }
    val left = (scroll.maxValue - scroll.value).toFloat()
    if (left > 0f) {
        drawRect(
            Brush.verticalGradient(
                listOf(color.copy(alpha = 0f), color.copy(alpha = (left / fade).coerceAtMost(1f))),
                startY = size.height - fade,
                endY = size.height,
            ),
            topLeft = Offset(0f, size.height - fade),
            size = Size(size.width, fade),
        )
    }
}

/** Same soft fade at the bottom of a lazy list, only while more lies below. */
internal fun Modifier.softFoot(list: LazyListState, color: Color): Modifier = drawWithContent {
    drawContent()
    if (!list.canScrollForward) return@drawWithContent
    val info = list.layoutInfo
    val last = info.visibleItemsInfo.lastOrNull() ?: return@drawWithContent
    val fade = FOOT_FADE.toPx()
    val left = if (last.index < info.totalItemsCount - 1) fade
        else (last.offset + last.size + info.afterContentPadding - info.viewportEndOffset).toFloat()
    if (left <= 0f) return@drawWithContent
    drawRect(
        Brush.verticalGradient(
            listOf(color.copy(alpha = 0f), color.copy(alpha = (left / fade).coerceAtMost(1f))),
            startY = size.height - fade,
            endY = size.height,
        ),
        topLeft = Offset(0f, size.height - fade),
        size = Size(size.width, fade),
    )
}
