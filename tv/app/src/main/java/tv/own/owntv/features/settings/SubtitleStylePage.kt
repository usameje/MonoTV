package tv.own.owntv.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.settings.SubtitleStyle
import tv.own.owntv.features.settings.page.SettingsStepper
import tv.own.owntv.player.alignment
import tv.own.owntv.player.textAlign
import androidx.compose.ui.res.stringResource
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.core.theme.AppFontFamily
import tv.own.owntv.ui.theme.asComposeFamily
import androidx.compose.runtime.setValue
import androidx.compose.foundation.rememberScrollState
import tv.own.owntv.ui.components.rememberDialogFocusRestore
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.components.mono.MonoConfirmDialog

/** Backdrop for both subtitle previews: a busy-ish frame, because a flat panel makes even a solid box look harmless. */
private val SUB_PREVIEW_BRUSH = androidx.compose.ui.graphics.Brush.linearGradient(
    listOf(Color(0xFF2E4A6B), Color(0xFF7A5C3E), Color(0xFF3B6B4A)),
)
internal val SUB_SIZES = listOf(0.8f to R.string.settings_subtitle_small, 1.0f to R.string.settings_subtitle_normal, 1.3f to R.string.settings_subtitle_large, 1.6f to R.string.settings_subtitle_extra_large)

private fun nearestSubSize(scale: Float) = SUB_SIZES.minByOrNull { kotlin.math.abs(it.first - scale) } ?: SUB_SIZES[1]

@Composable
private fun subSizeName(scale: Float): String = stringResource(
    SUB_SIZES.minByOrNull { kotlin.math.abs(it.first - scale) }?.second ?: R.string.settings_subtitle_normal,
)

/** The quick text-color presets offered above the full picker (label → "#RRGGBB"). */
internal val SUB_COLOR_PRESETS: List<Pair<Int, String>> = listOf(
    R.string.settings_subtitle_color_white to "#FFFFFF",
    R.string.settings_subtitle_color_yellow to "#FFEB3B",
    R.string.settings_subtitle_color_cyan to "#4FC3F7",
    R.string.settings_subtitle_color_green to "#8BC34A",
    R.string.settings_subtitle_color_grey to "#BDBDBD",
)

@Composable
private fun subOpacityLabel(pct: Int): String = when {
    !SubtitleStyle.hasOpacity(pct) -> stringResource(R.string.settings_subtitle_default)
    pct == SubtitleStyle.OPACITY_MIN -> stringResource(R.string.settings_subtitle_background_none)
    pct == SubtitleStyle.OPACITY_MAX -> stringResource(R.string.settings_subtitle_background_solid)
    else -> stringResource(R.string.common_percent, pct)
}

@Composable
private fun subColorLabel(hex: String): String = if (SubtitleStyle.hasColor(hex)) {
    hex.uppercase()
} else {
    stringResource(R.string.settings_subtitle_default)
}

@Composable
private fun subtitlePositionName(position: SubtitleStyle.Position): String = stringResource(
    when (position) {
        SubtitleStyle.Position.DEFAULT -> R.string.settings_subtitle_default
        SubtitleStyle.Position.TOP_LEFT -> R.string.player_mini_top_left
        SubtitleStyle.Position.TOP_CENTER -> R.string.player_mini_top_center
        SubtitleStyle.Position.TOP_RIGHT -> R.string.player_mini_top_right
        SubtitleStyle.Position.BOTTOM_LEFT -> R.string.player_mini_bottom_left
        SubtitleStyle.Position.BOTTOM_CENTER -> R.string.player_mini_bottom_center
        SubtitleStyle.Position.BOTTOM_RIGHT -> R.string.player_mini_bottom_right
    },
)

/**
 * Settings › Watching › Subtitle style as a Stage page: the custom look's
 * switch, then — while it is on — size, font, colour, position and background, with the
 * live preview at the top of the panel. Simple values open in the panel; the colour opens the Stage
 * colour popup. Every change writes through at once, as before.
 *
 * Two levels of opt-in, and both matter: while the switch is off none of these values reach a
 * renderer, so Live TV keeps the broadcaster's own (CEA-608/teletext) styling; each option then has
 */
