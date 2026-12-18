package tv.own.owntv.ui.shared.details

import org.json.JSONArray
import tv.own.owntv.ui.shared.format.westernDigits

private val LEADING_PIPE_TAG = Regex("""^\s*\|?\s*[A-Z0-9+]{1,8}(?:-[A-Z0-9+]{1,8}){0,3}\s*\|\s*""")
private val LEADING_COLON_TAG = Regex("""^\s*([A-Z0-9+]{1,8}(?:-[A-Z0-9+]{1,8}){0,3})\s*:\s*""")

private val SINGLE_TOKEN_COLON_TAGS: Set<String> = setOf(
    "AR", "EN", "FR", "DE", "ES", "PT", "TR", "NL", "PL", "RU", "FA", "UR", "KU",
    "EL", "RO", "SR", "HR", "BG", "SQ", "SV", "DA", "FI", "CS", "HU", "JA", "KO", "ZH",
    "TOP", "NEW", "HOT", "VIP", "VOD", "HD", "FHD", "UHD", "QHD", "SD", "HDR", "CAM",
    "RAW", "SUB", "DUB", "MULTI", "LAT", "EXT", "OSN", "MBC", "NF", "SHA", "SHAHID",
    "NETFLIX", "DISNEY", "PRIME", "APPLE", "HBO", "SHOWTIME", "STARZ",
)

/** Minimum letters/digits required to accept a stripped display title. */
private const val MIN_REMAINDER_ALNUM = 2

/**
 * Cleans residual provider tags from a display title (such as `|EN|`, `4K-OSN+:`, or `AR-SHAM:`)
 * while preserving genuine franchise colons like `NCIS: Los Angeles`.
 */
fun cleanDisplayProviderTitle(cleanedProviderTitle: String?, rawName: String): String {
    val base = cleanedProviderTitle?.takeIf { it.isNotBlank() }?.trim() ?: rawName.trim()
    var current = base
    while (true) {
        val pipeMatch = LEADING_PIPE_TAG.find(current)
        if (pipeMatch != null) {
            val next = current.substring(pipeMatch.value.length).trim()
            if (hasEnoughAlnum(next)) {
                current = next
                continue
            }
        }
        val colonMatch = LEADING_COLON_TAG.find(current)
        val tag = colonMatch?.groupValues?.getOrNull(1).orEmpty()
        if (colonMatch != null && isProviderColonTag(tag)) {
            val next = current.substring(colonMatch.value.length).trim()
            if (hasEnoughAlnum(next)) {
                current = next
                continue
            }
        }
        break
    }
    return current.ifBlank { rawName.trim() }
}

private fun isProviderColonTag(tag: String): Boolean =
    tag.any { it == '-' || it == '+' || it.isDigit() } || tag in SINGLE_TOKEN_COLON_TAGS

private fun hasEnoughAlnum(text: String): Boolean {
    var count = 0
    for (ch in text) {
        if (ch.isLetterOrDigit() && ++count >= MIN_REMAINDER_ALNUM) return true
    }
    return false
}

/**
 * Chooses the display title for details screens according to metadata mode precedence, falling back
 * to [cleanDisplayProviderTitle] instead of raw provider prefixes.
 */
fun resolveDetailsTitle(
    tmdbTitle: String?,
    cleanedProviderTitle: String?,
    rawName: String,
    tmdbWins: Boolean,
): String {
    val provider = cleanDisplayProviderTitle(cleanedProviderTitle, rawName)
    val tmdb = tmdbTitle?.takeIf { it.isNotBlank() }?.trim()
    val chosen = if (tmdbWins) tmdb ?: provider else provider.ifBlank { tmdb.orEmpty() }
    return chosen.ifBlank { rawName.trim() }
}

/** True when playback progress is partial (not completed and above zero). */
fun canResume(positionMs: Long, durationMs: Long, completed: Boolean): Boolean =
    !completed && positionMs > 0L && (durationMs <= 0L || positionMs < durationMs)

