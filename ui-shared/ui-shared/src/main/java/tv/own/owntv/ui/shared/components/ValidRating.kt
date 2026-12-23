package tv.own.owntv.ui.shared.components

/** A score is shown only when it is a finite number in (0, 10]. */
fun validRatingOrNull(rating: Double?): Double? = rating?.takeIf { it.isFinite() && it > 0.0 && it <= 10.0 }
