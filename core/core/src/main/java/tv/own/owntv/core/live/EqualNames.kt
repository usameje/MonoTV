package tv.own.owntv.core.live

import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.dao.LiveRow
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName
import tv.own.owntv.core.home.mono.VideoResolutionEntity

/**
 * A channel whose shown name and label another one in its list has too: its provider's own quality [word] ("HD"), and
 * where the measured quality of it ([qualityKey]) and of the [others] is found.
 */
data class EqualName(val word: String, val qualityKey: String?, val others: List<String?>) {

    /** The word to say after the name; null once every one of them is measured and this one's badge is its own. */
    fun wordWith(sizes: Map<String, VideoResolutionEntity>): String? {
        val own = sizes[qualityKey ?: return word] ?: return word
        val badge = ChannelQuality.badge(own)
        val differs = others.all { key -> key?.let(sizes::get)?.let { ChannelQuality.badge(it) != badge } == true }
        return word.takeUnless { differs }
    }
}

/** Finds the channels of one list that a cleaned name ([LiveNames]) no longer tells apart, in one pass over it. */
object EqualNames {
    /** A list longer than this is left as it is: reading all its names would cost more than the word is worth. */
    const val MOST_ROWS = 8_000

    /** By channel id; only those with an equal and a word of their own. A name the user typed is left as it is. */
    fun of(ask: LiveListAsk, rows: List<LiveRow>, labels: Set<String> = LiveLabels.words.value): Map<Long, EqualName> =
        if (rows.size > MOST_ROWS) emptyMap()
        else find(rows.filter { it.id !in ask.headings && ask.shows(it) }, ask.cust.itemNames, labels, LiveRow::key) {
            Named(it.id, it.matchName, ChannelQuality.keyOf(it.sourceId, it.remoteId))
        }

    /** The same for a row of [channels] that is read already. */
    fun ofChannels(channels: List<ChannelEntity>, renamed: Map<String, String>, labels: Set<String> = LiveLabels.words.value): Map<Long, EqualName> =
        find(channels, renamed, labels, CustomizeKeys::channel) { Named(it.id, it.matchName, ChannelQuality.keyOf(it)) }

    private class Named(val id: Long, val provided: String, val qualityKey: String?)

    private fun <T> find(rows: List<T>, renamed: Map<String, String>, labels: Set<String>, keyOf: (T) -> String, read: (T) -> Named): Map<Long, EqualName> {
        if (rows.size < 2) return emptyMap()
        val byName = rows.groupBy { row ->
            renamed[keyOf(row)]?.let { it to null } ?: ChannelDisplayName.of(read(row).provided, labels = labels).let { it.name to it.label }
        }
        val found = HashMap<Long, EqualName>()
        for (equal in byName.values) {
            if (equal.size < 2) continue
            val named = equal.map(read)
            equal.forEachIndexed { at, row ->
                if (keyOf(row) in renamed) return@forEachIndexed
                val own = named[at]
                val word = LiveNames.qualityWord(own.provided) ?: return@forEachIndexed
                found[own.id] = EqualName(word, own.qualityKey, named.filterIndexed { i, _ -> i != at }.map { it.qualityKey })
            }
        }
        return found
    }
}
