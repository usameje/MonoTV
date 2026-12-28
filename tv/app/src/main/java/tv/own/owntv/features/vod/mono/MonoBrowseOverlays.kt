package tv.own.owntv.features.vod.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.ui.components.mono.MonoTextInputPanel
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.categorylock.CategoryLockPrompts
import tv.own.owntv.features.customize.MoveToCategoryDialog
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.mono.monoCategoryText
import tv.own.owntv.features.shell.components.RailCategoryMenu
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.MoveOrderOverlay
import tv.own.owntv.ui.components.SetTmdbNameDialog
import tv.own.owntv.ui.components.TextInputDialog
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.components.mono.MonoTrailerScreen
import tv.own.owntv.ui.components.mono.rememberHiddenNote
import tv.own.owntv.ui.shared.format.westernDigits

/** Which popup of the browse screen is open. */
internal class MonoBrowseDialogs<T : Any> {
    /** The Filter & sort panel, opened from the grid header's pill. */
    var filterSortOpen by mutableStateOf(false)
    var searchOpen by mutableStateOf(false)
    var pickerOpen by mutableStateOf(false)
    var menuItem by mutableStateOf<T?>(null)
        private set

    /** [menuItem] was held on its Continue watching card. */
    var menuOnContinue = false
        private set
    var contextCategory by mutableStateOf<LiveRailItem?>(null)
    var moveItem by mutableStateOf<T?>(null)
    var moveOriginKey by mutableStateOf<String?>(null)
    var moveOriginName by mutableStateOf<String?>(null)
    var creatingCategory by mutableStateOf(false)
    var tmdbNameItem by mutableStateOf<T?>(null)
    var trailer by mutableStateOf<Pair<String, String>?>(null)

    val anyOpen: Boolean
        get() = filterSortOpen || searchOpen || pickerOpen || menuItem != null || contextCategory != null ||
            moveItem != null || creatingCategory || tmdbNameItem != null || trailer != null

    fun showMenu(item: T) = show(item, onContinue = false)

    fun showContinueMenu(item: T) = show(item, onContinue = true)

    fun closeMenu() {
        menuItem = null
    }

    private fun show(item: T, onContinue: Boolean) {
        menuOnContinue = onContinue
        menuItem = item
    }
}

@Composable
internal fun <T : Any> MonoBrowseOverlays(context: MonoBrowseContext<T>, toast: InAppToastState) {
    BrowsePickers(context)
    BrowseItemMenu(context, toast)
    MoveToCategoryOverlays(context)
    TmdbNameOverlay(context, toast)
    context.dialogs.trailer?.let { (title, key) ->
        // The app's own trailer player: each stored key in turn, then the error toast when none plays.
        val cantPlay = stringResource(R.string.player_trailer_blocked_title)
        val close = { context.dialogs.trailer = null }
        MonoTrailerScreen(
            videoKey = key, title = title,
            onFailed = { toast.show(cantPlay, kind = ToastKind.ERROR); close() },
            onExit = close,
        )
    }
    ReorderOverlays(context)
    CategoryMenuOverlays(context, toast)
}

@Composable
private fun <T : Any> BrowsePickers(context: MonoBrowseContext<T>) {
    val model = context.model
    val dialogs = context.dialogs
    if (dialogs.pickerOpen) {
        val level by model.nav.level.collectAsStateWithLifecycle()
        val counts by model.categoryCounts.collectAsStateWithLifecycle()
        val allCount by model.allCount.collectAsStateWithLifecycle()
        MonoVodCategoryPicker(
            entries = monoPickerItems(context.railItems).map { item ->
                val label = monoVodCategory(item, model.allLabelRes)
                MonoPickerEntry(item, label.name, label.detail, pickerCount(item, counts, allCount))
            },
            selectedKey = (level as? MonoBrowseLevel.Grid)?.key ?: context.selectedKey,
            onSelect = context::pickCategory,
            onLongPress = { item -> if (item.canBeManaged) dialogs.contextCategory = item },
            onDismiss = { dialogs.pickerOpen = false },
            menuOpen = dialogs.contextCategory != null,
        )
    }
    if (dialogs.filterSortOpen) {
        val level by model.nav.level.collectAsStateWithLifecycle()
        val sortMode by model.sortMode.collectAsStateWithLifecycle()
        val ratingFilter by model.ratingFilter.collectAsStateWithLifecycle()
        val grid = level as? MonoBrowseLevel.Grid
        // Opened from the grid's header pill only. A sort is saved per profile (and replaces a borrowed one);
        // a minimum rating lasts this visit to the grid and never touches the sort.
        MonoFilterSortPanel(
            series = model.series,
            sortMode = sortMode,
            ratingFilter = ratingFilter,
            fixedOrder = grid?.key == LiveKey.Favorites,
            onPickSort = {
                model.setSort(it)
                dialogs.filterSortOpen = false
            },
            onPickRating = {
                model.setSessionRatingFilter(it)
                dialogs.filterSortOpen = false
            },
            onDismiss = { dialogs.filterSortOpen = false },
        )
    }
    if (dialogs.searchOpen) {
        val query by model.searchQuery.collectAsStateWithLifecycle()
        val label = context.selectedItem?.let { monoCategoryText(monoVodCategory(it, model.allLabelRes)) }
            ?: stringResource(model.allLabelRes)
        MonoTextInputPanel(
            title = stringResource(R.string.content_search_in, label),
            initial = query,
            confirmLabel = stringResource(R.string.common_search),
            onConfirm = { model.setSearchQuery(it); dialogs.searchOpen = false },
            onDismiss = { dialogs.searchOpen = false },
        )
    }
}

private fun pickerCount(item: LiveRailItem, folders: Map<Long, Int>, all: Int): Int? = when (val key = item.key) {
    LiveKey.All -> all
    is LiveKey.Folder -> folders[key.id]
    else -> null
}

