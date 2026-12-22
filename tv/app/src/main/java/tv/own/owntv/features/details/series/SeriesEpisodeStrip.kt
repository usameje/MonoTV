@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package tv.own.owntv.features.details.series

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.features.details.EPISODE_STILL_STRIP_SIZE
import tv.own.owntv.features.details.EpisodeStripCard
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.mono.ArtworkSkeleton
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.components.mono.ErrorState
import tv.own.owntv.ui.components.mono.StartAlignedBringIntoViewSpec
import tv.own.owntv.ui.components.mono.restoreFocusWhenPlaced
import tv.own.owntv.ui.shared.details.progressFraction
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The strip's focus: which episode has it, which one takes it next, and the targets around it. */
@Stable
internal class SeriesStripState(val list: LazyListState) {
    /** On the card focus enters the strip by ([entry]). */
    val card = FocusRequester()
    val season = FocusRequester()
    val sort = FocusRequester()
    val retry = FocusRequester()
    val pendingCard = FocusRequester()

    /**
     * The episode under focus. It stays set while an overlay is open or the card leaves the list (it was hidden
     * as watched), so the page knows the strip had focus; whatever else on the page takes focus clears it.
     */
    var focused by mutableStateOf<Long?>(null)

    /** The episode last under focus, where a move back up from the rows below lands. */
    var last by mutableStateOf<Long?>(null)

    /** The episode to take focus: the strip scrolls to it once and it asks for focus when placed. */
    var pending by mutableStateOf<Long?>(null)

    /** The strip's episodes as last seen, to find the neighbour of one that leaves it. */
    var shown: List<Long> = emptyList()

    /** Back from the player: the episode just played takes focus once the episodes are here. */
    var returning by mutableStateOf(false)

    fun entry(ui: SeriesEpisodesUi): Long? = last?.takeIf { id -> ui.strip.any { it.id == id } } ?: ui.seasonNext?.id

    /** The season row and the pages above it lead to the season's next-up episode, whatever was focused before. */
    fun toNextUp(ui: SeriesEpisodesUi) {
        last = null
        pending = ui.seasonNext?.id
    }
}

/** What the strip asks the page to do. */
internal class SeriesStripActions(
    val onPlay: (EpisodeEntity) -> Unit,
    val onHold: (EpisodeEntity) -> Unit,
    val onFocused: (EpisodeEntity) -> Unit,
    val onUp: () -> Unit,
    val onRetry: () -> Unit,
)

/** The least room of the strip's empty and error states: the cards'. */
private val STRIP_CARDS = CardSizes.landscapeHeight

private data object EpisodeCard

@Composable
internal fun SeriesEpisodeStrip(
    ui: SeriesEpisodesUi,
    strip: SeriesStripState,
    actions: SeriesStripActions,
    /** The show's picture for an episode without one of its own. */
    fallbackStill: String?,
) {
    val spacing = MonoThemeTokens.spacing
    StripScroll(ui, strip)
    val keys = Modifier.fillMaxWidth().onPreviewKeyEvent {
        if (it.key != Key.DirectionUp) return@onPreviewKeyEvent false
        if (it.type == KeyEventType.KeyDown) actions.onUp()
        true
    }
    when {
        ui.strip.isNotEmpty() -> EpisodeCards(ui, strip, actions, fallbackStill, keys.stripPaging(ui, strip))
        // The strip's own padding, gap and 16:9 cards, so nothing moves when they arrive.
        ui.loading -> Row(
            Modifier.wrapContentWidth(Alignment.Start, unbounded = true)
                .padding(start = spacing.tvSafeHorizontal, top = spacing.md, bottom = spacing.rowGap),
            horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        ) { repeat(6) { ArtworkSkeleton(CardSizes.landscapeWidth, CardSizes.landscapeHeight) } }
        else -> Box(
            keys.padding(horizontal = spacing.tvSafeHorizontal).padding(top = spacing.md, bottom = spacing.rowGap).heightIn(min = STRIP_CARDS),
            contentAlignment = Alignment.Center,
        ) {
            if (ui.failure != null) {
                ErrorState(
                    title = stringResource(R.string.content_no_episodes),
                    message = stringResource(R.string.content_episodes_load_failed, ui.failure),
                    retryLabel = stringResource(R.string.common_retry),
                    onRetry = actions.onRetry,
                    buttonModifier = Modifier.focusRequester(strip.retry),
                )
            } else {
                EmptyState(stringResource(R.string.content_no_episodes), seasonLabel(ui.season))
            }
        }
    }
}

