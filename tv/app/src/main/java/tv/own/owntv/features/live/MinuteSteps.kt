package tv.own.owntv.features.live

internal const val MINUTES_PER_DAY = 24 * 60
private const val SHORT_STEP = 5
private const val HELD_STEP = 15
private const val LONG_HELD_STEP = 60

/** Key repeats after which a held arrow goes faster: about half a second, then two seconds. */
private const val HELD_AFTER = 8
private const val LONG_HELD_AFTER = 24

/** The time of day after one arrow press: five minutes, more the longer the key is held, around midnight and on. */
internal fun steppedMinute(minuteOfDay: Int, direction: Int, repeats: Int): Int {
    val step = when {
        repeats < HELD_AFTER -> SHORT_STEP
        repeats < LONG_HELD_AFTER -> HELD_STEP
        else -> LONG_HELD_STEP
    }
    return Math.floorMod(minuteOfDay + direction * step, MINUTES_PER_DAY)
}

/** From one time of day to the next [endMin]; the same time means a whole day. */
internal fun lengthMinutes(startMin: Int, endMin: Int): Int =
    Math.floorMod(endMin - startMin, MINUTES_PER_DAY).let { if (it == 0) MINUTES_PER_DAY else it }
