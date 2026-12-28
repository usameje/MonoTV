package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade

private data class CardPicture(val model: Any, val alignment: Alignment)

/**
 * A card's picture, filling the card. When the same card (the same [owner]) gets a better one, such as the
 * TMDB poster in place of the provider's, the old one stays until the new one is loaded: the card is never empty
 * in between. The first screen's gate waits for the one asked for.
 */
@Composable
internal fun SteadyPicture(owner: Any?, model: Any, alignment: Alignment = Alignment.Center, onError: () -> Unit) {
    val wanted = CardPicture(model, alignment)
    var drawn by remember(owner) { mutableStateOf<CardPicture?>(null) }
    // Back to the one still drawn, after a better one failed: nothing to wait for.
    val gate = rememberFirstScreenPicture(model.takeIf { drawn != wanted })
    val context = LocalContext.current
    listOfNotNull(drawn, wanted).distinct().forEach { layer ->
        key(layer) {
            // Over an old picture it stands at once: fading in would show the empty card behind the two.
            val request = remember {
                if (drawn != null && layer.model !is ImageRequest) {
                    ImageRequest.Builder(context).data(layer.model).crossfade(false).build()
                } else {
                    layer.model
                }
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = layer.alignment,
                onSuccess = {
                    if (layer == wanted) {
                        gate?.done()
                        drawn = layer
                    }
                },
                onError = {
                    if (layer == wanted) {
                        gate?.done()
                        onError()
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
