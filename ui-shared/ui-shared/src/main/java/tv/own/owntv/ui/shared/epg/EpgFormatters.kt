package tv.own.owntv.ui.shared.epg

import tv.own.owntv.ui.shared.format.westernDigits
import kotlin.math.roundToInt
import tv.own.owntv.ui.shared.components.ageTierLabel
import tv.own.owntv.ui.shared.components.ageTierOf

private const val MINUTE_MS = 60_000L
private const val LTR_ISOLATE = '\u2066'
private const val END_ISOLATE = '\u2069'
private const val FIRST_STRONG_ISOLATE = '\u2068'

/** [text] in its own direction, so a Latin title in an Arabic line does not reorder the times beside it. */
fun isolated(text: String): String = "$FIRST_STRONG_ISOLATE$text$END_ISOLATE"

/** A feed's age rating as the app's tier ("+12"), the plus on the left in every language; null when it names no age. */
fun ageText(rating: String?): String? = ageTierOf(rating)?.let { "$LTR_ISOLATE${ageTierLabel(it)}$END_ISOLATE" }

/** Where an EPG programme sits relative to the current wall clock. */
enum class EpgProgrammePhase { PAST, NOW, LATER }

/** Classifies a programme interval `[startMs, stopMs)` against [nowMs]. */
fun programmePhase(startMs: Long, stopMs: Long, nowMs: Long): EpgProgrammePhase = when {
    stopMs <= nowMs -> EpgProgrammePhase.PAST
    startMs <= nowMs -> EpgProgrammePhase.NOW
    else -> EpgProgrammePhase.LATER
}

/** Progress fraction in `[0f, 1f]` for `[startMs, stopMs)` at [nowMs], or `0f` if invalid. */
fun programmeProgress(startMs: Long, stopMs: Long, nowMs: Long): Float {
    val span = stopMs - startMs
    if (span <= 0L) return 0f
    return ((nowMs - startMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
}

/** Whole minutes left until [stopMs] from [nowMs], rounded up so the final minute reads `1`. */
fun programmeMinutesRemaining(stopMs: Long, nowMs: Long): Long =
    ((stopMs - nowMs).coerceAtLeast(0L) + MINUTE_MS - 1L) / MINUTE_MS

/** Whole minutes until [startMs] from [nowMs], rounded up. */
fun programmeMinutesUntilStart(startMs: Long, nowMs: Long): Long =
    ((startMs - nowMs).coerceAtLeast(0L) + MINUTE_MS - 1L) / MINUTE_MS

/** Whole duration in minutes for `[startMs, stopMs)`, or `null` when non-positive. */
fun programmeDurationMinutes(startMs: Long, stopMs: Long): Int? =
    ((stopMs - startMs) / MINUTE_MS).toInt().takeIf { it > 0 }

/**
 * Start, dash and end in the page's reading order (from the right in Arabic), with Western digits. Each time
 * keeps its own AM/PM mark whatever its script, so show it in text that follows the page's direction.
 */
fun formatTimeRange(startFormatted: String, stopFormatted: String): String =
    "${isolated(startFormatted.westernDigits())} – ${isolated(stopFormatted.westernDigits())}"

/** Formats a channel number with Western digits, or empty string when absent. */
fun formatChannelNumber(number: Int?): String =
    number?.toString()?.westernDigits().orEmpty()

/** Joins an optional channel number (when [showNumber] is true) and clean channel [name]. */
fun formatChannelLabel(
    number: Int?,
    showNumber: Boolean,
    name: String,
    separator: String = " · ",
): String {
    val trimmed = name.trim()
    val num = number?.takeIf { showNumber }?.toString()?.westernDigits()
    return when {
        num == null -> trimmed
        trimmed.isEmpty() -> num
        else -> "$num$separator$trimmed"
    }
}

/** Clamps a `[0.0, 1.0]` match score to an integer percentage `[0, 100]`. */
fun matchScorePercent(score: Double): Int =
    (score * 100.0).roundToInt().coerceIn(0, 100)