@Composable
fun SubtitleStylePage(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: SettingsViewModel = koinViewModel()
    val enabled by vm.subtitleStyleEnabled.collectAsStateWithLifecycle()
    val scaleExo by vm.subtitleScaleExo.collectAsStateWithLifecycle()
    val font by vm.subtitleFont.collectAsStateWithLifecycle()
    val color by vm.subtitleColor.collectAsStateWithLifecycle()
    val position by vm.subtitlePosition.collectAsStateWithLifecycle()
    val bgOpacity by vm.subtitleBgOpacity.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<SubEdit?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    val resetFocus = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val dialogFocus = rememberDialogFocusRestore(editing != null || confirmReset, scrollState)
    val rowFocus = remember { SubEdit.entries.associateWith { FocusRequester() } }
    val open = { edit: SubEdit -> dialogFocus.value = rowFocus.getValue(edit); editing = edit }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    val sizes = SUB_SIZES.map { it.first.toString() to stringResource(it.second) }
    StageFullPage(
        parents = listOf(stringResource(R.string.settings_group_sound_subtitles)),
        title = stringResource(R.string.settings_subtitle_appearance),
        count = "",
        onBack = onBack,
        modifier = modifier,
        scroll = scrollState,
        // The point of every row is how the subtitle looks, so the preview stays at the top of the panel.
        panelTop = { Box(Modifier.padding(bottom = MonoThemeTokens.spacing.sm)) { SubtitlePreview(enabled = enabled, scale = scaleExo, font = font, color = color, position = position, bgOpacity = bgOpacity) } },
    ) {
        val custom = stringResource(R.string.settings_subtitle_customize)
        val customValue = SettingValue.Switch(enabled)
        StageSettingRow(
            icon = OwnTVIcon.SUBTITLE, title = custom, desc = stringResource(R.string.settings_subtitle_customize_off),
            value = customValue, onClick = { vm.setSubtitleStyleEnabled(!enabled) },
            help = settingHelp(null, custom, stringResource(R.string.settings_subtitle_customize_description), customValue, pinnable = false),
            modifier = Modifier.focusRequester(first),
        )
        if (enabled) {
            SubStyleRow(stringResource(R.string.settings_subtitle_size), stringResource(R.string.settings_subtitle_size_description),
                SettingValue.Choice(subSizeName(scaleExo)), sizes.map { it.second }, Modifier.focusRequester(rowFocus.getValue(SubEdit.SIZE))) { open(SubEdit.SIZE) }
            val fonts = listOf("" to stringResource(R.string.settings_subtitle_default)) + AppFontFamily.entries.map { it.name to subtitleFontFamilyLabel(it) }
            SubStyleRow(stringResource(R.string.settings_subtitle_font), stringResource(R.string.settings_choose_font),
                SettingValue.Choice(font?.let { subtitleFontFamilyLabel(it) } ?: stringResource(R.string.settings_subtitle_default)), fonts.map { it.second }, Modifier.focusRequester(rowFocus.getValue(SubEdit.FONT))) { open(SubEdit.FONT) }
            SubStyleRow(stringResource(R.string.settings_subtitle_color_short), stringResource(R.string.settings_subtitle_color_description),
                SettingValue.Opens(subColorLabel(color)), emptyList(), Modifier.focusRequester(rowFocus.getValue(SubEdit.COLOR))) { open(SubEdit.COLOR) }
            val positions = listOf(SubtitleStyle.Position.DEFAULT) + SubtitleStyle.Position.ANCHORS
            SubStyleRow(stringResource(R.string.settings_subtitle_position_short), stringResource(R.string.settings_subtitle_position_description),
                SettingValue.Choice(subtitlePositionName(position)), positions.map { subtitlePositionName(it) }, Modifier.focusRequester(rowFocus.getValue(SubEdit.POSITION))) { open(SubEdit.POSITION) }
            SubStyleRow(stringResource(R.string.settings_subtitle_background_transparency), stringResource(R.string.settings_subtitle_background_description),
                SettingValue.Stepper(subOpacityLabel(bgOpacity)), emptyList(), Modifier.focusRequester(rowFocus.getValue(SubEdit.BACKGROUND)), onStep = { d -> vm.setSubtitleBgOpacity(stepSubOpacity(bgOpacity, d)) }) { open(SubEdit.BACKGROUND) }
            SubtitleStyleResetRow(
                onReset = {
                    vm.setSubtitleScaleExo(SubtitleStyle.SCALE_DEFAULT)
                    vm.setSubtitleScaleMpv(SubtitleStyle.SCALE_DEFAULT)
                    vm.setSubtitleFont(null)
                    vm.setSubtitleColor(SubtitleStyle.COLOR_DEFAULT)
                    vm.setSubtitlePosition(SubtitleStyle.Position.DEFAULT)
                    vm.setSubtitleBgOpacity(SubtitleStyle.OPACITY_DEFAULT)
                },
                modifier = Modifier.focusRequester(resetFocus),
                onDialogOpenChange = { open ->
                    if (open) dialogFocus.value = resetFocus
                    confirmReset = open
                },
            )
        }

        val close = { editing = null }
        when (editing) {
            // One size for both engines; what each has stored stays until another one is chosen here.
            SubEdit.SIZE -> PickerDialog(
                title = stringResource(R.string.settings_subtitle_size),
                options = sizes,
                selected = nearestSubSize(scaleExo).first.toString(),
                onSelect = { v -> vm.setSubtitleScaleExo(v.toFloat()); vm.setSubtitleScaleMpv(v.toFloat()); close() },
                onDismiss = close,
            )
            SubEdit.FONT -> PickerDialog(
                title = stringResource(R.string.settings_subtitle_font),
                options = listOf("" to stringResource(R.string.settings_subtitle_default)) + AppFontFamily.entries.map { it.name to subtitleFontFamilyLabel(it) },
                selected = font?.name.orEmpty(),
                onSelect = { v -> vm.setSubtitleFont(AppFontFamily.entries.firstOrNull { it.name == v }); close() },
                onDismiss = close,
            )
            SubEdit.POSITION -> PickerDialog(
                title = stringResource(R.string.settings_subtitle_position),
                options = (listOf(SubtitleStyle.Position.DEFAULT) + SubtitleStyle.Position.ANCHORS).map { it.name to subtitlePositionName(it) },
                selected = position.name,
                onSelect = { v -> vm.setSubtitlePosition(SubtitleStyle.Position.valueOf(v)); close() },
                onDismiss = close,
            )
            SubEdit.BACKGROUND -> SettingsStepper(
                icon = OwnTVIcon.SUBTITLE,
                title = stringResource(R.string.settings_subtitle_background_transparency),
                line = stringResource(R.string.settings_subtitle_background_description),
                label = stringResource(R.string.settings_subtitle_background_transparency),
                value = subOpacityLabel(bgOpacity),
                onStep = { d -> vm.setSubtitleBgOpacity(stepSubOpacity(bgOpacity, d)) },
                onReset = { vm.setSubtitleBgOpacity(SubtitleStyle.OPACITY_DEFAULT) },
                onClose = close,
            )
            SubEdit.COLOR -> {
                val start = remember { color }
                val white = Color(SubtitleStyle.colorArgb("#FFFFFF"))
                MonoColorWindow(
                    title = stringResource(R.string.settings_subtitle_color),
                    // "Default" hands the colour back to the stream and the player.
                    presets = listOf(
                        ColorChoice(white, stringResource(R.string.settings_subtitle_default), chosen = !SubtitleStyle.hasColor(color)) {
                            vm.setSubtitleColor(SubtitleStyle.COLOR_DEFAULT)
                        },
                    ) + SUB_COLOR_PRESETS.map { (label, hex) ->
                        ColorChoice(Color(SubtitleStyle.colorArgb(hex)), stringResource(label), chosen = color.equals(hex, ignoreCase = true)) {
                            vm.setSubtitleColor(hex)
                        }
                    },
                    start = if (SubtitleStyle.hasColor(start)) Color(SubtitleStyle.colorArgb(start)) else white,
                    current = if (SubtitleStyle.hasColor(color)) Color(SubtitleStyle.colorArgb(color)) else white,
                    onLive = { vm.setSubtitleColor(it) },
                    onCancel = { vm.setSubtitleColor(start) },
                    onDone = { hex -> if (hex != null) vm.setSubtitleColor(hex) },
                    onDismiss = close,
                ) {
                    SubtitlePreview(enabled = true, scale = scaleExo, font = font, color = color, position = position, bgOpacity = bgOpacity, height = 90.dp)
                }
            }
            null -> Unit
        }
    }
}

