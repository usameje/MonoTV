package tv.own.owntv.features.shell

import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.nav.MainSection

/** The top-tab shell's Library pages, in pill order. [section] is null for those [MainSection] has none for. */
internal enum class LibraryPage(val section: MainSection?) {
    FAVOURITES(null),
    HISTORY(null),
    DOWNLOADS(MainSection.DOWNLOADS),
    FILES(MainSection.FILES),
    ;

    companion object {
        fun of(section: MainSection): LibraryPage? = entries.firstOrNull { it.section == section }
    }
}

/**
 * The section that is selected behind Favourites and History: a Library one, so that no other screen
 * keeps running behind them.
 */
internal val LIBRARY_STAND_IN = MainSection.DOWNLOADS

/** Where the user is as far as sections and Library's extra pages go. */
internal data class NavPlace(val section: MainSection, val libraryPage: LibraryPage?)

/**
 * What a change of the visible sections does in the top-tab shell to Library: hiding the page that is
 * open moves to Favourites, not out of Library. Null when Library has nothing to say about it.
 */
internal fun libraryAfterHide(place: NavPlace, visible: Set<MainSection>): NavPlace? {
    if (place.libraryPage != null) return place
    val open = LibraryPage.of(place.section) ?: return null
    return if (open.section in visible) null else NavPlace(LIBRARY_STAND_IN, LibraryPage.FAVOURITES)
}

/** The item of Favourites or History the user played or opened. */
internal data class LibraryItem(val type: MediaType, val id: Long) {
    companion object {
        /** Nothing in particular: the page's first item. */
        val FIRST = LibraryItem(MediaType.LIVE, -1L)
    }
}

/** Where focus goes back to: [target] if it is still there, else the first. Null when there is nothing. */
internal fun <T> restoreIndex(items: List<T>, target: T): Int? =
    if (items.isEmpty()) null else items.indexOf(target).coerceAtLeast(0)
