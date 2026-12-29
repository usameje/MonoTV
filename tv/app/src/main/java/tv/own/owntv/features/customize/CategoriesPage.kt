package tv.own.owntv.features.customize

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.library.LibraryList
import tv.own.owntv.features.library.LibraryPageHost
import tv.own.owntv.features.library.lineOf
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.settings.page.SettingsCardHeading
import tv.own.owntv.features.settings.page.SettingsFrame
import tv.own.owntv.features.settings.page.settingsMenuPlace
import tv.own.owntv.features.settings.page.softFoot
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.jumpLazyListTo
import tv.own.owntv.ui.components.mono.SideMenu
import tv.own.owntv.ui.components.mono.SideMenuItem
import tv.own.owntv.ui.components.mono.rememberShownAgainNote
import tv.own.owntv.ui.components.mono.towardsStart
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Settings, "Categories and hidden": a section's categories to move, rename, hide or fill, and everything that is
 * hidden, to show it again. All of it belongs to the profile and outlives an update of the playlist.
 */
@Composable
internal fun CategoriesPage(onFocusBar: () -> Unit, onBack: () -> Unit, onEntryHook: ((() -> Boolean)?) -> Unit, modifier: Modifier = Modifier) {
    val vm: CustomizeViewModel = koinViewModel()
    val state = remember { CategoriesState(CategoriesPlace.entries.first { it.type == vm.section.value }) }
    val anchor by vm.rangeAnchorKey.collectAsStateWithLifecycle()
    val items by vm.selectedCategory.collectAsStateWithLifecycle()
    // Back gives up a choice of several first; then a category's own page closes, then this one.
    // Left through the menu, the next visit starts with the categories again.
    DisposableEffect(Unit) { onDispose { vm.closeItems() } }
    BackHandler { if (anchor != null) vm.cancelRange() else if (items != null) vm.closeItems() else onBack() }
    if (items != null) {
        CustomizeItemsScreen(onBack = { vm.closeItems() }, modifier = modifier)
        return
    }
    DisposableEffect(state) {
        onEntryHook(state::enterPage)
        onDispose { onEntryHook(null) }
    }
    val rows by vm.rows.collectAsStateWithLifecycle()
    val hidden by vm.hidden.collectAsStateWithLifecycle()
    val cards = if (state.place == CategoriesPlace.HIDDEN) hidden?.let { hiddenCards(it) } else sectionCards(rows, stringResource(R.string.settings_customize_categories))
    CategoriesView(state, cards, anchor, rememberActions(vm, state, anchor), rememberPaging(), { it.type?.let(vm::selectSection) ?: vm.cancelRange() }, onFocusBar, modifier)
    CategoriesPanels(vm, state, rows)
}

@Composable
private fun hiddenCards(hidden: List<HiddenRow>): List<CategoriesCard> = hiddenCards(
    hidden,
    categories = stringResource(R.string.settings_customize_categories),
    items = mapOf(
        MediaType.LIVE to stringResource(R.string.settings_customize_hidden_channels),
        MediaType.MOVIE to stringResource(R.string.settings_customize_hidden_movies),
        MediaType.SERIES to stringResource(R.string.settings_customize_hidden_series),
    ),
)

@Composable
private fun rememberActions(vm: CustomizeViewModel, state: CategoriesState, anchor: String?): CategoriesActions {
    val sort by vm.currentSort.collectAsStateWithLifecycle()
    val hideNew by vm.hideNewCategories.collectAsStateWithLifecycle()
    val shownAgain = rememberShownAgainNote()
    return CategoriesActions(
        sort = sort,
        hideNew = hideNew,
        onTool = { tool ->
            state.open(
                when (tool) {
                    CategoriesLine.Tool.NEW -> CategoriesPanel.Create
                    CategoriesLine.Tool.ORDER -> CategoriesPanel.Order
                    CategoriesLine.Tool.FROM_PROVIDER -> CategoriesPanel.FromProvider
                    CategoriesLine.Tool.MORE -> CategoriesPanel.More
                },
            )
        },
        onCategory = { row ->
            when (anchor) {
                null -> state.open(CategoriesPanel.Actions(row.key))
                // The first one again: nothing to choose after all.
                row.key -> vm.cancelRange()
                else -> state.open(CategoriesPanel.Several(row.key))
            }
        },
        onShowAgain = { vm.showAgain(it); shownAgain() },
    )
}

/** The channel keys' steps through a long list, as the user set them. */
internal class CategoriesPaging(val on: Boolean, val up: Int, val down: Int)

@Composable
private fun rememberPaging(): CategoriesPaging {
    val vm: SettingsViewModel = koinViewModel()
    val on by vm.chNavEnabled.collectAsStateWithLifecycle()
    val up by vm.chNavUpSkip.collectAsStateWithLifecycle()
    val down by vm.chNavDownSkip.collectAsStateWithLifecycle()
    return CategoriesPaging(on, up, down)
}

