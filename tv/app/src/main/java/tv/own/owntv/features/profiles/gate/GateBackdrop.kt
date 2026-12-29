package tv.own.owntv.features.profiles.gate

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import tv.own.owntv.core.home.GateTitle
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.animationsOn
import tv.own.owntv.ui.theme.ownTvTween

private const val FADE_MS = 400
private const val CHANGE_MS = 9_000L

/** Which title's picture is on the start screen, and which one is on its way. */
@Stable
internal class GateShow(private val titles: List<GateTitle>) {
    /** The picture on screen; the words are [title]'s. */
    var picture by mutableStateOf<GateTitle?>(null)
        private set
    var incoming by mutableStateOf<GateTitle?>(null)
        private set

    /** The title the words speak of: the new one as soon as its picture begins to show. */
    var title by mutableStateOf<GateTitle?>(null)
        private set

    /** Whether [incoming]'s picture came; null while it is loading. */
    private var arrived by mutableStateOf<Boolean?>(null)
    val alpha = Animatable(0f)
    private val broken = mutableSetOf<GateTitle>()

    fun onPicture(of: GateTitle, loaded: Boolean) {
        if (of == incoming) arrived = loaded
    }

    /** Shows the next title whose picture loads. False when there is none left to show. */
    suspend fun next(fade: androidx.compose.animation.core.AnimationSpec<Float>?): Boolean {
        while (true) {
            val title = nextGateTitle(titles, picture, broken) ?: return false
            arrived = null
            alpha.snapTo(0f)
            incoming = title
            if (snapshotFlow { arrived }.first { it != null } == true) {
                this.title = title
                if (fade != null) alpha.animateTo(1f, fade)
                picture = title
                incoming = null
                return true
            }
            broken += title
            incoming = null
        }
    }
}

/** The title after [current] in [titles], round and round, without the [broken] ones; null when there is no other. */
internal fun nextGateTitle(titles: List<GateTitle>, current: GateTitle?, broken: Set<GateTitle>): GateTitle? {
    val at = titles.indexOf(current)
    return (1..titles.size).map { titles[(at + it) % titles.size] }.firstOrNull { it != current && it !in broken }
}

/** Loads the first picture, then changes it slowly while the screen is in use, unless [hold] or animations are off. */
@Composable
internal fun rememberGateShow(titles: List<GateTitle>, hold: Boolean): GateShow {
    val show = remember(titles) { GateShow(titles) }
    val animate = animationsOn
    val fade = ownTvTween<Float>(FADE_MS)
    val held by rememberUpdatedState(hold)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(show, animate) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var more = show.picture != null || show.next(fade.takeIf { animate })
            while (more && animate) {
                delay(CHANGE_MS)
                // Held: the title stays, and has its full time again afterwards.
                if (held) snapshotFlow { held }.first { !it } else more = show.next(fade)
            }
        }
    }
    return show
}

/** The picture behind the start screen, darkened where names and words stand. Nothing at all until one is there. */
@Composable
internal fun GateBackdrop(show: GateShow, modifier: Modifier = Modifier) {
    val page = MonoThemeTokens.colors.background
    Box(modifier.fillMaxSize()) {
        listOfNotNull(show.picture, show.incoming).forEach { title ->
            key(title) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (title == show.picture) 1f else show.alpha.value }) {
                    GatePicture(title, show::onPicture)
                    Box(Modifier.fillMaxSize().gateScrim(page))
                }
            }
        }
    }
}

@Composable
private fun GatePicture(title: GateTitle, onPicture: (GateTitle, Boolean) -> Unit) {
    val context = LocalContext.current
    val request = remember(title, context) {
        ImageRequest.Builder(context)
            .data(MetadataImages.backdrop(title.backdropPath, size = "w1280"))
            .crossfade(false)
            // Screen-sized pictures: only the ones on screen are kept.
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onSuccess = { onPicture(title, true) },
        onError = { onPicture(title, false) },
        modifier = Modifier.fillMaxSize(),
    )
}

/** Dark behind the names at the start side and behind the title in the lower end corner; the rest stays clear. */
private fun Modifier.gateScrim(page: Color): Modifier = drawWithCache {
    val rtl = layoutDirection == LayoutDirection.Rtl
    val clear = page.copy(alpha = 0f)
    val side = Brush.horizontalGradient(
        0f to page.copy(alpha = 0.94f),
        0.25f to page.copy(alpha = 0.88f),
        0.44f to page.copy(alpha = 0.68f),
        0.70f to clear,
        startX = if (rtl) size.width else 0f,
        endX = if (rtl) 0f else size.width,
    )
    val corner = Brush.radialGradient(
        0f to page.copy(alpha = 0.90f),
        0.55f to page.copy(alpha = 0.72f),
        1f to clear,
        center = Offset(if (rtl) 0f else size.width, size.height),
        radius = size.width * 0.62f,
    )
    onDrawBehind {
        drawRect(side)
        drawRect(corner)
    }
}
