package tv.own.owntv.features.vod.mono

/** A hub row reads no further into the library than this. */
internal const val HUB_READ_LIMIT = 3_200

/**
 * The first [limit] titles that [pick] keeps of a list that [read] gives the first titles of. It reads [first]
 * of them, and more only when the profile's own changes leave titles out ([leavesOut]) and fewer than [enough]
 * are kept: a row is as long as it would be without the titles left out.
 */
internal suspend fun <T> hubRow(
    limit: Int,
    first: Int,
    leavesOut: Boolean,
    enough: Int = limit,
    read: suspend (Int) -> List<T>,
    pick: (List<T>) -> List<T>,
): List<T> {
    var count = first
    while (true) {
        val found = read(count)
        val kept = pick(found)
        val whole = found.size < count || count >= HUB_READ_LIMIT
        if (kept.size >= enough || whole || !leavesOut) return kept.take(limit)
        count = (count * 4).coerceAtMost(HUB_READ_LIMIT)
    }
}
