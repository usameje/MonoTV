package tv.own.owntv.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SubtitleStyle
import tv.own.owntv.features.settings.mono.MonoToggle
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.components.MonoCheckMark
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.LocalUiFontScaleFactor
import tv.own.owntv.ui.theme.asComposeFamily

/**
 * Centered live subtitle preview rendered over the video using the user's active subtitle
 * appearance settings so changes to size, color, font, or background preview immediately.
 */
@Composable
internal fun LiveSubtitlePreview(
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!enabled) return
    val settings = koinInject<SettingsRepository>()
    val styleOn by settings.subtitleStyleEnabled.collectAsStateWithLifecycle(initialValue = false)
    val scale by settings.subtitleScaleExo.collectAsStateWithLifecycle(initialValue = SubtitleStyle.SCALE_DEFAULT)
    val font by settings.subtitleFont.collectAsStateWithLifecycle(initialValue = null)
    val colorHex by settings.subtitleColor.collectAsStateWithLifecycle(initialValue = SubtitleStyle.COLOR_DEFAULT)
    val bgOpacity by settings.subtitleBgOpacity.collectAsStateWithLifecycle(initialValue = SubtitleStyle.OPACITY_DEFAULT)

    val textScale = if (styleOn) scale else SubtitleStyle.SCALE_DEFAULT
    val textColor = if (styleOn && SubtitleStyle.hasColor(colorHex)) Color(SubtitleStyle.colorArgb(colorHex)) else Color.White
    val boxColor = if (styleOn && SubtitleStyle.hasOpacity(bgOpacity)) {
        Color(SubtitleStyle.backgroundArgb(bgOpacity))
    } else {
        Color.Black.copy(alpha = 0.55f)
    }
    val line = stringResource(R.string.player_subtitle_preview_sample)
    val uiFontComp = 1f / LocalUiFontScaleFactor.current
    val fontSizeSp = 24f * textScale * uiFontComp
    val lineHeightSp = (if (styleOn && font?.needsTallLines == true) fontSizeSp * 1.5f else 30f * textScale * uiFontComp)

    Box(
        modifier = modifier
            .widthIn(max = 860.dp)
            .background(boxColor, RoundedCornerShape(8.dp))
            .padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = line,
            style = TextStyle(
                color = textColor,
                fontSize = fontSizeSp.sp,
                lineHeight = lineHeightSp.sp,
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Proportional,
                    trim = LineHeightStyle.Trim.Both,
                ),
                fontFamily = if (styleOn) font?.asComposeFamily() ?: FontFamily.SansSerif else FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                shadow = Shadow(color = Color.Black, offset = Offset(0f, 2f), blurRadius = 6f),
                textAlign = TextAlign.Center,
                textDirection = if (isRtlSubtitle(line)) TextDirection.Rtl else TextDirection.Ltr,
            ),
        )
    }
}

/**
 * Labeled selector pill of a [PlayerPillPanel].
 * Uses the shared borderless [PlayerHudPalette.hudControlSurface] unfocused; switches to
 * `focusFill` with crisp dark `onFocus` ink on both label, value, and icon when focused.
 */
