package tv.own.owntv.ui.components.mono.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.shared.components.MonoSidePanelSection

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

/**
 * Subtitle style, over the playing video: size, background, text colour and position, one scrolling
 * list as every side panel. It reads and writes the app's ONE stored subtitle look (the same values as
 * Settings → Subtitle appearance, drawn by the same renderer), so a trailer and a film always match.
 * Each choice applies at once and turns the look's master switch on (without it nothing would show).
 */
@Composable
internal fun SubtitleStylePanel(onBack: () -> Unit) {
    val settings = koinInject<SettingsRepository>()
    val scope = rememberCoroutineScope()
    val scale by settings.subtitleScaleExo.collectAsStateWithLifecycle(initialValue = SubtitleStyle.SCALE_DEFAULT)
    val opacity by settings.subtitleBgOpacity.collectAsStateWithLifecycle(initialValue = SubtitleStyle.OPACITY_DEFAULT)
    val color by settings.subtitleColor.collectAsStateWithLifecycle(initialValue = SubtitleStyle.COLOR_DEFAULT)
    val position by settings.subtitlePosition.collectAsStateWithLifecycle(initialValue = SubtitleStyle.Position.DEFAULT)
    val styleOn by settings.subtitleStyleEnabled.collectAsStateWithLifecycle(initialValue = false)
    val apply: (suspend () -> Unit) -> Unit = { write ->
        scope.launch {
            write()
            settings.setSubtitleStyleEnabled(true)
        }
    }
    val first = remember { FocusRequester() }
    MonoSidePanelHost(title = stringResource(R.string.player_subtitle_style), onBack = onBack, initialFocus = first) {
        val size = nearestSubtitleSize(if (styleOn) scale else SubtitleStyle.SCALE_DEFAULT)
        MonoSidePanelSection(stringResource(R.string.player_subtitle_style_size))
        SUB_SIZES.forEachIndexed { i, (value, label) ->
            MonoSidePanelItem(
                text = stringResource(label), checked = value == size,
                onClick = { apply { settings.setSubtitleScaleExo(value) } },
                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
            )
        }
        val background = subtitleBackgroundStep(opacity).takeIf { styleOn }
        MonoSidePanelSection(stringResource(R.string.player_subtitle_style_background))
        SUBTITLE_BACKGROUNDS.forEach { (value, label) ->
            MonoSidePanelItem(
                text = stringResource(label), checked = value == background,
                onClick = { apply { settings.setSubtitleBgOpacity(value) } },
            )
        }
        val shownColor = if (styleOn) color else SubtitleStyle.COLOR_DEFAULT
        MonoSidePanelSection(stringResource(R.string.settings_subtitle_color_short))
        MonoSidePanelItem(
            text = stringResource(R.string.settings_subtitle_default), checked = shownColor == SubtitleStyle.COLOR_DEFAULT,
            onClick = { apply { settings.setSubtitleColor(SubtitleStyle.COLOR_DEFAULT) } },
        )
        // Settings' own colour presets ([SUB_COLOR_PRESETS]), so both pickers offer the same colours.
        SUB_COLOR_PRESETS.forEach { (label, hex) ->
            MonoSidePanelItem(
                text = stringResource(label), checked = hex.equals(shownColor, ignoreCase = true),
                onClick = { apply { settings.setSubtitleColor(hex) } },
            )
        }
        val shownPosition = if (styleOn) position else SubtitleStyle.Position.DEFAULT
        MonoSidePanelSection(stringResource(R.string.settings_subtitle_position_short))
        PositionRow(R.string.settings_subtitle_default, shownPosition == SubtitleStyle.Position.DEFAULT) {
            apply { settings.setSubtitlePosition(SubtitleStyle.Position.DEFAULT) }
        }
        PositionRow(R.string.player_subtitle_position_bottom, shownPosition != SubtitleStyle.Position.DEFAULT && !shownPosition.isTop) {
            apply { settings.setSubtitlePosition(SubtitleStyle.Position.BOTTOM_CENTER) }
        }
        PositionRow(R.string.player_subtitle_position_top, shownPosition.isTop) {
            apply { settings.setSubtitlePosition(SubtitleStyle.Position.TOP_CENTER) }
        }
    }
}

@Composable
private fun PositionRow(label: Int, checked: Boolean, onClick: () -> Unit) {
    MonoSidePanelItem(text = stringResource(label), checked = checked, onClick = onClick)
}
