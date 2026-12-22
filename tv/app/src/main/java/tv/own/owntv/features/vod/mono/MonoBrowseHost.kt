package tv.own.owntv.features.vod.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.core.live.CategoryLabels
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.LiveName
import tv.own.owntv.core.live.PlainLetters
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.HeroPageState
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.components.TechBadge
import tv.own.owntv.features.shell.ContinueActions

/** Prime Video 2-level TV browse metrics for Movies & Series inside `MonoShell`. */
internal object MonoBrowseMetrics {
    const val RowPreviewLimit: Int = 20
    const val HeroSlideCount: Int = 7
    const val MaxCachedCategoryPreviews: Int = 40
    const val PreviewConcurrency: Int = 3
    const val HeroDebounceMs: Long = 260L
    const val TopBarFadeMs: Int = 180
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
    /** OK on a Continue watching card: plays it at once. */
    val continueActions: ContinueActions,
)

/** The rail's own category name, provider tags stripped, `All` from [allLabelRes]. */
@Composable
internal fun monoVodCategoryLabel(item: LiveRailItem, allLabelRes: Int): String {
    val raw = item.displayLabel(allLabelRes)
    return remember(raw) { readVodCategory(raw).name }
}

/** The same name with the badge that tells it apart from an equal one ([vodCategoryLabels]). */
@Composable
internal fun monoVodCategory(item: LiveRailItem, allLabelRes: Int): CategoryLabel =
    item.label ?: CategoryLabel(monoVodCategoryLabel(item, allLabelRes))

/** The categories' names as Movies and Series show them, equal ones told apart by the rule of the Live list ([CategoryLabels]). */
internal fun vodCategoryLabels(names: List<String>, playlists: List<String?>): List<CategoryLabel> = CategoryLabels.of(
    names.map(::readVodCategory),
    playlists,
)

/** [ProviderTags] does not know the raised capital V (U+2C7D), so it gets the raised small one: a tag is upper case anyway. */
private fun readVodCategory(raw: String): LiveName {
    val read = ProviderTags.parse(raw.replace('\u2C7D', '\u1D5B'))
    return LiveName(PlainLetters.flat(read.name.ifBlank { raw }), listOfNotNull(read.country), read.tags, 0)
}

/** Navigation level inside the Movies or Series tab (persisted across detached Details). */
internal sealed interface MonoBrowseLevel {
    data object Hub : MonoBrowseLevel
    data class Grid(
        val key: LiveKey,
        val returnRowKey: String? = null,
        val returnCardKey: Any? = null,
        /** Counts every choice of a category: each starts at its first title. Details and Back stay in one visit. */
        val visit: Int = 0,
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
    val ageRating: String? = null,
    val overview: String? = null,
    /** Quality, CAM, HDR, audio and CC badges ([monoHeroBadges]), as Details shows them. */
    val badges: List<TechBadge> = emptyList(),
    /** Which of [details] is the genres ([monoHeroGenresIndex]). */
    val genresIndex: Int? = null,
)

/**
 * The hub hero's content for this title, so Level 2 draws it with the hub's own `BackdropHero`. The year
 * is already in [MonoVodHeroInfo.details], so it is not passed again.
 */
internal fun MonoVodHeroInfo.toHeroContent(): HeroContent = HeroContent(
    title = title,
    backdrop = backdropUrl?.takeIf { it.isNotBlank() },
    description = overview,
    rating = rating,
    ratingSource = ratingSource,
    details = details,
    ageRating = ageRating,
    logo = logoUrl?.takeIf { it.isNotBlank() },
    posterFallback = posterFallbackUrl?.takeIf { it.isNotBlank() },
    badges = badges,
    genresIndex = genresIndex,
    id = id,
    holdRoom = true,
)
