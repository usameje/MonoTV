package tv.own.owntv.features.search

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.delay
import tv.own.owntv.core.content.SearchKind
import tv.own.owntv.core.content.SearchResults
import tv.own.owntv.ui.shared.search.SearchSectionCounts
import tv.own.owntv.ui.shared.search.SearchSectionKind
import tv.own.owntv.ui.shared.search.gridColumnsForWidth
import tv.own.owntv.ui.shared.search.searchResultKey
import tv.own.owntv.ui.shared.search.sectionOfResultKey
import tv.own.owntv.ui.shared.search.shouldShowSeeAll
import tv.own.owntv.ui.shared.search.visibleSearchSections
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val FOCUS_RESTORE_ATTEMPTS = 20
private const val FOCUS_RESTORE_DELAY_MS = 50L
private const val MAX_GROUPED_ROW_ITEMS = 20

@Stable
internal class SearchFocusTargets(
    val fieldFocus: FocusRequester,
    val topRowKeyFocus: FocusRequester,
    val firstKeyFocus: FocusRequester,
    val switchLangFocus: FocusRequester,
    val keyboardGroupFocus: FocusRequester,
    val filterRowFocus: FocusRequester,
    val allFilterFocus: FocusRequester,
    val filterFocus: Map<SearchKind, FocusRequester>,
    val resultsColumnFocus: FocusRequester,
    val launcherEntryFocus: FocusRequester,
    val jumpFocus: FocusRequester,
    val emptyClearFocus: FocusRequester,
    val listState: LazyListState,
    val rowStates: Map<SearchSectionKind, LazyListState>,
) {
    private val rowRequesters = HashMap<String, FocusRequester>()
    var lastKeyboardFocus: FocusRequester = firstKeyFocus

    fun requesterFor(key: String): FocusRequester = rowRequesters.getOrPut(key) { FocusRequester() }
}

@Composable
internal fun rememberSearchFocusTargets(): SearchFocusTargets {
    val fieldFocus = remember { FocusRequester() }
    val topRowKeyFocus = remember { FocusRequester() }
    val firstKeyFocus = remember { FocusRequester() }
    val switchLangFocus = remember { FocusRequester() }
    val keyboardGroupFocus = remember { FocusRequester() }
    val filterRowFocus = remember { FocusRequester() }
    val allFilterFocus = remember { FocusRequester() }
    val filterFocus = remember { SearchKind.entries.associateWith { FocusRequester() } }
    val resultsColumnFocus = remember { FocusRequester() }
    val launcherEntryFocus = remember { FocusRequester() }
    val jumpFocus = remember { FocusRequester() }
    val emptyClearFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val rowStates = remember { SearchSectionKind.entries.associateWith { LazyListState() } }
    return remember {
        SearchFocusTargets(
            fieldFocus = fieldFocus,
            topRowKeyFocus = topRowKeyFocus,
            firstKeyFocus = firstKeyFocus,
            switchLangFocus = switchLangFocus,
            keyboardGroupFocus = keyboardGroupFocus,
            filterRowFocus = filterRowFocus,
            allFilterFocus = allFilterFocus,
            filterFocus = filterFocus,
            resultsColumnFocus = resultsColumnFocus,
            launcherEntryFocus = launcherEntryFocus,
            jumpFocus = jumpFocus,
            emptyClearFocus = emptyClearFocus,
            listState = listState,
            rowStates = rowStates,
        )
    }
}

internal fun firstResultKey(results: SearchResults): String? =
    results.series.firstOrNull()?.let { searchResultKey(SearchSectionKind.SERIES, it.id) }
        ?: results.movies.firstOrNull()?.let { searchResultKey(SearchSectionKind.MOVIES, it.id) }
        ?: results.channels.firstOrNull()?.let { searchResultKey(SearchSectionKind.CHANNELS, it.channel.id) }
        ?: results.programmes.firstOrNull()?.let {
            searchResultKey(SearchSectionKind.PROGRAMMES, it.programme.id, it.channel.id)
        }

