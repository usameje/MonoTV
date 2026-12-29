package tv.own.owntv.features.profiles.gate

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tv.own.owntv.core.home.GateTitle
import tv.own.owntv.core.home.GateTitlesReader
import tv.own.owntv.ui.shared.components.ageTierOf

/** The titles behind the start screen. Without them the screen is the plain theme ground. */
class GateTitlesViewModel(private val reader: GateTitlesReader) : ViewModel() {
    private val _titles = MutableStateFlow<List<GateTitle>>(emptyList())
    val titles: StateFlow<List<GateTitle>> = _titles.asStateFlow()
    private var loading: Job? = null

    /** Read again each time the screen comes up: a title may have been hidden since, or a child's profile added. */
    fun load() {
        loading?.cancel()
        _titles.value = emptyList()
        loading = viewModelScope.launch {
            _titles.value = try {
                reader.load(::ageTierOf)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}
