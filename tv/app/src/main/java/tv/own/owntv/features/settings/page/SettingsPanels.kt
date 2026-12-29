package tv.own.owntv.features.settings.page

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.mono.MonoSideList
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.mono.MonoStepRow
import tv.own.owntv.ui.components.mono.MonoSwitchRow
import tv.own.owntv.ui.components.mono.SideListRow
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val LIST_WIDTH = 400.dp
private val LIST_START = 24.dp
private val LIST_TOP = 28.dp
private val LIST_TEXT_WIDTH = 300.dp

/** One value a setting can take, and a few words about it. */
internal data class SettingsChoice<T>(val value: T, val label: String, val line: String? = null)

/** A setting's few values in the panel at the end side, a check on the one in use. OK takes one and closes. */
@Composable
internal fun <T> SettingsChoices(
    icon: OwnTVIcon,
    title: String,
    line: String?,
    choices: List<SettingsChoice<T>>,
    chosen: T?,
    onChoose: (T) -> Unit,
    onClose: () -> Unit,
    /** Where another panel follows, the choice does not close this one's place. */
    closes: Boolean = true,
    leading: (@Composable (value: T, tint: Color, focused: Boolean) -> Unit)? = null,
) {
    val first = remember { FocusRequester() }
    MonoSidePanelHost(title = title, onBack = onClose, icon = icon, line = line, initialFocus = first) {
        SettingsChoiceRows(choices, chosen, first, leading) {
            onChoose(it)
            if (closes) onClose()
        }
    }
}

/** The rows of [SettingsChoices], for a panel that shows something else first. */
@Composable
internal fun <T> SettingsChoiceRows(
    choices: List<SettingsChoice<T>>,
    chosen: T?,
    first: FocusRequester,
    leading: (@Composable (value: T, tint: Color, focused: Boolean) -> Unit)? = null,
    onChoose: (T) -> Unit,
) {
    val at = choices.indexOfFirst { it.value == chosen }.coerceAtLeast(0)
    choices.forEachIndexed { index, choice ->
        MonoSidePanelItem(
            text = choice.label,
            subtitle = choice.line,
            checked = choice.value == chosen,
            onClick = { onChoose(choice.value) },
            wrapText = true,
            modifier = if (index == at) Modifier.focusRequester(first) else Modifier,
            leadingContent = leading?.let { draw -> { tint, focused -> draw(choice.value, tint, focused) } },
        )
    }
}

/** One part of a setting that is switched by itself. */
internal data class SettingsSwitch(val label: String, val on: Boolean, val toggle: () -> Unit)

/** A setting made of a few toggles; it stays open until Back. */
@Composable
internal fun SettingsSwitches(icon: OwnTVIcon, title: String, line: String?, switches: List<SettingsSwitch>, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    MonoSidePanelHost(title = title, onBack = onClose, icon = icon, line = line, initialFocus = first) {
        switches.forEachIndexed { index, item ->
            MonoSwitchRow(
                text = item.label,
                on = item.on,
                onToggle = item.toggle,
                modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
            )
        }
    }
}

/** A setting that is a number: the keys to the sides change it at once, and a second row puts it back. */
@Composable
internal fun SettingsStepper(
    icon: OwnTVIcon,
    title: String,
    line: String?,
    label: String,
    value: String,
    onStep: (Int) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
) {
    val first = remember { FocusRequester() }
    MonoSidePanelHost(title = title, onBack = onClose, icon = icon, line = line, initialFocus = first) {
        MonoStepRow(icon, label, value, onStep = { direction, _ -> onStep(direction) }, modifier = Modifier.focusRequester(first), onClick = onClose)
        MonoSidePanelItem(text = stringResource(R.string.settings_reset), onClick = onReset, icon = OwnTVIcon.REFRESH)
    }
}

/**
 * A setting with many values, in the player's own channel list: it has the screen for itself, the row with the focus
 * grows and says a second name, and what the setting does stands at the end side.
 */
@Composable
internal fun <T : Any> SettingsLongList(
    icon: OwnTVIcon,
    title: String,
    help: String,
    choices: List<SettingsChoice<T>>,
    chosen: T,
    onChoose: (T) -> Unit,
    onClose: () -> Unit,
) {
    val entry = remember { choices.indexOfFirst { it.value == chosen }.coerceAtLeast(0) }
    val current = stringResource(R.string.settings_page_current)
    OwnTVPopup(onDismissRequest = onClose, stageLayout = true, stageScaled = false) {
        Row(
            Modifier.fillMaxSize().background(MonoThemeTokens.colors.background),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            MonoSideList(
                title = CategoryLabel(title),
                subtitle = null,
                keys = choices.map { it.value },
                entryIndex = entry,
                row = { index ->
                    val choice = choices[index]
                    val inUse = choice.value == chosen
                    SideListRow(
                        name = CategoryLabel(choice.label),
                        line = if (inUse) current else choice.line,
                        chosen = inUse,
                        checked = inUse,
                    )
                },
                onClick = { index ->
                    onChoose(choices[index].value)
                    onClose()
                },
                modifier = Modifier.padding(start = LIST_START, top = LIST_TOP).width(LIST_WIDTH).fillMaxHeight(),
            )
            Box(
                Modifier.padding(end = MonoThemeTokens.spacing.tvSafeHorizontal).width(LIST_TEXT_WIDTH).fillMaxHeight(),
                contentAlignment = Alignment.CenterStart,
            ) { SettingsExplanation(icon, title, help) }
        }
    }
}
