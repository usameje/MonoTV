package tv.own.owntv.core.catalog

import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.NameKey
import tv.own.owntv.core.metadata.TitleNormalizer

/** Search/display metadata derived once from the provider's untouched raw title. */
data class ProviderCatalogMetadata(
    val canonicalTitle: String,
    val titleSignature: String,
    val parsedYear: Int?,
    val language: String?,
    val qualityRank: Int,
    val capabilities: String?,
    /** The title folded for matching (never shown); see [NameKey]. */
    val matchKey: String = "",
    /** `DUBBED`, `SUBTITLED` or null (unknown). */
    val audioKind: String? = null,
    /** Language of the subtitles when [audioKind] is `SUBTITLED` and the tag says which. Not stored yet. */
    val subtitleLang: String? = null,
)

/**
 * Runs once for every film and series a sync writes — 230,000 titles for one large playlist — so it
 * runs each pattern only when the title holds the literal text that pattern needs. On a TV every
 * regex call is a trip into ICU through JNI, and those calls were most of the parse thread during an
 * import. A pattern whose text is present still decides, so the result is exactly what running every
 * pattern gives.
 */
object ProviderCatalogMetadataParser {
    /**
     * The version of the rules below. Stored in `normVersion` next to the fields they produce, so the
     * background rebuild ([CatalogNormRebuilder]) can find rows made by older rules and recompute them
     * from the raw name without a download. Any rule change bumps this together with
     * `MATCH_HEURISTICS_VERSION`; shipping the constant first (Task 24a) is what makes the change safe.
     *
     * 1 = the rules as they were before Task 24a. 2 = Task 24b: years kept in titles (`1917`, `Blade Runner
     * 2049`), colon tags only for known codes (`NCIS:` stays), `IT`/`US` as titles, Arabic/Turkish/German
     * tags, `4K-NF - Title` prefixes, dots kept in `Dr. No`, signatures from [NameKey]. 3 = Task 24c: `matchKey`,
     * `audioKind` and `subtitleLang` are stored; a bare trailing year may be at most the current year + 2.
     * 4 = Task 24e: `titleSignature` is the [NameKey] without spaces (Arabic, Turkish and accent variants share one).
     * 5 = Task 24b-fix-1: per-playlist statistical colon prefixes (`NF:`, `AMZ:`, etc.).
     * 6 = the look-alikes of "|" ([tv.own.owntv.core.metadata.BarLookalikes]) end a tag as "|" does.
     */
    const val NORM_VERSION = 6

    fun parse(
        rawName: String,
        providerYear: Int?,
        extraColonTags: Set<String> = emptySet(),
    ): ProviderCatalogMetadata {
        val t = Title(rawName)
        val parsed = TitleNormalizer.parse(rawName, providerYear, extraColonTags)
        return ProviderCatalogMetadata(
            canonicalTitle = parsed.title,
            titleSignature = NameKey.squashed(parsed.title)
                .ifBlank { "__unmatchable_${rawName.hashCode().toUInt().toString(16)}" },
            parsedYear = providerYear ?: parsed.year,
            language = parsed.language,
            qualityRank = extractQualityRank(t),
            capabilities = extractCapabilities(t).takeIf { it.isNotEmpty() }?.joinToString(" • "),
            matchKey = NameKey.of(parsed.title),
            audioKind = parsed.audioKind,
            subtitleLang = parsed.subtitleLang,
        )
    }

    /**
     * A title plus what the gates test: [folded] is the title upper-cased the way a case-insensitive
     * pattern compares it. The Kelvin sign and the long s are the only characters outside ASCII that
     * fold onto an ASCII letter (k, s), so they become K and S here; everything else that is not ASCII
     * matches no letter in these patterns.
     */
    private class Title(val raw: String) {
        val folded: String = buildString(raw.length) {
            for (c in raw) append(
                when (c) {
                    in 'a'..'z' -> c - 32
                    'K' -> 'K'
                    'ſ' -> 'S'
                    else -> c
                },
            )
        }

        fun has(vararg texts: String): Boolean = texts.any { folded.contains(it) }

        val mayHaveResolution = has("8K", "4K", "UHD", "2160P", "3840P", "FHD", "1080P", "HD", "720P", "SD")
        val mayHaveCapability = has("DOLBY", "DOVI", "DV", "HDR")
        val mayHaveAtmos = has("ATMOS")
        val mayHave71 = has("7.1", "7_1", "7 1")
        val mayHave51 = has("5.1", "5_1", "5 1")
        val mayHave20 = has("2.0", "2_0", "2 0")
        val mayHaveAudio = mayHaveAtmos || mayHave71 || mayHave51 || mayHave20 || has("5.0", "5_0", "5 0", "7.0", "7_0", "7 0")
    }

