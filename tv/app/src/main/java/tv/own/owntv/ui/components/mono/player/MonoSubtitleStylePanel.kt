package tv.own.owntv.ui.components.mono.player

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SubtitleStyle
import tv.own.owntv.features.settings.SUB_COLOR_PRESETS
import tv.own.owntv.features.settings.SUB_SIZES
import tv.own.owntv.player.subtitleStyleOverlayMonoColors
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.shared.theme.LocalMonoColors
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The three backgrounds the player offers, as Settings' transparency values: no box, a see-through box, a solid one. */
internal val SUBTITLE_BACKGROUNDS = listOf(
    SubtitleStyle.OPACITY_MIN to R.string.settings_subtitle_background_none,
    50 to R.string.player_subtitle_background_translucent,
    SubtitleStyle.OPACITY_MAX to R.string.player_subtitle_background_solid_box,
)

/** The size step Settings shows for a stored scale (Settings' own steps, [SUB_SIZES]). */
internal fun nearestSubtitleSize(scale: Float): Float =
    SUB_SIZES.minByOrNull { kotlin.math.abs(it.first - scale) }?.first ?: SubtitleStyle.SCALE_DEFAULT

/** Which of the three backgrounds a stored transparency reads as; null for Default (the renderer's own). */
internal fun subtitleBackgroundStep(opacity: Int): Int? = when {
    !SubtitleStyle.hasOpacity(opacity) -> null
    opacity < 25 -> SubtitleStyle.OPACITY_MIN
    opacity < 75 -> 50
    else -> SubtitleStyle.OPACITY_MAX
}

/** The four settings of the subtitle look, each a row of the style panel and a panel of its own. */
internal enum class SubtitleSetting(@StringRes val title: Int) {
    SIZE(R.string.player_subtitle_style_size),
    BACKGROUND(R.string.player_subtitle_style_background),
    COLOUR(R.string.settings_subtitle_color_short),
    POSITION(R.string.settings_subtitle_position_short),
}

/** The stored look as the panels show it: with the master switch off, every setting reads as its default. */
internal data class SubtitleLook(
    val size: Float = SubtitleStyle.SCALE_DEFAULT,
    val background: Int? = null,
    val color: String = SubtitleStyle.COLOR_DEFAULT,
    val position: SubtitleStyle.Position = SubtitleStyle.Position.DEFAULT,
)

/** One choice of a setting: its name, whether the look has it, and how it is stored. */
internal class SubtitleOption(@StringRes val label: Int, val checked: Boolean, val write: suspend SettingsRepository.() -> Unit)

/** The choices of [setting], the look's own one checked. */
internal fun SubtitleLook.options(setting: SubtitleSetting): List<SubtitleOption> = when (setting) {
    SubtitleSetting.SIZE -> SUB_SIZES.map { (value, label) ->
        SubtitleOption(label, value == nearestSubtitleSize(size)) { setSubtitleScaleExo(value) }
    }
    SubtitleSetting.BACKGROUND ->
        listOf(SubtitleOption(R.string.settings_subtitle_default, background == null) { setSubtitleBgOpacity(SubtitleStyle.OPACITY_DEFAULT) }) +
            SUBTITLE_BACKGROUNDS.map { (value, label) -> SubtitleOption(label, value == background) { setSubtitleBgOpacity(value) } }
    SubtitleSetting.COLOUR ->
        listOf(SubtitleOption(R.string.settings_subtitle_default, color.isBlank()) { setSubtitleColor(SubtitleStyle.COLOR_DEFAULT) }) +
            SUB_COLOR_PRESETS.map { (label, hex) -> SubtitleOption(label, hex.equals(color, ignoreCase = true)) { setSubtitleColor(hex) } }
    SubtitleSetting.POSITION -> listOf(
        SubtitleOption(R.string.settings_subtitle_default, position == SubtitleStyle.Position.DEFAULT) {
            setSubtitlePosition(SubtitleStyle.Position.DEFAULT)
        },
        SubtitleOption(R.string.player_subtitle_position_bottom, position != SubtitleStyle.Position.DEFAULT && !position.isTop) {
            setSubtitlePosition(SubtitleStyle.Position.BOTTOM_CENTER)
        },
        SubtitleOption(R.string.player_subtitle_position_top, position.isTop) { setSubtitlePosition(SubtitleStyle.Position.TOP_CENTER) },
    )
}

/** What the setting's row shows as its value: the checked choice, else Default. */
@StringRes
internal fun SubtitleLook.valueLabel(setting: SubtitleSetting): Int =
    options(setting).firstOrNull { it.checked }?.label ?: R.string.settings_subtitle_default

