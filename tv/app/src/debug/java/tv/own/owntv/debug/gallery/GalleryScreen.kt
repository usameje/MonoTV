package tv.own.owntv.debug.gallery

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeId
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** How the gallery opens. adb sets it with extras, so a screenshot needs no remote presses. */
data class GalleryStart(
    val theme: MonoThemeId = MonoThemeId.MIDNIGHT,
    val dark: Boolean = true,
    val rtl: Boolean = false,
    /** The full-screen state to open on, or null for the home page. */
    val state: GalleryState? = null,
)

@Composable
fun GalleryScreen(start: GalleryStart = GalleryStart()) {
    var theme by rememberSaveable { mutableStateOf(start.theme) }
    var dark by rememberSaveable { mutableStateOf(start.dark) }
    var rtl by rememberSaveable { mutableStateOf(start.rtl) }
    var page by rememberSaveable { mutableStateOf(start.state) }
    var watching by rememberSaveable { mutableStateOf(true) }
    val context = LocalContext.current
    val images by produceState<GalleryImages?>(null) {
        value = withContext(Dispatchers.Default) { generateGalleryImages(context) }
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
                        item(key = "page") { PillButton("States page", { page = GalleryState.LOADING }) }
                        item(key = "watching") {
                            PillButton(if (watching) "Continue: on" else "Continue: off", { watching = !watching })
                        }
                        item(key = "dark") { PillButton(if (dark) "Dark" else "Light", { dark = !dark }) }
                        item(key = "direction") { PillButton(if (rtl) "RTL" else "LTR", { rtl = !rtl }) }
                        items(MonoThemeId.entries, key = { it.slug }) { id ->
                            PillButton(id.slug.replaceFirstChar(Char::uppercase), { theme = id }, primary = id == theme)
                        }
                    }
                }
                val state = page
                if (state == null) {
                    GalleryHome(art, rtl, watching, controls)
                } else {
                    BackHandler { page = null }
                    GalleryStates(art, rtl, state) { page = it }
                }
            }
        }
    }
}
