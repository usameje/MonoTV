package tv.own.owntv.features.vod.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay

/** Asks for the trailer key of every hero slide, and again when the set of settled slides changes. */
@Composable
internal fun <T : Any> HeroTrailerRequests(
    slides: List<T>,
    idOf: (T) -> Long,
    settled: Set<Long>,
    note: suspend (T) -> Unit,
) {
    val settledSlides = slides.map(idOf).filter { it in settled }
    LaunchedEffect(slides, settledSlides) {
        delay(MonoBrowseMetrics.HeroDebounceMs)
        slides.forEach { note(it) }
    }
}
