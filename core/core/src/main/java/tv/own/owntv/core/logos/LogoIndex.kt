package tv.own.owntv.core.logos

import java.io.DataInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.zip.GZIPInputStream
import tv.own.owntv.core.live.LiveName

/**
 * Which logo link belongs to which channel, read from the file `tools/logos/build_index.py` writes. It is kept
 * as plain arrays, without a text object per channel, and asked by a hash of the key.
 */
class LogoIndex private constructor(
    private val hashes: LongArray,
    private val numbers: IntArray,
    private val offsets: IntArray,
    private val texts: ByteArray,
    removed: Set<String>,
) {
    private val picons = "https://raw.githubusercontent.com/picons/picons/${text("sha")}/build-source/logos/"
    private val removedUrls = removed.filter { it.startsWith(IPTV_ORG) }
        .mapNotNullTo(HashSet()) { text("i|" + it.removePrefix(IPTV_ORG).trim().lowercase())?.substringBefore('\t') }
    private val removedPicons = removed.filter { it.startsWith(PICONS) }.mapTo(HashSet()) { it.removePrefix(PICONS).trim() }

    /**
     * iptv-org's logo for exactly this name in the first of [places] that has it, else for exactly this guide id with
     * this name (its country need not be known), else for a brand with one logo everywhere, else for the name written a
     * little differently ([LogoKeys.looseNamesOf]) in one of [places]; null when unsure. In a [LogoPlace.wide] one a
     * short name counts only when no other channel of the world has it: "ETV" is another channel in each country.
     */
    fun iptvOrg(name: LiveName, places: List<LogoPlace>, epgId: String?): String? {
        var known = false
        // A channel listed under a longer name, but with no logo: a shorter name is another channel's.
        var listed = 0
        fun inPlaces(names: (String) -> List<String>): String? {
            for (place in places) if (place.name.length >= listed) for (fold in names(place.name).map(LogoKeys::fold)) {
                val records = if (fold.isEmpty() || place.wide && fold.length <= SHORT && text("o|$fold") == null) emptyList() else place.countries.mapNotNull { text("n|$it|$fold") }.distinct()
                known = known || records.isNotEmpty()
                if (records.size == 1 && records[0] != AMBIGUOUS) logo(records[0])?.let { return it } ?: run { listed = maxOf(listed, place.name.length) }
            }
            return null
        }
        inPlaces(LogoKeys::namesOf)?.let { return it }
        val folds = LogoKeys.namesOf(name.name).map(LogoKeys::fold).filter { it.isNotEmpty() }
        val byId = epgId?.let { text("i|" + it.trim().lowercase().substringBefore('@')) }
        if (byId != null && byId.substringAfter('\t') in folds) logo(byId)?.let { return it }
        if (!known) folds.firstNotNullOfOrNull { fold -> text("b|$fold")?.let(::logo) }?.let { return it }
        return inPlaces(LogoKeys::looseNamesOf)
    }

    private fun logo(record: String): String? = record.substringBefore('\t').takeIf { it.isNotEmpty() && it !in removedUrls }

    /** The countries [word], already folded, stands for as a [kind] of word; empty for any other word. */
    internal fun countriesOf(kind: String, word: String): Set<String> =
        if (word.isEmpty()) emptySet() else text("$kind|$word")?.split(' ')?.toSet().orEmpty()

    /** The picons logo for exactly this name, unless the channel is known to be from another country. */
    fun picon(name: LiveName, countries: Set<String>): String? =
        LogoKeys.namesOf(name.name).firstNotNullOfOrNull { picon(LogoKeys.fold(it), countries) }

    /** Whether [name] is one channel's and not just a word: "COMEDY" is a picons logo too, of no known country. */
    fun knowsPicon(name: LiveName): Boolean = LogoKeys.namesOf(name.name).map(LogoKeys::fold).any { fold ->
        text("p|$fold")?.let { fold.length > SHORT || it.substringAfter('\t').isNotEmpty() } == true
    }

    private fun picon(fold: String, countries: Set<String>): String? {
        val record = text("p|$fold") ?: return null
        val file = record.substringBefore('\t')
        val country = record.substringAfter('\t')
        if (country.isNotEmpty() && countries.isNotEmpty() && country !in countries) return null
        // The file is "<logo>.<variant>.<type>".
        if (file.substringBeforeLast('.').substringBeforeLast('.') in removedPicons) return null
        return picons + file
    }

    private fun text(key: String): String? {
        val at = hashes.binarySearch(hash(key))
        if (at < 0) return null
        val number = numbers[at]
        return String(texts, offsets[number], offsets[number + 1] - offsets[number], Charsets.UTF_8)
    }

    companion object {
        private const val IPTV_ORG = "iptv-org:"
        private const val PICONS = "picons:"
        private const val SHORT = 7
        private const val AMBIGUOUS = "\t?"
        internal const val MAGIC = 0x4D4C4F47

        /** [removed]: lines like "iptv-org:MBC1.ae" or "picons:mbc1", whose logos are never shown. */
        fun read(input: InputStream, removed: Set<String>): LogoIndex =
            DataInputStream(GZIPInputStream(input, BUFFER)).use { data ->
                check(data.readInt() == MAGIC) { "not a logo index" }
                val count = data.readInt()
                val hashes = LongArray(count).also { data.bytes(count * Long.SIZE_BYTES).asLongBuffer().get(it) }
                val numbers = IntArray(count).also { data.bytes(count * Int.SIZE_BYTES).asIntBuffer().get(it) }
                val values = data.readInt()
                val offsets = IntArray(values + 1).also { data.bytes(it.size * Int.SIZE_BYTES).asIntBuffer().get(it) }
                LogoIndex(hashes, numbers, offsets, data.bytes(offsets[values]).array(), removed)
            }

        private fun DataInputStream.bytes(size: Int): ByteBuffer = ByteBuffer.wrap(ByteArray(size).also(::readFully))

        /** FNV-1a, 64 bit. */
        internal fun hash(key: String): Long {
            var h = -0x340d631b7bdddcdbL
            for (b in key.toByteArray()) h = (h xor (b.toLong() and 0xFF)) * 0x100000001B3L
            return h
        }

        private const val BUFFER = 64 * 1024
    }
}