/** Remaining whole seconds (at least 60s) for an in-progress item with known duration, else null. */
fun remainingSeconds(positionMs: Long, durationMs: Long, completed: Boolean): Int? {
    if (!canResume(positionMs, durationMs, completed) || durationMs <= 0L) return null
    return ((durationMs - positionMs) / 1_000L).toInt().coerceAtLeast(60)
}

/** Progress fraction in `[0, 1]` (or `1f` when completed), or null when unstarted. */
fun progressFraction(positionMs: Long, durationMs: Long, completed: Boolean): Float? = when {
    completed -> 1f
    positionMs > 0L && durationMs > 0L -> (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    else -> null
}

/** Parses a JSON string array safely, returning an empty list on null, blank, or malformed input. */
fun parseJsonStringList(json: String?): List<String> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }
    }.getOrDefault(emptyList())
}

/** Returns up to two uppercase initials for a cast member lacking a profile photo. */
fun actorInitials(name: String): String =
    name.trim().split(' ').mapNotNull { it.firstOrNull() }.take(2).joinToString("").uppercase()

/** Returns [rating] only when finite and strictly positive, preventing `0.0` labels from rendering. */
fun positiveRatingOrNull(rating: Double?): Double? =
    rating?.takeIf { it.isFinite() && it > 0.0 }

/** Formats a compact `S# E#` badge isolated as LTR with western digits so RTL layouts never flip it. */
fun formatSeasonEpisodeBadge(season: Int, episode: Int): String =
    "\u2066S${season} E${episode}\u2069".westernDigits()

/** Joins up to [maxNames] distinct, non-blank cast names for the details summary column. */
fun formatCastSummary(names: List<String>, maxNames: Int = 4): String =
    names.asSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(maxNames.coerceAtLeast(0))
        .joinToString(", ")

/** Lightweight metadata candidate used by [rankSimilarCandidates] to rank local "More like this" items. */
data class SimilarCandidate(
    val id: Long,
    val categoryId: Long?,
    val signature: String,
    val genres: Set<String>,
    val qualityRank: Int,
    val addedAt: Long,
)

/**
 * Ranks local library candidates by shared TMDB genre overlap, same category, quality rank, and
 * recency, while excluding the target item and deduplicating matching title signatures.
 */
fun rankSimilarCandidates(
    targetId: Long,
    targetCategoryId: Long?,
    targetSignature: String,
    targetGenres: Set<String>,
    candidates: List<SimilarCandidate>,
    limit: Int = 16,
): List<Long> {
    val normalizedTargetSig = targetSignature.trim().lowercase()
    val normalizedGenres = targetGenres.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
    val scored = candidates.asSequence()
        .filter { it.id != targetId }
        .filter { cand ->
            val sig = cand.signature.trim().lowercase()
            normalizedTargetSig.isEmpty() || sig != normalizedTargetSig
        }
        .map { cand ->
            val candGenres = cand.genres.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
            val shared = if (normalizedGenres.isEmpty()) 0 else candGenres.count { it in normalizedGenres }
            val sameCategory = targetCategoryId != null && cand.categoryId == targetCategoryId
            Triple(cand, shared, sameCategory)
        }
        .filter { (_, shared, sameCategory) -> shared > 0 || sameCategory }
        .sortedWith(
            compareByDescending<Triple<SimilarCandidate, Int, Boolean>> { it.second }
                .thenByDescending { it.third }
                .thenByDescending { it.first.qualityRank }
                .thenByDescending { it.first.addedAt }
                .thenBy { it.first.id },
        )
    val seenSigs = HashSet<String>()
    val result = ArrayList<Long>(limit.coerceAtLeast(0))
    for ((cand, _, _) in scored) {
        if (result.size >= limit) break
        val sig = cand.signature.trim().lowercase()
        if (sig.isEmpty() || seenSigs.add(sig)) {
            result.add(cand.id)
        }
    }
    return result
}
