package tv.own.owntv.debug.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.ChannelCard
import tv.own.owntv.ui.components.mono.ContentRow
import tv.own.owntv.ui.components.mono.LandscapeCard
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.components.mono.SeeAll
import tv.own.owntv.ui.shared.brand.MonoLogo
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeId
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private class Title(val id: Int, val name: String, val year: String?, val rating: Double?)

private class Channel(val id: Int, val name: String, val programme: String?, val progress: Float?)

private fun titles(vararg names: String) = names.mapIndexed { index, name ->
    Title(
        id = index,
        name = name,
        // The third has neither, to show the empty line.
        year = if (index % 5 == 4 || index == 2) null else (2025 - index % 7).toString(),
        rating = if (index % 4 == 3 || index == 2) null else 8.9 - index % 6 * 0.6,
    )
}

private val films = titles(
    "حكاية المدينة التي لا تنام على ضفاف النهر العظيم", "The Long Road Home", "مملكة الرياح",
    "Northern Lights", "جزيرة الأحلام", "A Very Long English Film Title That Will Not Fit",
    "بيت من زجاج", "Echo Valley", "صقور الجنوب", "Paper Boats", "ليالي الحي القديم", "Glass Harbor",
    "رحلة إلى المجهول",
)

private val stills = titles(
    "الحلقة الأخيرة من موسم الخريف الطويل", "Signal Fire", "طريق الحرير", "Low Tide",
    "عائلة الحاج محمود", "The Cartographer", "ضوء في آخر الشارع", "Winter Garden",
)

private val series = titles(
    "مسلسل أيام العز والمجد في حارة الياسمين الشرقية", "يوميات طبيب في قرية بعيدة عن كل شيء",
    "أسرار البيت الكبير: الجزء الثاني", "على خطى الأجداد في صحراء الربع الخالي", "Harbor Street",
    "حين يعود الغائبون إلى ديارهم بعد سنين طويلة", "قهوة الصباح", "The Night Desk",
)

private val channels = listOf(
    Channel(0, "الأخبار الأولى", "نشرة الظهيرة مع آخر المستجدات", 0.35f),
    Channel(1, "Sports One International HD", "Championship Final: the second half, live from the stadium", 0.8f),
    Channel(2, "قناة الوثائقية العالمية", "أعماق المحيط الهادئ", 0.1f),
    Channel(3, "Cinema Gold", "Midnight Feature", 0.55f),
    Channel(4, "أطفال المستقبل", "مغامرات سلمى وياسر", 0.95f),
    Channel(5, "Nature HD", null, null),
    Channel(6, "دراما الشرق", "حلقة جديدة", 0.6f),
    Channel(7, "Music Box", "Top Twenty", 0.2f),
)

@Composable
fun GalleryScreen() {
    var theme by rememberSaveable { mutableStateOf(MonoThemeId.MIDNIGHT) }
    var dark by rememberSaveable { mutableStateOf(true) }
    var rtl by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val images by produceState<GalleryImages?>(null) {
        value = withContext(Dispatchers.Default) { generateGalleryImages(context) }
    }
    val firstCard = remember { FocusRequester() }
    val ready = images != null
    LaunchedEffect(ready) {
        if (ready) {
            delay(200)
            runCatching { firstCard.requestFocus() }
        }
    }
    val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        MonoTheme(MonoFormFactor.TV, theme, dark) {
            val spacing = MonoThemeTokens.spacing
            Box(Modifier.fillMaxSize().background(MonoThemeTokens.colors.background)) {
                val art = images ?: return@Box
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = spacing.tvSafeVertical),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    item(key = "logo") {
                        MonoLogo(width = 144.dp, modifier = Modifier.padding(horizontal = spacing.tvSafeHorizontal))
                    }
                    item(key = "controls") {
                        LazyRow(
                            modifier = Modifier.focusGroup(),
                            contentPadding = PaddingValues(horizontal = spacing.tvSafeHorizontal, vertical = spacing.xs),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            items(MonoThemeId.entries, key = { it.slug }) { id ->
                                PillButton(id.slug.replaceFirstChar(Char::uppercase), { theme = id }, primary = id == theme)
                            }
                            item(key = "dark") { PillButton(if (dark) "Dark" else "Light", { dark = !dark }) }
                            item(key = "direction") { PillButton(if (rtl) "RTL" else "LTR", { rtl = !rtl }) }
                        }
                    }
                    item(key = "films") {
                        ContentRow(
                            title = if (rtl) "أفلام أضيفت حديثًا" else "Recently added films",
                            items = films,
                            key = Title::id,
                            seeAll = SeeAll(if (rtl) "عرض الكل" else "See all", CardSizes.posterWidth, CardSizes.posterHeight) {},
                        ) { film ->
                            PosterCard(
                                title = film.name,
                                image = art.posters[film.id % IMAGE_COUNT],
                                onClick = {},
                                modifier = if (film.id == 0) Modifier.focusRequester(firstCard) else Modifier,
                                year = film.year,
                                rating = film.rating,
                            )
                        }
                    }
                    item(key = "continue") {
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
                                year = still.year,
                                rating = still.rating,
                                ratingSource = RatingSource.TMDB,
                            )
                        }
                    }
                    item(key = "channels") {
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
                                programme = channel.programme,
                                progress = channel.progress,
                            )
                        }
                    }
                    item(key = "series") {
                        ContentRow(
                            title = if (rtl) "مسلسلات عربية" else "Series",
                            items = series,
                            key = Title::id,
                        ) { show ->
                            PosterCard(
                                title = show.name,
                                image = art.posters[(show.id + 6) % IMAGE_COUNT],
                                onClick = {},
                                year = show.year,
                                rating = show.rating,
                            )
                        }
                    }
                }
            }
        }
    }
}