/** The page itself: the menu, the open place's [cards] (null while they are read) and what the focused line is about. */
@Composable
internal fun CategoriesView(
    state: CategoriesState,
    cards: List<CategoriesCard>?,
    /** The first category of a choice of several. */
    anchor: String?,
    actions: CategoriesActions,
    paging: CategoriesPaging,
    onPlace: (CategoriesPlace) -> Unit,
    onFocusBar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focused = cards?.firstNotNullOfOrNull { card -> card.items.firstOrNull { it.key == state.row } }
    val explained = if (state.inRows || state.panel != null) focused?.settingsRow(actions) else null
    val show = { next: CategoriesPlace -> if (next != state.place) onPlace(next) }
    SettingsFrame(
        explained,
        modifier,
        menu = {
            SideMenu(
                items = CategoriesPlace.entries.map { SideMenuItem(it, stringResource(it.title), it.icon) },
                open = state.place,
                openRow = state.menu,
                onOpen = { show(it); state.show(it) },
                onInto = { show(it); state.enter(it) },
                onUp = onFocusBar,
                modifier = Modifier.settingsMenuPlace().onFocusChanged { if (it.hasFocus) state.inRows = false },
            )
        },
    ) { place ->
        Column(place.onFocusChanged { if (it.hasFocus) state.inRows = true }) {
            CategoriesHeading(state.place, choosing = anchor != null)
            if (cards != null && cards.isEmpty()) {
                MonoText(
                    stringResource(R.string.settings_page_hidden_none),
                    style = MonoThemeTokens.typography.body, color = MonoThemeTokens.colors.onSurfaceMuted,
                )
            }
            key(state.list) { CategoriesList(state, cards, anchor, actions, paging, onFocusBar, Modifier.weight(1f).fillMaxWidth()) }
        }
    }
}

/** The place's name under the page's own; while several are being chosen, how to go on. */
@Composable
private fun CategoriesHeading(place: CategoriesPlace, choosing: Boolean) {
    val colors = MonoThemeTokens.colors
    val type = MonoThemeTokens.typography
    MonoText(
        stringResource(if (choosing) R.string.settings_page_category_several_line else R.string.settings_page_categories),
        style = type.meta, color = if (choosing) colors.onBackground else colors.onSurfaceMuted, maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
    MonoText(
        stringResource(place.title), style = type.title, color = colors.onBackground,
        modifier = Modifier.padding(bottom = MonoThemeTokens.spacing.lg), maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun CategoriesList(
    state: CategoriesState,
    cards: List<CategoriesCard>?,
    anchor: String?,
    actions: CategoriesActions,
    paging: CategoriesPaging,
    onUp: () -> Unit,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    val list = state.list
    val keys = remember(cards) { cards.orEmpty().flatMap { card -> card.items.map { it.key } } }
    val ends = remember(cards) { cards.orEmpty().flatMap { listOf(it.items.first().key to true, it.items.last().key to false) }.toSet() }
    val chosen = remember(keys, anchor, state.row) { chosenLines(keys, anchor, state.row) }
    LibraryList(
        groups = cards,
        keyOf = { it.key },
        host = LibraryPageHost(
            restoreKey = state.restore,
            onRestored = { state.restore = null },
            setEntry = { state.entry = it },
            onUp = onUp,
            onMenu = { runCatching { state.menu.requestFocus() } },
        ),
        enterEmpty = { false },
        modifier = modifier.softFoot(list.list, MonoThemeTokens.colors.background).chNavPaging(
            enabled = paging.on,
            upSkip = paging.up,
            downSkip = paging.down,
            isFocused = { list.hasFocus },
            lastIndex = { keys.lastIndex },
            currentTargetIndex = { keys.indexOf(state.row).coerceAtLeast(0) },
            onJumpToIndex = { at ->
                keys.getOrNull(at)?.let { to -> scope.jumpLazyListTo(list.list, lineOf(to, cards.orEmpty()) { it.key }) { list.request(to) } }
            },
        ),
        exits = setOf(towardsStart()),
        state = list,
        softEnd = false,
        heading = { text, _ -> SettingsCardHeading(text, Modifier.padding(top = MonoThemeTokens.spacing.lg)) },
    ) { line, focus ->
        CategoriesLineItem(
            line, first = (line.key to true) in ends, last = (line.key to false) in ends, chosen = line.key in chosen, actions = actions,
            modifier = Modifier.onFocusChanged { if (it.isFocused) state.row = line.key }.then(focus),
        )
    }
}

/** While several are chosen: the lines from the first one to the focus, whichever comes first; tools are never among them. */
internal fun chosenLines(keys: List<String>, anchor: String?, focused: String?): Set<String> {
    val first = if (anchor == null) -1 else keys.indexOf(categoryLine(anchor))
    if (first < 0) return emptySet()
    val last = keys.indexOf(focused).takeIf { it >= CategoriesLine.Tool.entries.size } ?: first
    return keys.subList(minOf(first, last), maxOf(first, last) + 1).toSet()
}
