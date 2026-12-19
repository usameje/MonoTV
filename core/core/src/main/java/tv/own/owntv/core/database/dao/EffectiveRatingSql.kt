package tv.own.owntv.core.database.dao

internal const val EFFECTIVE_RATING_ORDER_BY = "effective_rating_x10 DESC, nameKey ASC, id ASC"
internal const val MOVIE_EFFECTIVE_RATING_ORDER_BY = "m.effective_rating_x10 DESC, m.nameKey ASC, m.id ASC"
internal const val SERIES_EFFECTIVE_RATING_ORDER_BY = "s.effective_rating_x10 DESC, s.nameKey ASC, s.id ASC"

internal const val MOVIE_EFFECTIVE_RATING_UPDATE =
    "UPDATE movies SET effective_rating_x10 = :ratingX10, rating_source = :source " +
        "WHERE id = :itemId AND (effective_rating_x10 IS NOT :ratingX10 OR rating_source IS NOT :source)"

internal const val SERIES_EFFECTIVE_RATING_UPDATE =
    "UPDATE series SET effective_rating_x10 = :ratingX10, rating_source = :source " +
        "WHERE id = :itemId AND (effective_rating_x10 IS NOT :ratingX10 OR rating_source IS NOT :source)"
