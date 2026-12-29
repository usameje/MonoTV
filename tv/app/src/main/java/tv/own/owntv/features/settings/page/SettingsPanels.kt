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
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.core.metadata.MetadataConfig
import tv.own.owntv.features.library.rememberLibraryTop
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.mono.MonoSideList
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.mono.MonoStepRow
import tv.own.owntv.ui.components.mono.MonoSwitchRow
import tv.own.owntv.ui.components.mono.SideListRow
import tv.own.owntv.ui.components.mono.searchWindow
import tv.own.owntv.ui.shared.components.MonoListRhythm
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import java.text.Collator
import java.util.Locale

private val LIST_WIDTH = 400.dp

/** One value a setting can take, and a few words about it. */
internal data class SettingsChoice<T>(val value: T, val label: String, val line: String? = null)

/** A setting's few values, a check on the one in use. OK takes one and closes. */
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
    MonoSidePanelHost(title = title.westernDigits(), onBack = onClose, icon = icon, line = line?.westernDigits(), initialFocus = first) {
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
            text = choice.label.westernDigits(),
            subtitle = choice.line?.westernDigits(),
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
    MonoSidePanelHost(title = title.westernDigits(), onBack = onClose, icon = icon, line = line?.westernDigits(), initialFocus = first) {
        switches.forEachIndexed { index, item ->
            MonoSwitchRow(
                text = item.label.westernDigits(),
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
    MonoSidePanelHost(title = title.westernDigits(), onBack = onClose, icon = icon, line = line?.westernDigits(), initialFocus = first) {
        MonoStepRow(icon, label.westernDigits(), value.westernDigits(), onStep = { direction, _ -> onStep(direction) }, modifier = Modifier.focusRequester(first), onClick = onClose)
        MonoSidePanelItem(text = stringResource(R.string.settings_reset), onClick = onReset, icon = OwnTVIcon.REFRESH)
    }
}

/** Sorts TMDB info-language choices by shown name in [locale], keeping the pinned entries first. */
private fun <T> orderChoices(choices: List<SettingsChoice<T>>, locale: Locale): List<SettingsChoice<T>> {
    if (choices.none { it.value == MetadataConfig.LANGUAGE_AUTO }) return choices
    val pinned = choices.takeWhile { it.value == "" || it.value == MetadataConfig.LANGUAGE_AUTO }
    val collator = Collator.getInstance(locale)
    return pinned + choices.drop(pinned.size).sortedWith(compareBy(collator) { it.label })
}

/** What a [SettingsLongList] is searched for: the caller fits the choices to the words [onQuery] got, and says in [nothing] that none fit. */
internal data class SettingsListSearch(val query: String, val nothing: String, val onQuery: (String) -> Unit)

private const val SEARCH_KEY = "search-row"

@Composable
private fun searchRow(query: String, line: String?) =
    SideListRow(name = CategoryLabel(query.ifBlank { stringResource(R.string.common_search) }), icon = OwnTVIcon.SEARCH, line = line)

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
    closes: Boolean = true,
    /** Adds a first row that searches the list. */
    search: SettingsListSearch? = null,
) {
    val locale = LocalConfiguration.current.locales[0]
    val ordered = remember(choices, locale) { orderChoices(choices, locale) }
    // The search is the list's first row, so the choices start one lower.
    val before = if (search != null) 1 else 0
    // It opens on the value in use. Without one a search opens on its first result, or on the search itself.
    val entry = remember(ordered) {
        val at = ordered.indexOfFirst { it.value == chosen }
        when {
            at >= 0 -> at + before
            search?.query.isNullOrBlank() || ordered.isEmpty() -> 0
            else -> before
        }
    }
    val current = stringResource(R.string.settings_page_current)
    val sep = stringResource(R.string.content_epg_bits_separator)
    val top = rememberLibraryTop()
    OwnTVPopup(onDismissRequest = onClose, stageLayout = true, stageScaled = false) {
        Row(
            Modifier.fillMaxSize().background(MonoThemeTokens.colors.background),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Outside the key: a new set of results is a new list, and must not close the search window.
            val openSearch = search?.let { searchWindow(stringResource(R.string.common_search_hint), it.query, it.onQuery) }
            key(ordered.map { it.value }) { MonoSideList(
                title = CategoryLabel(title.westernDigits()),
                subtitle = null,
                keys = (if (search != null) listOf(SEARCH_KEY) else emptyList()) + ordered.map { it.value },
                entryIndex = entry,
                row = row@{ index ->
                    if (index < before) return@row searchRow(search?.query.orEmpty(), search?.nothing.takeIf { ordered.isEmpty() })
                    val choice = ordered[index - before]
                    val inUse = choice.value == chosen
                    val line = listOfNotNull(choice.line?.takeIf { it.isNotBlank() && !it.equals(choice.label, ignoreCase = true) }, current.takeIf { inUse }).joinToString(sep).takeIf { it.isNotEmpty() }
                    SideListRow(
                        name = CategoryLabel(choice.label.westernDigits()),
                        line = line?.westernDigits(),
                        chosen = inUse,
                        checked = inUse,
                    )
                },
                onClick = { index ->
                    if (index < before) {
                        openSearch?.invoke()
                    } else {
                        onChoose(ordered[index - before].value)
                        if (closes) onClose()
                    }
                },
                modifier = Modifier.padding(start = MonoSidePanelDefaults.SettledEdgePadding, top = top).width(LIST_WIDTH).fillMaxHeight(),
            ) }
            Box(
                Modifier
                    .padding(end = MonoThemeTokens.spacing.tvSafeHorizontal, top = top + MonoListRhythm.TitleInk)
                    .width(MonoSidePanelDefaults.SettledAsideWidth)
                    .fillMaxHeight(),
            ) { SettingsExplanation(icon, title.westernDigits(), help.westernDigits()) }
        }
    }
}