@Composable
internal fun BottomBarSelectorPill(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: OwnTVIcon? = null,
    iconFilled: Boolean = false,
    expanded: Boolean = false,
) {
    val palette = PlayerHudTheme.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = MonoThemeTokens.shapes.medium
    val bg = when {
        focused -> palette.focusFill
        expanded -> palette.hudControlSurfaceActive
        else -> palette.hudControlSurface
    }
    val titleInk = if (focused) palette.onFocus else palette.inkSubtle
    val valueInk = if (focused) palette.onFocus else palette.ink

    Row(
        modifier = modifier
            .heightIn(min = 56.dp)
            .widthIn(min = 132.dp, max = 230.dp)
            .clip(shape)
            .background(bg)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) {
            OwnTVIcon(icon, tint = valueInk, filled = iconFilled, modifier = Modifier.size(18.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MonoText(
                text = label,
                style = MonoThemeTokens.typography.meta,
                color = titleInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            MonoText(
                text = value,
                style = MonoThemeTokens.typography.button.copy(
                    fontWeight = if (focused) FontWeight.Bold else FontWeight.SemiBold,
                ),
                color = valueInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Compact translucent theme-tinted upward popover anchored above a bottom-bar selector pill.
 */
@Composable
internal fun UpwardTrackPopover(
    title: String,
    initialFocus: FocusRequester,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler { onDismiss() }
    LaunchedEffect(Unit) { initialFocus.requestWhenReady() }
    val palette = PlayerHudTheme.palette
    val shape = MonoThemeTokens.shapes.large
    Column(
        modifier = modifier
            .widthIn(min = 280.dp, max = 420.dp)
            .heightIn(max = 310.dp)
            .clip(shape)
            .background(palette.panelSurface)
            .border(1.dp, palette.panelBorder, shape)
            .padding(14.dp)
            .trapAllFocusExit()
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MonoText(
            text = title,
            style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.SemiBold),
            color = palette.inkMuted,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content,
        )
    }
}

/**
 * Single selectable row inside [UpwardTrackPopover] with active theme focus fill + ink. [line] is a second, quieter
 * line under the name and [value] stands at the row's end.
 */
@Composable
internal fun PopoverOptionRow(
    text: String,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    line: String? = null,
    value: String? = null,
    icon: OwnTVIcon? = null,
    /** A row that is switched in place: its toggle, on or off. */
    on: Boolean? = null,
) {
    val palette = PlayerHudTheme.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ink = if (focused) palette.onFocus else palette.ink
    Row(
        modifier = modifier
            .then(if (on == null) Modifier else Modifier.semantics { toggleableState = if (on) ToggleableState.On else ToggleableState.Off })
            .fillMaxWidth()
            .heightIn(min = 42.dp)
            .clip(MonoThemeTokens.shapes.medium)
            .background(if (focused) palette.focusFill else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) OwnTVIcon(icon, tint = ink, modifier = Modifier.size(18.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MonoText(
                text = text,
                style = MonoThemeTokens.typography.label.copy(
                    fontWeight = if (focused || checked) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (line != null) PopoverQuietText(line, focused)
        }
        if (value != null) PopoverQuietText(value, focused)
        if (on != null) MonoToggle(on, onFocusSurface = focused)
        if (checked) {
            MonoCheckMark(tint = ink, modifier = Modifier.size(18.dp))
        }
    }
}

/** The quieter text of a popover row: its second line, its value, a note. */
@Composable
internal fun PopoverQuietText(text: String, focused: Boolean, maxLines: Int = 1) {
    val palette = PlayerHudTheme.palette
    MonoText(
        text = text,
        style = MonoThemeTokens.typography.meta,
        color = if (focused) palette.onFocus else palette.inkMuted,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The delay after one press of [step], or the same delay at the end of the range. */
internal fun steppedDelay(currentMs: Int, step: Int, maxMs: Int): Int =
    (currentMs + step).takeIf { it in -maxMs..maxMs } ?: currentMs

/**
 * A delay to set while watching: Left takes a step off, Right adds one, OK goes back to zero. Minus is on the left
 * in every language, as the arrow keys are.
 */
@Composable
internal fun PopoverStepperRow(
    text: String,
    value: String,
    onStep: (forward: Boolean) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = PlayerHudTheme.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ink = if (focused) palette.onFocus else palette.ink
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(MonoThemeTokens.shapes.medium)
            .background(if (focused) palette.focusFill else Color.Transparent)
            .onPreviewKeyEvent { e ->
                val forward = when (e.key) {
                    Key.DirectionLeft -> false
                    Key.DirectionRight -> true
                    else -> return@onPreviewKeyEvent false
                }
                if (e.type == KeyEventType.KeyDown) onStep(forward)
                true
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onReset)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        MonoText(
            text = text,
            style = MonoThemeTokens.typography.label.copy(fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium),
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        PlayerLtr {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OwnTVIcon(OwnTVIcon.CHEVRON_LEFT, tint = ink, modifier = Modifier.size(14.dp))
                MonoText(
                    text = value,
                    style = MonoThemeTokens.typography.label.copy(fontWeight = FontWeight.SemiBold),
                    color = ink,
                    maxLines = 1,
                )
                OwnTVIcon(OwnTVIcon.CHEVRON, tint = ink, modifier = Modifier.size(14.dp))
            }
        }
    }
}
