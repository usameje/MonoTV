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
     * iptv-org's logo for exactly this name in one of [countries], else for exactly this guide id with this name (its
     * country need not be known), else for a brand with one logo everywhere; null when unsure. "ITV 1 +1" is ITV 1 an
     * hour later: with no logo of its own it has ITV 1's. An event link ("beIN 2 (EVENT ONLY)") has its brand's.
     */
    fun iptvOrg(name: LiveName, countries: Set<String>, epgId: String?): String? =
        iptvOrg(LogoKeys.fold(name.name), countries, epgId)
            ?: (LogoKeys.withoutTimeshift(name.name) ?: LogoKeys.withoutEvent(name.name))?.let { iptvOrg(LogoKeys.fold(it), countries, epgId) }

    private fun iptvOrg(fold: String, countries: Set<String>, epgId: String?): String? {
        if (fold.isEmpty()) return null
        val byName = countries.mapNotNull { text("n|$it|$fold") }.distinct()
        val record = when {
            byName.size == 1 && byName[0] != AMBIGUOUS -> byName[0]
            else -> epgId?.let { text("i|" + it.trim().lowercase().substringBefore('@')) }
                ?.takeIf { it.substringAfter('\t') == fold }
                ?: if (byName.isEmpty()) text("b|$fold") else null
        }
        return record?.substringBefore('\t')?.takeIf { it.isNotEmpty() && it !in removedUrls }
    }

    /** The picons logo for exactly this name, unless the channel is known to be from another country. */
    fun picon(name: LiveName, countries: Set<String>): String? {
        val record = text("p|" + LogoKeys.fold(name.name)) ?: return null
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
