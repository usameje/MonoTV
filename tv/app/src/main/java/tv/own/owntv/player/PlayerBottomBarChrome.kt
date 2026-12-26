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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.res.stringResource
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
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SubtitleStyle
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.components.MonoCheckMark
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.LocalUiFontScaleFactor
import tv.own.owntv.ui.theme.asComposeFamily

internal val BOTTOM_BAR_SCRIM = Brush.verticalGradient(
    0.0f to Color.Transparent,
    0.35f to PlayerCinemaColors.ScrimMid,
    1.0f to PlayerCinemaColors.ScrimDeep,
)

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
 * Prime-style labeled selector pill inside the Subtitles / Audio bottom bars.
 * Crisp white fill + dark ink (`#0E1015`) on focus; neutral dark charcoal + hairline border unfocused.
 */
@Composable
internal fun BottomBarSelectorPill(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: OwnTVIcon? = null,
    expanded: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = MonoThemeTokens.shapes.medium
    val bg = when {
        focused -> PlayerCinemaColors.FocusFill
        expanded -> PlayerCinemaColors.SurfaceVariant
        else -> PlayerCinemaColors.PanelSurface
    }
    val border = if (focused) PlayerCinemaColors.FocusFill else PlayerCinemaColors.PanelBorder
    val titleInk = if (focused) PlayerCinemaColors.OnFocusMuted else PlayerCinemaColors.InkMuted
    val valueInk = if (focused) PlayerCinemaColors.OnFocus else PlayerCinemaColors.Ink

    Row(
        modifier = modifier
            .heightIn(min = 56.dp)
            .widthIn(min = 132.dp, max = 230.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) {
            OwnTVIcon(icon, tint = valueInk, modifier = Modifier.size(18.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MonoText(
                text = label,
                style = MonoThemeTokens.typography.meta,
                color = titleInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
            )
            MonoText(
                text = value,
                style = MonoThemeTokens.typography.button.copy(
                    fontWeight = if (focused) FontWeight.Bold else FontWeight.SemiBold,
                ),
                color = valueInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
            )
        }
    }
}

/**
 * Compact near-opaque charcoal upward popover anchored above a bottom-bar selector pill.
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
    LaunchedEffect(Unit) {
        repeat(6) {
            withFrameNanos { }
            if (runCatching { initialFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            delay(30)
        }
    }
    val shape = MonoThemeTokens.shapes.large
    Column(
        modifier = modifier
            .widthIn(min = 280.dp, max = 380.dp)
            .heightIn(max = 310.dp)
            .clip(shape)
            .background(PlayerCinemaColors.PanelSurface)
            .border(1.dp, PlayerCinemaColors.PanelBorder, shape)
            .padding(14.dp)
            .trapAllFocusExit()
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MonoText(
            text = title,
            style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.SemiBold),
            color = PlayerCinemaColors.InkMuted,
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

/** Single selectable row inside [UpwardTrackPopover] with crisp white focus fill + dark ink. */
@Composable
internal fun PopoverOptionRow(
    text: String,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ink = if (focused) PlayerCinemaColors.OnFocus else PlayerCinemaColors.Ink
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp)
            .clip(MonoThemeTokens.shapes.medium)
            .background(if (focused) PlayerCinemaColors.FocusFill else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MonoText(
            text = text,
            style = MonoThemeTokens.typography.label.copy(
                fontWeight = if (focused || checked) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            modifier = Modifier.weight(1f),
        )
        if (checked) {
            MonoCheckMark(tint = ink, modifier = Modifier.size(18.dp))
        }
    }
}
