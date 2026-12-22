package tv.own.owntv.core.categorylock

import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType

/** The category on screen: its section and its entry in that section's list. */
data class CategoryPlace(val type: MediaType, val key: LiveKey)

/**
 * Follows where the user is, for a lock that lasts one visit: a category the PIN opened stays open only
 * while the user is inside it. Its options, a Details page opened from it and the player started from it are
 * inside; another category, another section or a channel from another list is not. Main thread only.
 */
class CategoryVisit(private val leave: (tuned: Boolean) -> Unit) {
    private var place: CategoryPlace? = null

    /** The user is at [now]; null where no category is on screen (Home, a hub, Search, Settings). */
    fun at(now: CategoryPlace?) {
        if (now == place) return
        place = now
        leave(false)
    }

    /**
     * The player went to a channel filed under [categoryId], picked from the list [from] (null: not from a
     * list on screen). Inside the category on screen when it is one of its channels.
     */
    fun tuned(categoryId: Long?, from: LiveKey?) {
        val here = place ?: return
        val inside = here.type == MediaType.LIVE && (from == here.key || (here.key as? LiveKey.Folder)?.id?.equals(categoryId) == true)
        if (!inside) leave(true)
    }
}