@Composable
internal fun SearchFocusEffects(
    focusOnOpen: Boolean,
    lastFocusKey: String?,
    shown: SearchResults,
    searching: Boolean,
    singleKind: Boolean,
    kinds: Set<SearchKind>,
    isLoading: Boolean,
    pendingGridKind: SearchKind?,
    onConsumeGridKind: () -> Unit,
    pendingIntentFocus: Boolean,
    onConsumeIntentFocus: () -> Unit,
    availableWidthDp: Float,
    targets: SearchFocusTargets,
) {
    InitialFocusEffect(
        focusOnOpen = focusOnOpen,
        lastFocusKey = lastFocusKey,
        shown = shown,
        searching = searching,
        singleKind = singleKind,
        kinds = kinds,
        isLoading = isLoading,
        availableWidthDp = availableWidthDp,
        targets = targets,
    )
    GridExpandFocusEffect(pendingGridKind, singleKind, shown, isLoading, targets, onConsumeGridKind)
    IntentFocusEffect(pendingIntentFocus, searching, shown, isLoading, targets, onConsumeIntentFocus)
}

@Composable
private fun InitialFocusEffect(
    focusOnOpen: Boolean,
    lastFocusKey: String?,
    shown: SearchResults,
    searching: Boolean,
    singleKind: Boolean,
    kinds: Set<SearchKind>,
    isLoading: Boolean,
    availableWidthDp: Float,
    targets: SearchFocusTargets,
) {
    val gapDp = MonoThemeTokens.spacing.lg.value
    var granted by remember { mutableStateOf(false) }

    LaunchedEffect(focusOnOpen, lastFocusKey, shown, singleKind, isLoading) {
        if (!focusOnOpen || granted || isLoading) return@LaunchedEffect
        if (lastFocusKey == null) {
            withFrameNanos { }
            requestKeyboardOrField(targets)
            granted = true
            return@LaunchedEffect
        }
        val restored = tryRestoreResultFocus(
            targetKey = lastFocusKey,
            shown = shown,
            singleKind = singleKind,
            kinds = kinds,
            availableWidthDp = availableWidthDp,
            gapDp = gapDp,
            targets = targets,
        )
        if (restored || !shown.isEmpty) {
            if (!restored) {
                withFrameNanos { }
                requestKeyboardOrField(targets)
            }
            granted = true
        }
    }
}

@Composable
private fun GridExpandFocusEffect(
    pendingGridKind: SearchKind?,
    singleKind: Boolean,
    shown: SearchResults,
    isLoading: Boolean,
    targets: SearchFocusTargets,
    onConsumeGridKind: () -> Unit,
) {
    LaunchedEffect(pendingGridKind, singleKind, shown, isLoading) {
        val kind = pendingGridKind ?: return@LaunchedEffect
        if (!singleKind || isLoading) return@LaunchedEffect
        val firstKey = firstKeyInSection(shown, kind.toSectionKind())
        if (firstKey != null) {
            runCatching { targets.listState.scrollToItem(0) }
            withFrameNanos { }
            runCatching { targets.requesterFor(firstKey).requestFocus() }
        }
        onConsumeGridKind()
    }
}

@Composable
private fun IntentFocusEffect(
    pendingIntentFocus: Boolean,
    searching: Boolean,
    shown: SearchResults,
    isLoading: Boolean,
    targets: SearchFocusTargets,
    onConsumeIntentFocus: () -> Unit,
) {
    LaunchedEffect(pendingIntentFocus, searching, shown, isLoading) {
        if (!pendingIntentFocus || searching || isLoading) return@LaunchedEffect
        val firstKey = firstResultKey(shown)
        if (firstKey != null) {
            withFrameNanos { }
            runCatching { targets.requesterFor(firstKey).requestFocus() }
        }
        onConsumeIntentFocus()
    }
}