    private fun extractQualityRank(t: Title): Int = when {
        !t.mayHaveResolution -> 0
        t.has("8K") && EIGHT_K.containsMatchIn(t.raw) -> 5
        t.has("4K", "UHD", "2160P", "3840P") && UHD.containsMatchIn(t.raw) -> 4
        t.has("FHD", "1080P") && FHD.containsMatchIn(t.raw) -> 3
        t.has("HD", "720P") && HD.containsMatchIn(t.raw) -> 2
        t.has("SD") && SD.containsMatchIn(t.raw) -> 1
        else -> 0
    }

    private fun extractCapabilities(t: Title): List<String> = buildList {
        if (t.mayHaveCapability) when {
            t.has("DOLBY", "DOVI", "DV") && DOLBY_VISION.containsMatchIn(t.raw) -> add("Dolby Vision")
            t.has("HDR10+") && HDR10_PLUS.containsMatchIn(t.raw) -> add("HDR10+")
            t.has("HDR10") && HDR10.containsMatchIn(t.raw) -> add("HDR10")
            t.has("HDR") && HDR.containsMatchIn(t.raw) -> add("HDR")
        }
        if (t.mayHaveAudio) when {
            t.mayHaveAtmos && ATMOS.containsMatchIn(t.raw) -> add("Dolby Atmos")
            t.mayHave71 && SURROUND_7_1.containsMatchIn(t.raw) -> add("7.1 Audio")
            t.mayHave51 && SURROUND_5_1.containsMatchIn(t.raw) -> add("5.1 Audio")
            t.mayHave20 && STEREO_2_0.containsMatchIn(t.raw) -> add("2.0 Audio")
        }
    }

    private val EIGHT_K = Regex("""(?i)\b8K\b""")
    private val UHD = Regex("""(?i)\b(?:4K|UHD|2160P|3840P)\b""")
    private val FHD = Regex("""(?i)\b(?:FHD|1080P)\b""")
    private val HD = Regex("""(?i)\b(?:HD|720P)\b""")
    private val SD = Regex("""(?i)\bSD\b""")
    private val DOLBY_VISION = Regex("""(?i)\b(?:DOLBY\s*VISION|DOVI|DV)\b""")
    private val HDR10_PLUS = Regex("""(?i)\bHDR10\+(?!\w)""")
    private val HDR10 = Regex("""(?i)\bHDR10\b""")
    private val HDR = Regex("""(?i)\bHDR\b""")
    private val ATMOS = Regex("""(?i)\b(?:DOLBY\s*)?ATMOS\b""")
    private val SURROUND_7_1 = Regex("""(?i)(?:\b7[._ ]1\b|\bDDP?\s*7[._ ]1\b)""")
    private val SURROUND_5_1 = Regex("""(?i)(?:\b5[._ ]1\b|\bDDP?\s*5[._ ]1\b|\bAC-?3\s*5[._ ]1\b)""")
    private val STEREO_2_0 = Regex("""(?i)\b2[._ ]0\b""")
}

fun MovieEntity.withProviderCatalogMetadata(extraColonTags: Set<String> = emptySet()): MovieEntity {
    val parsed = ProviderCatalogMetadataParser.parse(name, year, extraColonTags)
    return copy(
        canonicalTitle = parsed.canonicalTitle,
        titleSignature = parsed.titleSignature,
        parsedYear = parsed.parsedYear,
        providerLanguage = parsed.language,
        qualityRank = parsed.qualityRank,
        advertisedCapabilities = parsed.capabilities,
        matchKey = parsed.matchKey,
        audioKind = parsed.audioKind,
        subtitleLang = parsed.subtitleLang,
        normVersion = ProviderCatalogMetadataParser.NORM_VERSION,
    )
}

fun SeriesEntity.withProviderCatalogMetadata(extraColonTags: Set<String> = emptySet()): SeriesEntity {
    val parsed = ProviderCatalogMetadataParser.parse(name, year, extraColonTags)
    return copy(
        canonicalTitle = parsed.canonicalTitle,
        titleSignature = parsed.titleSignature,
        parsedYear = parsed.parsedYear,
        providerLanguage = parsed.language,
        qualityRank = parsed.qualityRank,
        advertisedCapabilities = parsed.capabilities,
        matchKey = parsed.matchKey,
        audioKind = parsed.audioKind,
        subtitleLang = parsed.subtitleLang,
        normVersion = ProviderCatalogMetadataParser.NORM_VERSION,
    )
}