@Composable
private fun <T : Any> BrowseItemMenu(context: MonoBrowseContext<T>, toast: InAppToastState) {
    val dialogs = context.dialogs
    val item = dialogs.menuItem ?: return
    context.model.OptionsMenu(
        item = item,
        callbacks = MonoMenuCallbacks(
            toast = toast,
            openDetails = { context.openDetails(item, "__menu__", context.model.id(item)) },
            playTrailer = { title, key -> dialogs.trailer = title to key },
            moveToCategory = { originKey, originName ->
                dialogs.moveOriginKey = originKey
                dialogs.moveOriginName = originName
                dialogs.moveItem = item
            },
            setTmdbName = { dialogs.tmdbNameItem = item },
            dismiss = dialogs::closeMenu,
            continueCard = dialogs.menuOnContinue,
        ),
    )
}

@Composable
private fun <T : Any> MoveToCategoryOverlays(context: MonoBrowseContext<T>) {
    val model = context.model
    val dialogs = context.dialogs
    val moveTargets by model.moveTargets.collectAsStateWithLifecycle()
    val item = dialogs.moveItem
    val originKey = dialogs.moveOriginKey
    if (dialogs.creatingCategory) {
        TextInputDialog(
            title = stringResource(R.string.settings_customize_new_category_title),
            hint = stringResource(R.string.settings_customize_new_category_description),
            confirmLabel = stringResource(R.string.common_create),
            allowBlank = false,
            onConfirm = { model.createCustomCategory(it); dialogs.creatingCategory = false },
            onDismiss = { dialogs.creatingCategory = false },
        )
    } else if (item != null && originKey != null) {
        MoveToCategoryDialog(
            moveTargets = moveTargets.filterNot { it.id == originKey },
            originName = dialogs.moveOriginName ?: stringResource(R.string.settings_customize_this_category),
            onNewCategory = { dialogs.creatingCategory = true },
            onMove = { targetId, keepInOrigin ->
                model.moveToCategory(item, originKey, targetId, keepInOrigin)
                dialogs.moveItem = null
            },
            onDismiss = { dialogs.moveItem = null },
        )
    }
}

@Composable
private fun <T : Any> TmdbNameOverlay(context: MonoBrowseContext<T>, toast: InAppToastState) {
    val model = context.model
    val dialogs = context.dialogs
    val item = dialogs.tmdbNameItem ?: return
    val researching = stringResource(R.string.content_researching_tmdb)
    var prefill by remember(model.id(item)) { mutableStateOf<MonoTmdbName?>(null) }
    LaunchedEffect(model.id(item)) { prefill = model.tmdbName(item) }
    val current = prefill ?: return
    val close = { dialogs.tmdbNameItem = null }
    SetTmdbNameDialog(
        initialTitle = current.title,
        initialYear = current.year,
        hasOverride = current.hasOverride,
        onSave = { title, year -> close(); model.setTmdbName(item, title, year); toast.show(researching) },
        onClear = { close(); model.clearTmdbName(item); toast.show(researching) },
        onDismiss = close,
    )
}

@Composable
private fun <T : Any> ReorderOverlays(context: MonoBrowseContext<T>) {
    val model = context.model
    val moveState by model.moveState.collectAsStateWithLifecycle(null)
    val categoryMove by model.categoryMoveState.collectAsStateWithLifecycle()
    moveState?.let { move ->
        MoveOrderOverlay(
            title = stringResource(model.moveTitleRes),
            itemNames = move.names,
            activeIndex = move.activeIndex,
            onMove = model::moveItem,
            onCommit = model::commitMove,
            onCancel = model::cancelMove,
        )
    }
    categoryMove?.let { move ->
        // The menu it was opened from ends with it, and is not there again after the move.
        val end = { finish: () -> Unit -> context.dialogs.contextCategory = null; finish() }
        MoveOrderOverlay(
            title = stringResource(R.string.content_move),
            itemNames = move.items,
            icon = OwnTVIcon.FOLDER,
            activeIndex = move.activeIndex,
            onMove = model::moveCategory,
            onCommit = { end(model::commitCategoryMove) },
            onCancel = { end(model::cancelCategoryMove) },
            reach = move::groupOf,
        )
    }
}

@Composable
private fun <T : Any> CategoryMenuOverlays(context: MonoBrowseContext<T>, toast: InAppToastState) {
    val model = context.model
    val hiddenNote = rememberHiddenNote(toast)
    val hide = { key: LiveKey -> model.hideCategory(key); hiddenNote() }
    val lockVm = context.lockVm
    val categoryMove by model.categoryMoveState.collectAsStateWithLifecycle()
    context.dialogs.contextCategory?.takeIf { categoryMove == null }?.let { item ->
        val label = monoVodCategory(item, model.allLabelRes)
        RailCategoryMenu(
            item = item,
            name = label.name.westernDigits(),
            badge = label.detail,
            restorePlan = model::categoryRestorePlan,
            onHide = hide,
            onFavourite = model::setCategoryFavourite,
            onMove = model::enterCategoryMoveMode,
            onRestore = model::restoreCategory,
            onToggleLock = { lockVm.toggleLock(model.mediaType, it) },
            onSealedAction = { key, action -> lockVm.open(model.mediaType, key, action) },
            onClose = { context.dialogs.contextCategory = null },
        )
    }
    CategoryLockPrompts(
        model.mediaType,
        nameOf = { key -> context.railItems.firstOrNull { it.key == key }?.label?.let(::monoCategoryText) },
        onAction = { key, action ->
            action.run(key, hide, model::enterCategoryMoveMode, model::restoreCategory)
        },
    ) { _, _ -> }
}