private suspend fun tryRestoreResultFocus(
    targetKey: String,
    shown: SearchResults,
    singleKind: Boolean,
    kinds: Set<SearchKind>,
    availableWidthDp: Float,
    gapDp: Float,
    targets: SearchFocusTargets,
): Boolean {
    repeat(FOCUS_RESTORE_ATTEMPTS) {
        val ok = if (singleKind && kinds.size == 1) {
            restoreGridFocus(targetKey, shown, kinds.single().toSectionKind(), availableWidthDp, gapDp, targets)
        } else {
            restoreGroupedFocus(targetKey, shown, kinds, targets)
        }
        if (ok) return true
        delay(FOCUS_RESTORE_DELAY_MS)
    }
    return false
}

private suspend fun restoreGridFocus(
    targetKey: String,
    shown: SearchResults,
    section: SearchSectionKind,
    availableWidthDp: Float,
    gapDp: Float,
    targets: SearchFocusTargets,
): Boolean {
    val idx = indexInSection(shown, section, targetKey)
    if (idx < 0) return false
    val cols = gridColumnsForWidth(availableWidthDp, searchCardWidthDp(section), gapDp)
    runCatching { targets.listState.scrollToItem(1 + (idx / cols)) }
    withFrameNanos { }
    return runCatching { targets.requesterFor(targetKey).requestFocus() }.getOrDefault(false)
}

private suspend fun restoreGroupedFocus(
    targetKey: String,
    shown: SearchResults,
    kinds: Set<SearchKind>,
    targets: SearchFocusTargets,
): Boolean {
    val section = sectionOfResultKey(targetKey) ?: return false
    val counts = SearchSectionCounts(
        channels = shown.channels.size,
        movies = shown.movies.size,
        series = shown.series.size,
        programmes = shown.programmes.size,
    )
    val visible = visibleSearchSections(counts, kinds.map { it.toSectionKind() }.toSet())
    val sectionPos = visible.indexOf(section)
    if (sectionPos < 0) return false
    val itemIdx = indexInSection(shown, section, targetKey)
    val rowLimit = if (shouldShowSeeAll(counts.countOf(section), false, MAX_GROUPED_ROW_ITEMS)) {
        MAX_GROUPED_ROW_ITEMS
    } else {
        counts.countOf(section)
    }
    if (itemIdx !in 0 until rowLimit) return false
    runCatching { targets.listState.scrollToItem(sectionPos) }
    runCatching { targets.rowStates.getValue(section).scrollToItem(itemIdx) }
    withFrameNanos { }
    return runCatching { targets.requesterFor(targetKey).requestFocus() }.getOrDefault(false)
}

private fun requestKeyboardOrField(targets: SearchFocusTargets) {
    if (!runCatching { targets.firstKeyFocus.requestFocus() }.getOrDefault(false)) {
        runCatching { targets.fieldFocus.requestFocus() }
    }
}

private fun firstKeyInSection(results: SearchResults, section: SearchSectionKind): String? = when (section) {
    SearchSectionKind.CHANNELS -> results.channels.firstOrNull()?.let { searchResultKey(section, it.channel.id) }
    SearchSectionKind.MOVIES -> results.movies.firstOrNull()?.let { searchResultKey(section, it.id) }
    SearchSectionKind.SERIES -> results.series.firstOrNull()?.let { searchResultKey(section, it.id) }
    SearchSectionKind.PROGRAMMES -> results.programmes.firstOrNull()?.let {
        searchResultKey(section, it.programme.id, it.channel.id)
    }
}

private fun indexInSection(results: SearchResults, section: SearchSectionKind, targetKey: String): Int =
    when (section) {
        SearchSectionKind.CHANNELS -> results.channels.indexOfFirst {
            searchResultKey(section, it.channel.id) == targetKey
        }
        SearchSectionKind.MOVIES -> results.movies.indexOfFirst {
            searchResultKey(section, it.id) == targetKey
        }
        SearchSectionKind.SERIES -> results.series.indexOfFirst {
            searchResultKey(section, it.id) == targetKey
        }
        SearchSectionKind.PROGRAMMES -> results.programmes.indexOfFirst {
            searchResultKey(section, it.programme.id, it.channel.id) == targetKey
        }
    }
