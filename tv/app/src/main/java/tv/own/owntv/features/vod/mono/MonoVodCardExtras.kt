package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** A card on screen this long is worth a TMDB lookup; one scrolled past is not. */
private const val ARTWORK_REQUEST_DELAY_MS = 300L

/** Asks for [item]'s TMDB pictures while its card is on screen and [needed]. */
@Composable
internal fun <T : Any> MonoArtworkRequest(cards: MonoCardTraits<T>, item: T, needed: Boolean) {
    val id = cards.id(item)
    LaunchedEffect(id, needed) {
        if (!needed) return@LaunchedEffect
        delay(ARTWORK_REQUEST_DELAY_MS)
        cards.requestArtwork(item)
    }
}

/** "Hold OK for more options" over the first card ever focused, for as long as it keeps the focus. */
@Composable
internal fun MonoHoldHint(focused: Boolean, claim: () -> Boolean, modifier: Modifier = Modifier) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(focused) { show = focused && claim() }
    if (!show) return
    Box(
        modifier
            .padding(6.dp)
            .background(MonoThemeTokens.colors.popupSurface, MonoThemeTokens.shapes.small)
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        MonoText(
            text = stringResource(R.string.browse_hold_ok_hint),
            style = MonoThemeTokens.typography.meta,
            color = MonoThemeTokens.colors.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 3,
        )
    }
}
