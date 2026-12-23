package tv.own.owntv.features.vod.mono

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.ChNavLimits

/**
 * The few settings the Movies and Series pages read, warm for their first frame. The settings screen's own
 * view model has them too, but building it took a third of the page's first opening.
 */
internal class MonoBrowseSettings(settings: SettingsRepository, private val scope: CoroutineScope) {
    val rememberLastMovies: StateFlow<Boolean> = settings.rememberLastMovies.warm(false)
    val rememberLastSeries: StateFlow<Boolean> = settings.rememberLastSeries.warm(false)
    val chNavEnabled: StateFlow<Boolean> = settings.chNavEnabled.warm(true)
    val chNavUpSkip: StateFlow<Int> = settings.chNavUpSkip.warm(ChNavLimits.DEFAULT_SKIP)
    val chNavDownSkip: StateFlow<Int> = settings.chNavDownSkip.warm(ChNavLimits.DEFAULT_SKIP)

    private fun <T> Flow<T>.warm(initial: T): StateFlow<T> = stateIn(scope, SharingStarted.Eagerly, initial)
}
