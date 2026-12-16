package tv.own.owntv.debug.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.ChannelSkeleton
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.components.mono.ErrorState
import tv.own.owntv.ui.components.mono.LandscapeSkeleton
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.components.mono.PosterSkeleton
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeId
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** How the gallery opens. adb sets it with extras, so a screenshot needs no remote presses. */
data class GalleryStart(
    val theme: MonoThemeId = MonoThemeId.MIDNIGHT,
    val dark: Boolean = true,
    val rtl: Boolean = false,
    val states: Boolean = false,
)

@Composable
fun GalleryScreen(start: GalleryStart = GalleryStart()) {
    var theme by rememberSaveable { mutableStateOf(start.theme) }
    var dark by rememberSaveable { mutableStateOf(start.dark) }
    var rtl by rememberSaveable { mutableStateOf(start.rtl) }
    var states by rememberSaveable { mutableStateOf(start.states) }
    val context = LocalContext.current
    val images by produceState<GalleryImages?>(null) {
        value = withContext(Dispatchers.Default) { generateGalleryImages(context) }
    }
    val retry = remember { FocusRequester() }
    val ready = images != null
    LaunchedEffect(ready, states) {
        if (ready && states) {
            delay(200)
            runCatching { retry.requestFocus() }
        }
    }
    val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        MonoTheme(MonoFormFactor.TV, theme, dark) {
            val spacing = MonoThemeTokens.spacing
            Box(Modifier.fillMaxSize().background(MonoThemeTokens.colors.background)) {
                val art = images ?: return@Box
                // Both pages end with it: theme, light or dark, direction and the other page.
                val controls: @Composable () -> Unit = {
                    LazyRow(
                        modifier = Modifier.focusGroup(),
                        contentPadding = PaddingValues(horizontal = spacing.tvSafeHorizontal, vertical = spacing.md),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        item(key = "page") {
                            PillButton(if (states) "Home page" else "States page", { states = !states })
                        }
                        item(key = "dark") { PillButton(if (dark) "Dark" else "Light", { dark = !dark }) }
                        item(key = "direction") { PillButton(if (rtl) "RTL" else "LTR", { rtl = !rtl }) }
                        items(MonoThemeId.entries, key = { it.slug }) { id ->
                            PillButton(id.slug.replaceFirstChar(Char::uppercase), { theme = id }, primary = id == theme)
                        }
                    }
                }
                if (states) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = spacing.tvSafeVertical),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        item(key = "states") { States(rtl, retry) }
                        item(key = "skeletons") { Skeletons() }
                        item(key = "controls") { controls() }
                    }
                } else {
                    GalleryHome(art, rtl, controls)
                }
            }
        }
    }
}

/** The loading state of each card, a row of each. */
@Composable
private fun Skeletons() {
    val spacing = MonoThemeTokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.lg)) {
        SkeletonRow(6) { PosterSkeleton() }
        SkeletonRow(4) { LandscapeSkeleton() }
        SkeletonRow(5) { ChannelSkeleton() }
    }
}

@Composable
private fun SkeletonRow(count: Int, card: @Composable () -> Unit) {
    val spacing = MonoThemeTokens.spacing
    Row(
        Modifier.horizontalScroll(rememberScrollState(), enabled = false).padding(horizontal = spacing.tvSafeHorizontal),
        horizontalArrangement = Arrangement.spacedBy(spacing.lg),
    ) {
        repeat(count) { card() }
    }
}

/** An empty and a failed screen, side by side. */
@Composable
private fun States(rtl: Boolean, retry: FocusRequester) {
    Row(Modifier.fillMaxWidth()) {
        EmptyState(
            title = if (rtl) "لا توجد مفضلة بعد" else "No favourites yet",
            message = if (rtl) "اضغط مطولًا على أي عنوان لإضافته" else "Hold OK on a title to add it here",
            modifier = Modifier.weight(1f),
            icon = OwnTVIcon.FAVORITE,
        )
        ErrorState(
            title = if (rtl) "تعذر تحميل القنوات" else "Could not load channels",
            message = if (rtl) "تحقق من الاتصال بالشبكة" else "Check the network connection",
            modifier = Modifier.weight(1f),
            retryLabel = if (rtl) "إعادة المحاولة" else "Retry",
            buttonModifier = Modifier.focusRequester(retry),
        )
    }
}
