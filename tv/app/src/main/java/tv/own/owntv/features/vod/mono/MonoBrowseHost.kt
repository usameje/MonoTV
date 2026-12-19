package tv.own.owntv.features.vod.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.components.RatingSource

/**
 * Compact Prime TV metrics for Movies & Series browse inside `MonoShell`,
 * mirroring `MonoLiveMetrics` (`216dp` start-side rail, `33dp` category rows, `300ms` hero debounce).
 */
internal object MonoBrowseMetrics {
    val CategoryRailWidth: Dp = 216.dp
    val CategoryItemHeight: Dp = 33.dp
    val CategoryItemGap: Dp = 2.dp
    val GridColumns: Int = 5
    val GridHorizontalGap: Dp = 14.dp
    val GridVerticalGap: Dp = 18.dp
    const val HeroDebounceMs: Long = 260L
    const val TopBarFadeMs: Int = 180
}

/** Host bridge passed from `MonoShell` so Movies & Series browse can auto-hide/restore `TabBar`. */
internal data class MonoBrowseHost(
    val topBar: @Composable () -> Unit,
    val onFocusBar: () -> Unit,
)

/** Debounced hero/info-strip payload for the currently focused movie or series. */
@Immutable
internal data class MonoVodHeroInfo(
    val id: Long,
    val title: String,
    val backdropUrl: String? = null,
    val posterFallbackUrl: String? = null,
    val logoUrl: String? = null,
    val year: String? = null,
    val rating: Double? = null,
    val ratingSource: RatingSource = RatingSource.PROVIDER,
    val details: List<String> = emptyList(),
    val overview: String? = null,
)

/** Computes the 2:3 poster width and height that cleanly fits [columns] inside [availableWidth]. */
internal fun monoBrowsePosterSize(
    availableWidth: Dp,
    columns: Int = MonoBrowseMetrics.GridColumns,
    gap: Dp = MonoBrowseMetrics.GridHorizontalGap,
): Pair<Dp, Dp> {
    val safeCols = columns.coerceAtLeast(1)
    val totalGap = gap * (safeCols - 1)
    val rawWidth = ((availableWidth - totalGap) / safeCols).coerceIn(104.dp, 152.dp)
    val height = rawWidth * 1.5f
    return rawWidth to height
}
