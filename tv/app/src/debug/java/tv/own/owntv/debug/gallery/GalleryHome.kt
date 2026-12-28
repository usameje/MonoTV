package tv.own.owntv.debug.gallery

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import java.util.Calendar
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
import tv.own.owntv.ui.components.mono.SeeAll
import tv.own.owntv.ui.components.mono.TabBar
import tv.own.owntv.ui.components.mono.TabBarWeather
import tv.own.owntv.ui.components.mono.WeatherOutlineIcon
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.format.formatClock
import tv.own.owntv.ui.shared.format.formatCount
import tv.own.owntv.ui.shared.format.westernDigits

@Composable
internal fun GalleryTabBar(
    rtl: Boolean,
    tab: Int,
    onSelect: (Int) -> Unit,
    selectedTab: FocusRequester,
    downTarget: FocusRequester? = null,
) {
    val context = LocalContext.current
    // Read only by the bar's clock.
    val time = produceState("") {
        while (true) {
            value = formatClock(context, System.currentTimeMillis())
            delay(1_000)
        }
    }
    TabBar(
        tabs = if (rtl) arabicTabs else englishTabs,
        selected = tab,
        onSelect = onSelect,
        searchLabel = if (rtl) "بحث" else "Search",
        onSearch = {},
        profileLabel = if (rtl) "الملف الشخصي" else "Profile",
        onProfile = {},
        clock = { time.value },
        weather = {
            TabBarWeather(OwnTVIcon.SUN, "7°", if (rtl) "7° إيسن" else "7° Essen") {
                WeatherOutlineIcon("partlyDay", MonoThemeTokens.colors.onSurfaceMuted, it)
            }
        },
        selectedTab = selectedTab,
        downTarget = downTarget,
    )
}

/** The sample home page: the bar, the hero and the rows. */
@Composable
internal fun GalleryHome(
    art: GalleryImages,
    rtl: Boolean,
    /** False to see the next row take an empty Continue watching's place. */
    watching: Boolean,
    controls: @Composable () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(0) }
    val state = remember { HeroPageState() }
    LaunchedEffect(state) {
        delay(200)
        runCatching { state.play.requestFocus() }
    }
    val context = LocalContext.current
    val samples = remember(art, rtl, context) { HeroSamples(art, rtl, context) }
    fun Modifier.describes(content: HeroContent) = onFocusChanged { if (it.hasFocus) state.onCardFocused(content) }

    HeroPage(
        state = state,
        topBar = {
            GalleryTabBar(rtl, tab, { tab = it }, state.selectedTab, state.play)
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
        row("continue", visible = watching && stills.isNotEmpty()) {
            ContentRow(
                title = if (rtl) "متابعة المشاهدة" else "Continue watching",
                items = stills,
                key = Title::id,
                seeAll = seeAll(rtl),
            ) { still ->
                LandscapeCard(
                    title = still.name,
                    image = samples.wide(still),
                    onClick = {},
                    modifier = Modifier.describes(samples.watching(still)),
                    poster = samples.poster(still),
                )
            }
        }
        row("films") {
            ContentRow(
                title = (if (rtl) "أفلام أضيفت حديثًا · " else "Recently added films · ") + formatCount(1284).westernDigits(),
                items = films,
                key = Title::id,
                seeAll = seeAll(rtl),
            ) { film ->
                LandscapeCard(
                    title = film.name,
                    image = samples.wide(film),
                    onClick = {},
                    modifier = Modifier.describes(samples.card(film)),
                    poster = samples.poster(film),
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
                    // And one in white ink and one in black, the second of which needs a plate.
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
                LandscapeCard(
                    title = show.name,
                    image = samples.wide(show),
                    onClick = {},
                    modifier = Modifier.describes(samples.card(show)),
                    poster = samples.poster(show),
                )
            }
        }
        row("controls", content = controls)
    }
}

private fun seeAll(rtl: Boolean) =
    SeeAll(if (rtl) "عرض الكل" else "See all", CardSizes.landscapeWidth, CardSizes.landscapeHeight, onClick = {}, count = 1383)

/** What the cards show and the hero says about each sample. */
private class HeroSamples(private val art: GalleryImages, private val rtl: Boolean, context: Context) {
    private val story = if (rtl) arabicStory else englishStory
    private val genre = if (rtl) "دراما" else "Drama"
    private val duration = if (rtl) "1 س 52 د" else "1h 52m"

    private fun backdrop(index: Int) = GALLERY_PHOTOS[index % GALLERY_PHOTOS.size]

    // Programme times as the clock writes them, in the device's 12 or 24 hour setting.
    private val onAir = listOf(20, 21).joinToString(" – ") { hour ->
        val time = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
        }
        formatClock(context, time.timeInMillis)
    }

    // Rows mix the three kinds of card: a wide picture, only a poster, and no picture at all.
    fun wide(title: Title): Any? = if (title.id % 4 == 0 || title.id % 4 == 3) backdrop(title.id) else null

    fun poster(title: Title): Any? = if (title.id % 4 == 1) art.posters[title.id % IMAGE_COUNT] else null

    /** A title as its card describes it: with no wide picture there is no backdrop either. */
    fun card(title: Title) = film(title).copy(backdrop = wide(title))

    val slides = films.take(6).map { film(it) }

    fun film(title: Title) = HeroContent(
        title = title.name,
        backdrop = backdrop(title.id),
        description = story,
        rating = title.rating,
        details = listOfNotNull(title.year, duration, genre),
    )

    fun watching(title: Title) = film(title).copy(
        ratingSource = RatingSource.TMDB,
        backdrop = wide(title),
        details = listOfNotNull(title.year, duration, if (rtl) "بقي 38 د" else "38m left", genre),
        progress = 0.65f,
    )

    /** Channels have no backdrop: the plain page. */
    fun channel(channel: Channel) = HeroContent(
        title = channel.name,
        backdrop = null,
        description = channel.programme,
        details = if (channel.programme == null) emptyList() else listOf(onAir),
        progress = channel.progress,
    )
}
