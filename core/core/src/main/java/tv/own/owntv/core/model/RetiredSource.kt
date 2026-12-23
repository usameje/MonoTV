package tv.own.owntv.core.model

/** A type only an older version of the app could add. It never syncs, plays or connects. */
val SourceType.isRetired: Boolean get() = this == SourceType.JELLYFIN

private const val RETIRED_ITEM_SCHEME = "jellyfin://"

/**
 * True for the stored address of a title from a retired playlist. It names an item on a server this
 * app no longer talks to, so nothing may hand it to a player, a downloader or another app.
 */
fun isRetiredItem(url: String): Boolean = url.startsWith(RETIRED_ITEM_SCHEME)
