package tv.own.owntv.features.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.theme.UiZoom

/**
 * The first-run display-size step: interface zoom, before the rest of setup.
 *
 * It is the same stored setting the Settings page edits, so a choice made here is the
 * app's from then on. Writes land in DataStore immediately — [MainActivity] scales `LocalDensity`
 * from it, which is what makes the step's sample text resize as the user presses.
 */
class DisplaySizeViewModel(private val settings: SettingsRepository) : ViewModel() {

    val uiZoomPercent: StateFlow<Int> = settings.uiZoomPercent
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), settings.defaultUiZoom)

    /**
     * The full [UiZoom.MIN]..[UiZoom.MAX] range, exactly as Settings offers it. Stepping below
     * [UiZoom.LOW_RAM_WARN] is gated by the same accept-the-risk warning — the screen owns
     * that prompt, this only writes what the user settled on.
     */
    fun setZoom(percent: Int) = viewModelScope.launch {
        settings.setUiZoomPercent(UiZoom.clamp(percent))
    }

    fun reset() = viewModelScope.launch {
        settings.setUiZoomPercent(settings.defaultUiZoom)
    }
}