/**
 * Brings the card that is to have focus into the strip, once per change: the pending one, or, while focus is
 * elsewhere, the one focus would enter by. A strip with focus follows its own cards.
 */
@Composable
private fun StripScroll(ui: SeriesEpisodesUi, strip: SeriesStripState) {
    LaunchedEffect(ui.strip, ui.seasonNext?.id, strip.pending) {
        val target = strip.pending ?: strip.entry(ui).takeIf { strip.focused == null } ?: return@LaunchedEffect
        val at = ui.strip.indexOfFirst { it.id == target }
        if (at >= 0) strip.list.scrollToItem(at)
    }
}

/** CH+ / CH- jump through a long season, by the steps set in Settings. */
@Composable
private fun Modifier.stripPaging(ui: SeriesEpisodesUi, strip: SeriesStripState): Modifier {
    val settings: SettingsViewModel = koinViewModel()
    val enabled by settings.chNavEnabled.collectAsStateWithLifecycle()
    val upSkip by settings.chNavUpSkip.collectAsStateWithLifecycle()
    val downSkip by settings.chNavDownSkip.collectAsStateWithLifecycle()
    return chNavPaging(
        enabled = enabled, upSkip = upSkip, downSkip = downSkip,
        isFocused = { strip.focused != null },
        lastIndex = { ui.strip.lastIndex },
        currentTargetIndex = { ui.strip.indexOfFirst { it.id == (strip.pending ?: strip.focused) }.coerceAtLeast(0) },
        onJumpToIndex = { at -> strip.pending = ui.strip.getOrNull(at)?.id },
    )
}

@Composable
private fun EpisodeCards(
    ui: SeriesEpisodesUi,
    strip: SeriesStripState,
    actions: SeriesStripActions,
    fallbackStill: String?,
    modifier: Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    val startPx = with(LocalDensity.current) { spacing.tvSafeHorizontal.toPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val spec = remember(startPx, rtl) { StartAlignedBringIntoViewSpec(startPx, rtl) }
    val entry = strip.entry(ui)
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
        LazyRow(
            state = strip.list,
            horizontalArrangement = Arrangement.spacedBy(spacing.lg),
            contentPadding = PaddingValues(
                start = spacing.tvSafeHorizontal, end = spacing.tvSafeHorizontal, top = spacing.md, bottom = spacing.rowGap,
            ),
            modifier = modifier
                .focusProperties { onEnter = { if (strip.pending == null) runCatching { strip.card.requestFocus() } } }
                .focusGroup(),
        ) {
            items(ui.strip, key = { it.id }, contentType = { EpisodeCard }) { episode ->
                val watched = episode.id in ui.completed
                val saved = ui.progress[episode.id]
                EpisodeStripCard(
                    seasonNumber = episode.seasonNumber,
                    episodeNumber = episode.episodeNumber,
                    stillUrl = MetadataImages.backdrop(ui.metaOf(episode)?.backdropPath, size = EPISODE_STILL_STRIP_SIZE)
                        ?: episode.imageUrl?.takeIf { it.isNotBlank() },
                    fallbackUrl = fallbackStill,
                    watched = watched,
                    progress = progressFraction(saved?.positionMs ?: 0L, saved?.durationMs ?: 0L, watched),
                    onClick = { actions.onPlay(episode) },
                    onLongClick = { actions.onHold(episode) },
                    modifier = Modifier.episodeFocus(episode, entry, strip, actions),
                )
            }
        }
    }
}

private fun Modifier.episodeFocus(episode: EpisodeEntity, entry: Long?, strip: SeriesStripState, actions: SeriesStripActions): Modifier = this
    .then(if (episode.id == entry) Modifier.focusRequester(strip.card) else Modifier)
    .restoreFocusWhenPlaced(episode.id == strip.pending, strip.pendingCard) { strip.pending = null }
    .onFocusChanged {
        if (it.hasFocus) {
            strip.focused = episode.id
            strip.last = episode.id
            actions.onFocused(episode)
        }
    }
    .onPreviewKeyEvent {
        val menu = it.type == KeyEventType.KeyDown && it.key == Key.Menu
        if (menu) actions.onHold(episode)
        menu
    }
