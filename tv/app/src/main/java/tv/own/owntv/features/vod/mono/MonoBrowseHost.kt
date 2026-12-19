package tv.own.owntv.features.vod.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.ui.components.mono.HeroPageState
import tv.own.owntv.ui.shared.components.RatingSource

/** Prime Video 2-level TV browse metrics for Movies & Series inside `MonoShell`. */
internal object MonoBrowseMetrics {
    const val GridColumns: Int = 6
    const val RowPreviewLimit: Int = 20
    const val HeroSlideCount: Int = 7
    const val MaxCachedCategoryPreviews: Int = 40
    const val PreviewConcurrency: Int = 3
    val GridHorizontalGap: Dp = 14.dp
    val GridVerticalGap: Dp = 18.dp
    const val HeroDebounceMs: Long = 260L
    const val TopBarFadeMs: Int = 180
    // The legacy side rail's own metrics (kept for the old scaffold until it goes).
    val CategoryRailWidth: Dp = 216.dp
    val CategoryItemHeight: Dp = 33.dp
    val CategoryItemGap: Dp = 2.dp
}

/** Host bridge passed from `MonoShell` so Movies & Series browse share the shell's `HeroPageState` and `TabBar`. */
internal data class MonoBrowseHost(
    val heroState: HeroPageState,
    val topBar: @Composable () -> Unit,
    val onFocusBar: () -> Unit,
    val detailsFullBleed: Boolean,
    val trailerAllowed: Boolean,
    val activeProfileId: Long?,
    val activePlaylistId: Long,
)

/** The rail's own category name, provider tags stripped, `All` from [allLabelRes]. */
@Composable
internal fun monoVodCategoryLabel(item: LiveRailItem, allLabelRes: Int): String {
    val raw = item.displayLabel(allLabelRes)
    return remember(raw) { ProviderTags.parse(raw).name.ifBlank { raw } }
}

/** Navigation level inside the Movies or Series tab (persisted across detached Details). */
internal sealed interface MonoBrowseLevel {
    data object Hub : MonoBrowseLevel
    data class Grid(
        val key: LiveKey,
        val returnRowKey: String? = null,
        val returnCardKey: Any? = null,
    ) : MonoBrowseLevel
}

/** Focused-item preview payload for Level 2's top live preview header. */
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

/** Validates a rating strictly within `(0.0, 10.0]` from either `effectiveRatingX10` or raw rating. */
internal fun monoValidRating(effectiveRatingX10: Int?, rawRating: Double?): Double? {
    val eff = effectiveRatingX10?.takeIf { it in 1..100 }?.div(10.0)
    if (eff != null) return eff
    return rawRating?.takeIf { it > 0.0 && it <= 10.0 }
}

/** Computes the 2:3 poster width and height fitting [columns] cleanly across full-width [availableWidth]. */
internal fun monoBrowsePosterSize(
    availableWidth: Dp,
    columns: Int = MonoBrowseMetrics.GridColumns,
    gap: Dp = MonoBrowseMetrics.GridHorizontalGap,
): Pair<Dp, Dp> {
    val safeCols = columns.coerceAtLeast(1)
    val totalGap = gap * (safeCols - 1)
    val rawWidth = ((availableWidth - totalGap) / safeCols).coerceIn(104.dp, 156.dp)
    return rawWidth to (rawWidth * 1.5f)
}