/**
 * Subtitle style, over the playing video: one row per setting with its current value ("Size · Normal");
 * OK opens that setting's own panel, Back comes back here with its row focused. It reads and writes the
 * app's ONE stored subtitle look (the same values as Settings → Subtitle appearance, drawn by the same
 * renderer), so a trailer and a film always match. Each choice applies at once and turns the look's
 * master switch on (without it nothing would show).
 */
@Composable
internal fun SubtitleStylePanel(
    onBack: () -> Unit,
    preview: (@Composable BoxScope.() -> Unit)? = null,
) {
    val settings = koinInject<SettingsRepository>()
    val scope = rememberCoroutineScope()
    val look = rememberSubtitleLook(settings)
    var open by remember { mutableStateOf<SubtitleSetting?>(null) }
    var last by remember { mutableStateOf(SubtitleSetting.SIZE) }
    val setting = open
    val overlayColors = subtitleStyleOverlayMonoColors(MonoThemeTokens.colors)
    CompositionLocalProvider(LocalMonoColors provides overlayColors) {
        if (setting == null) {
            SubtitleSettingsList(look, focusOn = last, onOpen = { last = it; open = it }, onBack = onBack, preview = preview)
        } else {
            SubtitleOptionsPanel(
                setting, look.options(setting),
                onPick = { option ->
                    scope.launch {
                        option.write(settings)
                        settings.setSubtitleStyleEnabled(true)
                    }
                },
                onBack = {
                    val step = playerBackStep(PlayerPanel.SUBTITLE_STYLE, styleSettingOpen = true, controlsVisible = true)
                    if (step == PlayerBackStep.ToStyleList) open = null
                },
                preview = preview,
            )
        }
    }
}

@Composable
internal fun rememberSubtitleLook(settings: SettingsRepository): SubtitleLook {
    val styleOn by settings.subtitleStyleEnabled.collectAsStateWithLifecycle(initialValue = false)
    val scale by settings.subtitleScaleExo.collectAsStateWithLifecycle(initialValue = SubtitleStyle.SCALE_DEFAULT)
    val opacity by settings.subtitleBgOpacity.collectAsStateWithLifecycle(initialValue = SubtitleStyle.OPACITY_DEFAULT)
    val color by settings.subtitleColor.collectAsStateWithLifecycle(initialValue = SubtitleStyle.COLOR_DEFAULT)
    val position by settings.subtitlePosition.collectAsStateWithLifecycle(initialValue = SubtitleStyle.Position.DEFAULT)
    return if (styleOn) SubtitleLook(scale, subtitleBackgroundStep(opacity), color, position) else SubtitleLook()
}

/** The style panel: one row per setting, its value at the end; [focusOn] takes the focus. */
@Composable
private fun SubtitleSettingsList(
    look: SubtitleLook,
    focusOn: SubtitleSetting,
    onOpen: (SubtitleSetting) -> Unit,
    onBack: () -> Unit,
    preview: (@Composable BoxScope.() -> Unit)?,
) {
    val first = remember { FocusRequester() }
    MonoSidePanelHost(
        title = stringResource(R.string.player_subtitle_style),
        onBack = onBack,
        initialFocus = first,
        overlay = preview,
    ) {
        SubtitleSetting.entries.forEach { setting ->
            MonoSidePanelItem(
                text = stringResource(setting.title),
                value = stringResource(look.valueLabel(setting)),
                onClick = { onOpen(setting) },
                modifier = if (setting == focusOn) Modifier.focusRequester(first) else Modifier,
            )
        }
    }
}

/** One setting's choices, the current one checked and focused first; a choice applies and the panel stays. */
@Composable
private fun SubtitleOptionsPanel(
    setting: SubtitleSetting,
    options: List<SubtitleOption>,
    onPick: (SubtitleOption) -> Unit,
    onBack: () -> Unit,
    preview: (@Composable BoxScope.() -> Unit)?,
) {
    val first = remember { FocusRequester() }
    val focusIndex = remember { options.indexOfFirst { it.checked }.coerceAtLeast(0) }
    MonoSidePanelHost(
        title = stringResource(setting.title),
        onBack = onBack,
        initialFocus = first,
        overlay = preview,
    ) {
        options.forEachIndexed { i, option ->
            MonoSidePanelItem(
                text = stringResource(option.label),
                checked = option.checked,
                onClick = { onPick(option) },
                modifier = if (i == focusIndex) Modifier.focusRequester(first) else Modifier,
            )
        }
    }
}
