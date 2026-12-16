package tv.own.owntv.debug.gallery

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.components.mono.ErrorState
import tv.own.owntv.ui.components.mono.HeroSkeleton
import tv.own.owntv.ui.components.mono.LandscapeSkeleton
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.components.mono.RowSkeleton
import tv.own.owntv.ui.components.mono.rememberHeroLayout
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The full-screen states of gallery page 2, in the order left and right step through them. */
enum class GalleryState { LOADING, EMPTY, ERROR, GRID }

/**
 * One state alone under the top bar. Left and right step to the next one: anywhere below the bar, except
 * inside the grid, where they do so only from its first and last columns.
 */
@Composable
internal fun GalleryStates(art: GalleryImages, rtl: Boolean, state: GalleryState, onState: (GalleryState) -> Unit) {
    val spacing = MonoThemeTokens.spacing
    var tab by rememberSaveable { mutableStateOf(0) }
    val selectedTab = remember { FocusRequester() }
    val content = remember { FocusRequester() }
    LaunchedEffect(state) {
        delay(200)
        runCatching { content.requestFocus() }
    }
    val rtlLayout = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Where the grid's focus is, to know when left or right would leave it.
    var column by remember { mutableIntStateOf(0) }
    var columns by remember { mutableIntStateOf(1) }
    val switching = Modifier.onPreviewKeyEvent {
        val step = when (it.key) {
            Key.DirectionRight -> if (rtlLayout) -1 else 1
            Key.DirectionLeft -> if (rtlLayout) 1 else -1
            else -> return@onPreviewKeyEvent false
        }
        if (state == GalleryState.GRID && column != if (step > 0) columns - 1 else 0) return@onPreviewKeyEvent false
        if (it.type == KeyEventType.KeyDown) {
            val all = GalleryState.entries
            onState(all[(state.ordinal + step + all.size) % all.size])
        }
        true
    }
    // A screen with nothing to press still needs somewhere for focus to be.
    val still = Modifier.focusRequester(content).focusable()

    if (state == GalleryState.LOADING) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val layout = rememberHeroLayout(maxHeight)
            Column(switching.fillMaxSize()) {
                HeroSkeleton(Modifier.height(layout.featured.dp))
                // Focus sits below the bar, so that Up can leave it.
                Column(still.fillMaxWidth().weight(1f)) {
                    RowSkeleton(5) { LandscapeSkeleton() }
                    RowSkeleton(5) { LandscapeSkeleton() }
                }
            }
            Box(Modifier.padding(top = spacing.tvSafeVertical)) {
                GalleryTabBar(rtl, tab, { tab = it }, selectedTab)
            }
        }
        return
    }
    Column(Modifier.fillMaxSize().padding(top = spacing.tvSafeVertical)) {
        GalleryTabBar(rtl, tab, { tab = it }, selectedTab)
        Box(switching.fillMaxWidth().weight(1f)) {
            when (state) {
                GalleryState.EMPTY -> Box(still.fillMaxSize(), Alignment.Center) {
                    EmptyState(
                        title = if (rtl) "لا توجد مفضلة بعد" else "No favourites yet",
                        message = if (rtl) "اضغط مطولًا على أي عنوان لإضافته" else "Hold OK on a title to add it here",
                        icon = OwnTVIcon.FAVORITE,
                    )
                }
                GalleryState.ERROR -> ErrorState(
                    title = if (rtl) "تعذر تحميل القنوات" else "Could not load channels",
                    message = if (rtl) "تحقق من الاتصال بالشبكة" else "Check the network connection",
                    modifier = Modifier.align(Alignment.Center),
                    retryLabel = if (rtl) "إعادة المحاولة" else "Retry",
                    buttonModifier = Modifier.focusRequester(content),
                )
                else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                    val gap = spacing.lg
                    val fit = ((maxWidth - spacing.tvSafeHorizontal * 2 + gap) / (CardSizes.posterWidth + gap))
                        .toInt().coerceAtLeast(1)
                    columns = fit
                    val titles = remember { films + series }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(fit),
                        modifier = Modifier.fillMaxSize().focusGroup(),
                        contentPadding = PaddingValues(
                            start = spacing.tvSafeHorizontal,
                            end = spacing.tvSafeHorizontal,
                            top = spacing.md,
                            bottom = spacing.tvSafeVertical,
                        ),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(spacing.rowGap),
                    ) {
                        itemsIndexed(titles) { index, title ->
                            PosterCard(
                                title = title.name,
                                image = art.posters[index % IMAGE_COUNT],
                                onClick = {},
                                modifier = Modifier
                                    .then(if (index == 0) Modifier.focusRequester(content) else Modifier)
                                    .onFocusChanged { if (it.isFocused) column = index % fit },
                                year = title.year,
                                rating = title.rating,
                            )
                        }
                    }
                }
            }
        }
    }
}