/** Resets every subtitle style option after confirming; Cancel gets first focus. */
@Composable
internal fun SubtitleStyleResetRow(
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
    onDialogOpenChange: (Boolean) -> Unit = {},
) {
    var confirmReset by remember { mutableStateOf(false) }
    val setOpen = { open: Boolean -> confirmReset = open; onDialogOpenChange(open) }
    val reset = stringResource(R.string.settings_subtitle_reset_all)
    val desc = stringResource(R.string.settings_subtitle_reset_all_description)
    StageSettingRow(
        icon = OwnTVIcon.REFRESH,
        title = reset,
        desc = null,
        value = null,
        onClick = { setOpen(true) },
        modifier = modifier,
        help = SettingHelp(reset, desc, hints = settingHints(null, pinnable = false), okHint = R.string.common_reset),
    )
    if (confirmReset) {
        MonoConfirmDialog(
            icon = OwnTVIcon.REFRESH,
            title = stringResource(R.string.settings_subtitle_reset_all_confirm),
            body = desc,
            confirmLabel = stringResource(R.string.common_reset),
            onConfirm = { setOpen(false); onReset() },
            onCancel = { setOpen(false) },
            focusCancel = true,
        )
    }
}

/** A row of the subtitle page: its value on the right, its choices in the panel. */
@Composable
private fun SubStyleRow(title: String, line: String, value: SettingValue, choices: List<String>, modifier: Modifier = Modifier, onStep: ((Int) -> Unit)? = null, onClick: () -> Unit) {
    StageSettingRow(
        icon = OwnTVIcon.SUBTITLE, title = title, desc = line, value = value, onClick = onClick, modifier = modifier, onStep = onStep,
        help = settingHelp(null, title, line, value, choices, pinnable = false),
    )
}

