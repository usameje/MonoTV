package tv.own.owntv.features.details.shared

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import tv.own.owntv.ui.components.restoreAfterDialogClose
import tv.own.owntv.ui.theme.ownTvTween

/** Which overlay of a Details page is open; at most one at a time. The second line is the series page's. */
internal enum class DetailsOverlay {
    NONE, OPTIONS, MORE, TRAILER, TMDB_NAME, DELETE_SUBS,
    SEASONS, SORT, EPISODE, EPISODE_DETAILS, WATCHED_UP_TO,
}

/** Fade time of the hero / rows swap, the backdrop and the "More" overlay. */
internal const val DETAILS_FADE_MS = 200

/**
 * A Details page's own state: which overlay is open, whether the rows have the page (the hero collapsed to
 * its compact header), what gets focus back when an overlay closes, and the related title in focus.
 */
@Stable
internal class DetailsPageState(val focus: DetailsFocus, val rows: LazyListState, private val scope: CoroutineScope) {
    var overlay by mutableStateOf(DetailsOverlay.NONE)
    var collapsed by mutableStateOf(false)

    /** The id of the Related title in focus; null anywhere else on the page. */
    var focusedRelated by mutableStateOf<Long?>(null)
    var returnFocus: FocusRequester? = null

    /** The top of the hero's three columns, in root pixels: where the scrim's dark band must start. */
    var bandTopInRoot by mutableFloatStateOf(Float.NaN)

    /** Back from a Related title opened here: that card's id, until it has focus again. */
    var pendingRelated by mutableStateOf<Long?>(null)

    fun open(which: DetailsOverlay, from: FocusRequester) {
        returnFocus = from
        overlay = which
    }

    /** Down from the hero: the two fixed states swap (fades only), then [focusFirst] moves focus into the rows. */
    fun toRows(focusFirst: () -> Unit = { runCatching { focus.firstRow.requestFocus(FocusDirection.Down) } }) {
        collapsed = true
        scope.launch {
            rows.scrollToItem(0)
            withFrameNanos { }
            focusFirst()
        }
    }

    /** Up from the first row, or Back from any row: the full hero comes back with Play in focus. */
    fun toHero() {
        collapsed = false
        focusedRelated = null
        scope.launch {
            withFrameNanos { }
            runCatching { focus.play.requestFocus() }
            rows.scrollToItem(0)
        }
    }
}

/**
 * Focus goes back to what opened an overlay; the shared helper retries each frame while the overlay's window
 * still holds focus (a slow TV drops the first requests).
 */
@Composable
internal fun DetailsOverlayReturn(page: DetailsPageState) {
    LaunchedEffect(page.overlay) {
        val target = page.returnFocus
        if (page.overlay != DetailsOverlay.NONE || target == null) return@LaunchedEffect
        restoreAfterDialogClose(target)
        page.returnFocus = null
    }
}

/**
 * The backdrop, the full [hero] and the [rows] layer, swapped by fades over the one picture, and the "More"
 * overlay on top, for the title or (series) for one episode. [focusedBackdrop] is the focused Related title's. Each layer must use the modifier it is given.
 */
@Composable
internal fun DetailsLayers(
    page: DetailsPageState,
    ownBackdrop: String?,
    focusedBackdrop: String?,
    hero: @Composable (Modifier) -> Unit,
    /** Null: the page has no rows. */
    rows: (@Composable (Modifier) -> Unit)?,
    more: @Composable () -> DetailsMoreContent,
) {
    val moreOpen = page.overlay == DetailsOverlay.MORE || page.overlay == DetailsOverlay.EPISODE_DETAILS
    val spec = ownTvTween<Float>(DETAILS_FADE_MS)
    val heroAlpha by animateFloatAsState(if (moreOpen || page.collapsed) 0f else 1f, spec)
    val rowsAlpha by animateFloatAsState(if (page.collapsed && !moreOpen) 1f else 0f, spec)
    val moreDim by animateFloatAsState(if (moreOpen) 1f else 0f, spec)
    DetailsBackdropLayer(
        rememberRestedBackdrop(ownBackdrop, page.focusedRelated, focusedBackdrop),
        fallbackUrl = ownBackdrop,
        dim = { maxOf(rowsAlpha * DetailsHeroScrim.COLLAPSED, moreDim * DetailsHeroScrim.OVERLAY) },
        bandTopInRoot = { page.bandTopInRoot },
    )
    hero(Modifier.fadeLayer { heroAlpha }.enterOnlyWhen { !page.collapsed })
    rows?.invoke(Modifier.fadeLayer { rowsAlpha }.enterOnlyWhen { page.collapsed })
    if (moreOpen) {
        val fadeIn = remember { Animatable(0f) }
        LaunchedEffect(Unit) { fadeIn.animateTo(1f, spec) }
        DetailsMoreOverlay(more(), onClose = { page.overlay = DetailsOverlay.NONE }, Modifier.fadeLayer { fadeIn.value })
    }
}

/**
 * Both layers stay composed (so Up from the first row still finds Play), but the hidden one never takes
 * focus by a D-pad search: only the page's own moves enter it, after they switched the state.
 */
private fun Modifier.enterOnlyWhen(allowed: () -> Boolean): Modifier = this
    .focusProperties { onEnter = { if (!allowed()) cancelFocusChange() } }
    .focusGroup()
