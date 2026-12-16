package tv.own.owntv.debug.gallery

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import java.util.Date
import kotlinx.coroutines.delay
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.ChannelCard
import tv.own.owntv.ui.components.mono.ContentRow
import tv.own.owntv.ui.components.mono.HeroCarousel
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.HeroPage
import tv.own.owntv.ui.components.mono.HeroPageState
import tv.own.owntv.ui.components.mono.LandscapeCard
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.components.mono.SeeAll
import tv.own.owntv.ui.components.mono.TabBar
import tv.own.owntv.ui.components.mono.TabBarWeather
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.format.formatCount

/** The sample home page: the bar, the hero and the rows. */
@Composable
internal fun GalleryHome(art: GalleryImages, rtl: Boolean, controls: @Composable () -> Unit) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(0) }
    val state = remember { HeroPageState() }
    // Read only by the bar's clock.
    val time = produceState("") {
        while (true) {
            value = DateFormat.getTimeFormat(context).format(Date())
            delay(1_000)
        }
    }
    LaunchedEffect(state) {
        delay(200)
        runCatching { state.play.requestFocus() }
    }
    val samples = remember(art, rtl) { HeroSamples(art, rtl) }
    fun Modifier.describes(content: HeroContent) = onFocusChanged { if (it.hasFocus) state.onCardFocused(content) }

    HeroPage(
        state = state,
        topBar = {
            TabBar(
                tabs = if (rtl) arabicTabs else englishTabs,
                selected = tab,
                onSelect = { tab = it },
                searchLabel = if (rtl) "بحث" else "Search",
                onSearch = {},
                profileLabel = if (rtl) "الملف الشخصي" else "Profile",
                onProfile = {},
                clock = { time.value },
                weather = TabBarWeather(OwnTVIcon.SUN, "24°"),
                selectedTab = state.selectedTab,
                downTarget = state.play,
            )
        },
        hero = { modifier ->
            HeroCarousel(
                slides = samples.slides,
                state = state,
                playLabel = if (rtl) "تشغيل" else "Play",
                onPlay = {},
                detailsLabel = if (rtl) "التفاصيل" else "Details",
                onDetails = {},
                modifier = modifier,
            )
        },
    ) {
        row("continue") {
            ContentRow(
                title = if (rtl) "متابعة المشاهدة" else "Continue watching",
                items = stills,
                key = Title::id,
                seeAll = SeeAll(if (rtl) "عرض الكل" else "See all", CardSizes.landscapeWidth, CardSizes.landscapeHeight) {},
            ) { still ->
                LandscapeCard(
                    title = still.name,
                    image = art.stills[still.id % IMAGE_COUNT],
                    onClick = {},
                    modifier = Modifier.describes(samples.watching(still)),
                    year = still.year,
                    rating = still.rating,
                    ratingSource = RatingSource.TMDB,
                )
            }
        }
        row("films") {
            ContentRow(
                title = (if (rtl) "أفلام أضيفت حديثًا · " else "Recently added films · ") + formatCount(1284),
                items = films,
                key = Title::id,
                seeAll = SeeAll(if (rtl) "عرض الكل" else "See all", CardSizes.posterWidth, CardSizes.posterHeight) {},
            ) { film ->
                PosterCard(
                    title = film.name,
                    image = art.posters[film.id % IMAGE_COUNT],
                    onClick = {},
                    modifier = Modifier.describes(samples.film(film)),
                    year = film.year,
                    rating = film.rating,
                )
            }
        }
        row("channels") {
            ContentRow(
                title = if (rtl) "القنوات المفضلة" else "Favourite channels",
                items = channels,
                key = Channel::id,
            ) { channel ->
                ChannelCard(
                    name = channel.name,
                    // One without a logo, to show the fallback.
                    // And one in white ink and one in black, which need a plate in light and dark themes.
                    logo = when (channel.id) {
                        1 -> art.whiteLogo
                        3 -> art.darkLogo
                        5 -> null
                        else -> art.logos[channel.id % IMAGE_COUNT]
                    }?.toURI()?.toString(),
                    onClick = {},
                    modifier = Modifier.describes(samples.channel(channel)),
                    programme = channel.programme,
                    progress = channel.progress,
                )
            }
        }
        row("series") {
            ContentRow(
                title = if (rtl) "مسلسلات عربية" else "Series",
                items = series,
                key = Title::id,
            ) { show ->
                PosterCard(
                    title = show.name,
                    image = art.posters[(show.id + 6) % IMAGE_COUNT],
                    onClick = {},
                    modifier = Modifier.describes(samples.film(show)),
                    year = show.year,
                    rating = show.rating,
                )
            }
        }
        row("controls", controls)
    }
}

/** What the hero says about each sample. */
private class HeroSamples(private val art: GalleryImages, private val rtl: Boolean) {
    private val story = if (rtl) arabicStory else englishStory
    private val genre = if (rtl) "دراما" else "Drama"
    private val duration = if (rtl) "١ س ٥٢ د" else "1h 52m"

    private fun backdrop(index: Int) = art.backdrops[index % art.backdrops.size].toURI().toString()

    val slides = films.take(6).map { film(it) }

    fun film(title: Title) = HeroContent(
        title = title.name,
        backdrop = backdrop(title.id),
        description = story,
        year = title.year,
        rating = title.rating,
        details = listOf(duration, genre),
    )

    fun watching(title: Title) = film(title).copy(
        ratingSource = RatingSource.TMDB,
        backdrop = art.stills[title.id % IMAGE_COUNT].toURI().toString(),
        details = listOf(duration, genre, if (rtl) "بقي ٣٨ د" else "38m left"),
        progress = 0.65f,
    )

    /** Channels have no backdrop: the plain page. */
    fun channel(channel: Channel) = HeroContent(
        title = channel.name,
        backdrop = null,
        description = channel.programme,
        details = if (channel.programme == null) emptyList() else listOf("20:00 – 21:00"),
        progress = channel.progress,
    )
}
