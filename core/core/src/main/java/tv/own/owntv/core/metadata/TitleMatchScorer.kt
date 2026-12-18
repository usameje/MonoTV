package tv.own.owntv.core.metadata

import kotlin.math.abs

/** Shared title/year confidence used by on-demand metadata and reverse Trending matching. */
object TitleMatchScorer {
    fun score(
        query: String,
        queryYear: Int?,
        localizedTitle: String,
        originalTitle: String?,
        candidateYear: Int?,
    ): Double {
        var score = maxOf(
            titleSimilarity(query, localizedTitle),
            originalTitle?.let { titleSimilarity(query, it) } ?: 0.0,
        )
        if (queryYear != null && candidateYear != null) {
            score += when (abs(queryYear - candidateYear)) {
                0 -> 0.15
                1 -> 0.0
                else -> -0.35
            }
        }
        return score.coerceIn(0.0, 1.0)
    }

    /**
     * Titles are compared as [NameKey] words: "1917" is a word like any other, "Amélie" equals "Amelie", and
     * one title inside the other counts only as whole words ("it" is in "It Follows", not in "Titanic").
     */
    internal fun titleSimilarity(query: String, candidate: String): Double {
        val left = NameKey.of(query)
        val right = NameKey.of(candidate)
        if (left.isEmpty() || right.isEmpty()) return 0.0
        return when {
            left == right -> 1.0
            " $right ".contains(" $left ") || " $left ".contains(" $right ") -> 0.75
            else -> tokenOverlap(left, right)
        }
    }

    private fun tokenOverlap(a: String, b: String): Double {
        val left = a.split(' ').filter { it.isNotBlank() }.toSet()
        val right = b.split(' ').filter { it.isNotBlank() }.toSet()
        if (left.isEmpty() || right.isEmpty()) return 0.0
        val intersection = left.intersect(right).size.toDouble()
        return intersection / (left.size + right.size - intersection)
    }
}
