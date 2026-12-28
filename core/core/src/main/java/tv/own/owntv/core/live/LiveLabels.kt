package tv.own.owntv.core.live

import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * The provider's own labels in front of channel names: "GOLD: North 1", "VIP | North 1", "[PRIME] North 1". A screen
 * shows them as a badge beside the clean name. No list of words is kept, the playlists themselves show them ([of]),
 * so a colon that belongs to a real name ("Marvel: Heroes") leaves that name whole.
 */
object LiveLabels {
    private val found = MutableStateFlow<Set<String>>(emptySet())

    /** The labels of the playlists, in capitals. */
    val words: StateFlow<Set<String>> get() = found

    /**
     * [names]: all the provider's names, again whenever the channels change. Reading them takes a moment, so the labels
     * found last time ([saved], kept with [save]) count until then: no name changes under the user's eyes.
     */
    fun start(scope: CoroutineScope, saved: () -> Set<String>, save: (Set<String>) -> Unit, names: () -> Flow<List<String>>) {
        scope.launch(Dispatchers.Default) {
            found.value = saved()
            names().distinctUntilChanged().conflate().collect {
                val now = of(it)
                if (now != found.value) save(now)
                found.value = now
                delay(REST_MS)
            }
        }
    }

    /**
     * The labels in [names]. One of a label's channels is also there without it, or with another: "GOLD: North 1" beside
     * "North 1". The parts of one brand ("Marvel: Heroes", "Marvel: Classics") exist only with its name.
     */
    internal fun of(names: List<String>): Set<String> {
        val channels = HashMap<String, HashSet<String>>()
        val fronts = HashMap<String, String>()
        val elsewhere = HashSet<String>()
        for (raw in names) {
            val read = LiveNames.read(raw)
            val (label, name) = frontOf(read) ?: ("" to read.name)
            if (EVENT.containsMatchIn(raw)) continue
            val key = name.lowercase()
            if (fronts.getOrPut(key) { label } != label) elsewhere += key
            if (label.isNotEmpty()) channels.getOrPut(label) { HashSet() } += key
        }
        return channels.filterValues { its -> its.size >= MANY && its.any { it in elsewhere } }.keys.toSet()
    }

    /** What stands in front of [name] when it is one of [words], and the name without it; null for any other. */
    internal fun split(name: LiveName, words: Set<String>): Pair<String, String>? =
        if (words.isEmpty()) null else frontOf(name)?.takeIf { it.first in words }

    /** [name] without any such word in front, a label or not; null for a name without one. */
    internal fun withoutFront(name: String): String? = front(name)?.let { name.substring(it.range.last + 1) }

    private fun frontOf(name: LiveName): Pair<String, String>? {
        // A country or a quality can follow the label.
        front(name.name)?.let { return wordOf(it) to LiveNames.read(name.name.substring(it.range.last + 1)).name }
        // "VIP | North" is written as countries are, and was taken off with them.
        return name.countries.firstOrNull { it.length > 2 && it !in COUNTRIES }?.let { it to name.name }
    }

    private fun front(name: String): MatchResult? = if (name.any { it in ENDS }) FRONT.find(name) else null
    private fun wordOf(match: MatchResult): String = match.groupValues.drop(1).first { it.isNotEmpty() }.uppercase()

    /** Whether [title], a category's name or badge, already says [label]. */
    internal fun says(title: String, label: String): Boolean {
        val at = title.uppercase().indexOf(label)
        if (at < 0) return false
        val after = title.getOrNull(at + label.length)
        return title.getOrNull(at - 1)?.isLetterOrDigit() != true && after?.isLetterOrDigit() != true
    }

    private const val WORD = """\p{L}[\p{L}\p{N} +&.-]{0,14}?"""
    private const val ENDS = ":|])"
    private val FRONT = Regex("""^(?:($WORD)\s*[:|]|\[\s*($WORD)\s*]|\(\s*($WORD)\s*\))\s*(?=\S)""")
    private val COUNTRIES: Set<String> = Locale.getISOCountries().mapTo(HashSet()) { Locale.Builder().setRegion(it).build().isO3Country }

    /** "Tennis: A vs B @ 20:00" is one event, however many of them a provider lists. */
    private val EVENT = Regex("""@|\svs?\.?\s|\bPPV\b""", RegexOption.IGNORE_CASE)

    /** A word on fewer different channels is not taken for a label. */
    private const val MANY = 10

    /** A sync changes the channels many times in a row. */
    private const val REST_MS = 10_000L
}
