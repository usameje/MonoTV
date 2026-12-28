package tv.own.owntv.features.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.home.foryou.channelHeroContent
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.features.live.mono.LiveChannelTile
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.vod.mono.MonoCardTraits
import tv.own.owntv.features.vod.mono.MonoVodHubViewModel
import tv.own.owntv.features.vod.mono.MonoVodModel
import tv.own.owntv.features.vod.mono.MonoVodPosterCard
import tv.own.owntv.features.vod.mono.MovieBrowseModel
import tv.own.owntv.features.vod.mono.SeriesBrowseModel
import tv.own.owntv.features.vod.mono.headerTexts
import tv.own.owntv.features.vod.mono.monoCardTraits
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.keyHint

/** A film, show or channel on a page that mixes them. The type is part of [key]: ids repeat between types. */
internal sealed interface TitleCard {
    val key: String
}

internal data class FilmCard(val movie: MovieEntity) : TitleCard {
    override val key = "film:${movie.id}"
}

internal data class ShowCard(val series: SeriesEntity) : TitleCard {
    override val key = "show:${series.id}"
}

internal data class ChannelCard(val channel: ChannelEntity, val programme: EpgProgrammeEntity? = null) : TitleCard {
    override val key = "channel:${channel.id}"
}

/** The cards and facts of the Movies and Series pages, for pages that show both kinds together. */
@Stable
internal class TitleCards(
    val films: MonoVodModel<MovieEntity>,
    val shows: MonoVodModel<SeriesEntity>,
    val filmTraits: MonoCardTraits<MovieEntity>,
    val showTraits: MonoCardTraits<SeriesEntity>,
)

@Composable
internal fun rememberTitleCards(movieVm: MovieViewModel, seriesVm: SeriesViewModel): TitleCards {
    val hub = koinViewModel<MonoVodHubViewModel>()
    val films = remember(movieVm, hub) { MovieBrowseModel(movieVm, hub) }
    val shows = remember(seriesVm, hub) { SeriesBrowseModel(seriesVm, hub) }
    val filmTraits = monoCardTraits(films)
    val showTraits = monoCardTraits(shows)
    return remember(films, shows, filmTraits, showTraits) { TitleCards(films, shows, filmTraits, showTraits) }
}

/** The poster of a film or show, with its progress bar and no text; Live's card for a channel. */
@Composable
internal fun TitleCardView(
    card: TitleCard,
    cards: TitleCards,
    now: State<Long>,
    onClick: () -> Unit,
    onHold: () -> Unit,
    /** What OK does to a film or show. */
    hint: MonoHint = MonoHint.DETAILS,
    /** What OK does to a channel. */
    channelHint: MonoHint = MonoHint.WATCH,
) {
    when (card) {
        is FilmCard -> MonoVodPosterCard(cards.filmTraits, card.movie, onClick, onHold, showMark = true, hint = hint)
        is ShowCard -> MonoVodPosterCard(cards.showTraits, card.series, onClick, onHold, showMark = true, hint = hint)
        is ChannelCard -> LiveChannelTile(
            channel = card.channel,
            programme = remember(card.programme) { card.programme?.let { XtEpgEntry(it.title, it.description, it.startMs, it.stopMs, it.id) } },
            now = now,
            favorite = false,
            width = CardSizes.liveChannelWidth,
            onClick = onClick,
            modifier = Modifier.keyHint(channelHint),
            onLongClick = onHold,
        )
    }
}

/** What the info block says about [card]; asks for the details that are not there yet. */
@Composable
internal fun titleCardContent(card: TitleCard, cards: TitleCards, now: State<Long>): HeroContent = when (card) {
    is FilmCard -> vodContent(cards.films, card.movie)
    is ShowCard -> vodContent(cards.shows, card.series)
    is ChannelCard -> channelHeroContent(
        card.channel, card.programme, now.value, LocalContext.current, stringResource(R.string.content_epg_bits_separator),
    ).copy(title = LocalChannelNames.current.of(card.channel).name, id = card.key)
}

@Composable
private fun <T : Any> vodContent(model: MonoVodModel<T>, item: T): HeroContent {
    val id = model.id(item)
    val artwork = model.artwork.collectAsStateWithLifecycle()
    val facts = model.facts.collectAsStateWithLifecycle()
    val art by remember(artwork, id) { derivedStateOf { artwork.value[id] } }
    val details by remember(facts, id) { derivedStateOf { facts.value[id] } }
    LaunchedEffect(model, id) { model.focusFacts(item) }
    // The one line of facts has room for the words alone.
    return model.hubContent(item, art, details, headerTexts(model, item)).copy(badges = emptyList())
}