/** ±10% on the background; from "Default" either way adopts the mid value first, so neither is a dead end. */
private fun stepSubOpacity(current: Int, d: Int): Int =
    if (!SubtitleStyle.hasOpacity(current)) SubtitleStyle.OPACITY_START
    else (current + d * SubtitleStyle.OPACITY_STEP).coerceIn(SubtitleStyle.OPACITY_MIN, SubtitleStyle.OPACITY_MAX)

/** What the subtitle page is editing in the panel or the colour popup. */
private enum class SubEdit { SIZE, FONT, COLOR, POSITION, BACKGROUND }

@Composable
private fun subtitleFontFamilyLabel(family: AppFontFamily): String = stringResource(
    when (family) {
        AppFontFamily.LORA -> R.string.settings_font_lora
        AppFontFamily.SYSTEM_SANS -> R.string.settings_font_system_sans
        AppFontFamily.MONOSPACE -> R.string.settings_font_monospace
        AppFontFamily.PLAYFAIR_DISPLAY -> R.string.settings_font_playfair_display
        AppFontFamily.DANCING_SCRIPT -> R.string.settings_font_dancing_script
        AppFontFamily.POPPINS -> R.string.settings_font_poppins
        AppFontFamily.PLUS_JAKARTA_SANS -> R.string.settings_font_plus_jakarta_sans
        AppFontFamily.READEX_PRO -> R.string.settings_font_readex_pro
        AppFontFamily.IBM_PLEX_SANS_ARABIC -> R.string.settings_font_ibm_plex_sans_arabic
    },
)

/**
 * A stand-in video frame with a sample subtitle drawn the way the renderers will draw it — same
 * color, background alpha, text scale and anchor. Anything on "Default" (or everything, while the
 * master toggle is off) falls back to the stock look.
 */
@Composable
private fun SubtitlePreview(
    enabled: Boolean,
    scale: Float,
    font: AppFontFamily? = null,
    color: String,
    position: SubtitleStyle.Position,
    bgOpacity: Int,
    height: androidx.compose.ui.unit.Dp = 120.dp,
) {
    val textColor = if (enabled && SubtitleStyle.hasColor(color)) Color(SubtitleStyle.colorArgb(color)) else Color.White
    val boxColor = if (enabled && SubtitleStyle.hasOpacity(bgOpacity)) {
        Color(SubtitleStyle.backgroundArgb(bgOpacity))
    } else {
        Color.Black.copy(alpha = 0.45f)
    }
    val anchor = if (enabled) position else SubtitleStyle.Position.DEFAULT
    val textScale = if (enabled) scale else SubtitleStyle.SCALE_DEFAULT
    val baseStyle = tv.own.owntv.ui.theme.stageText(29, 400)
    val fontSize = baseStyle.fontSize * textScale
    val tallLines = enabled && font?.needsTallLines == true
    val baseVertPad = 3.dp
    val extraVertPad = if (boxColor.alpha > 0f && textScale > 1f) baseVertPad * (textScale - 1f) else 0.dp
    val outerVertPad = (10.dp - extraVertPad).coerceAtLeast(0.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .background(SUB_PREVIEW_BRUSH),
        contentAlignment = anchor.alignment(),
    ) {
        BasicText(
            text = stringResource(R.string.settings_subtitle_preview_sample),
            overflow = androidx.compose.ui.text.style.TextOverflow.Visible,
            style = baseStyle.copy(
                color = textColor,
                fontSize = fontSize,
                lineHeight = if (tallLines) fontSize * 1.5f else baseStyle.lineHeight,
                lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                    alignment = androidx.compose.ui.text.style.LineHeightStyle.Alignment.Proportional,
                    trim = androidx.compose.ui.text.style.LineHeightStyle.Trim.Both,
                ),
                fontFamily = if (enabled && font != null) font.asComposeFamily() else baseStyle.fontFamily,
                textAlign = anchor.textAlign(),
                textDirection = androidx.compose.ui.text.style.TextDirection.Content,
            ),
            modifier = Modifier
                .padding(horizontal = 10.dp, vertical = outerVertPad)
                .background(boxColor, RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp, vertical = baseVertPad + extraVertPad),
        )
        if (!enabled) {
            MonoText(
                stringResource(R.string.settings_subtitle_preview_stock),
                style = MonoThemeTokens.typography.meta, color = MonoThemeTokens.colors.onSurfaceMuted,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
            )
        }
    }
}
