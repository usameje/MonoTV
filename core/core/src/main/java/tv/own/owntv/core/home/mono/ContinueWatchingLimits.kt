package tv.own.owntv.core.home.mono

/**
 * How many Continue watching items each surface shows, cut from one newest-first list.
 *
 * For you and the TV launcher's Watch Next keep a short mixed list. The Movies and Series hubs each
 * get their own longer list, so a busy week of series doesn't push every film out of Movies' row.
 */
object ContinueWatchingLimits {
    /** For you and the launcher's Watch Next: newest films and episodes together. */
    const val MIXED_MAX = 10

    /** Movies' and Series' own Continue watching rows. */
    const val PER_TYPE_MAX = 20

    fun <T> mixed(newestFirst: List<T>): List<T> = newestFirst.take(MIXED_MAX)

    /**
     * The newest [PER_TYPE_MAX] items of one type that [shown] lets through. [shown] runs only until
     * the row is full, since on a long history it is a database read per item.
     */
    inline fun <T> perType(newestFirst: List<T>, ofType: (T) -> Boolean, shown: (T) -> Boolean): List<T> {
        val out = ArrayList<T>(PER_TYPE_MAX)
        for (item in newestFirst) {
            if (out.size == PER_TYPE_MAX) break
            if (ofType(item) && shown(item)) out += item
        }
        return out
    }
}
