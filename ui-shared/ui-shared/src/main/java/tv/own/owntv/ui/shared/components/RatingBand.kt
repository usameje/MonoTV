package tv.own.owntv.ui.shared.components

import androidx.compose.ui.graphics.Color
import kotlin.math.roundToInt
import tv.own.owntv.ui.shared.theme.RatingScale

/** Score bands: below 5, 5 to 6.4, 6.5 to 7.4, 7.5 to 8.4, and 8.5 and up (judged as shown, to one decimal). */
enum class RatingBand { POOR, FAIR, AVERAGE, GOOD, EXCELLENT }

/** The band of a score; [score] is rounded to one decimal first so it agrees with the text shown. */
fun ratingBand(score: Double): RatingBand {
    val x10 = (score * 10).roundToInt()
    return when {
        x10 < 50 -> RatingBand.POOR
        x10 < 65 -> RatingBand.FAIR
        x10 < 75 -> RatingBand.AVERAGE
        x10 < 85 -> RatingBand.GOOD
        else -> RatingBand.EXCELLENT
    }
}

/** The theme's colour for a [band]. */
fun RatingScale.colorOf(band: RatingBand): Color = when (band) {
    RatingBand.POOR -> poor
    RatingBand.FAIR -> fair
    RatingBand.AVERAGE -> average
    RatingBand.GOOD -> good
    RatingBand.EXCELLENT -> excellent
}
