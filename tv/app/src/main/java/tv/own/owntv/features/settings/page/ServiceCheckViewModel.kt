package tv.own.owntv.features.settings.page

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.database.dao.EpgDao
import tv.own.owntv.core.health.ServiceCheck
import tv.own.owntv.core.health.ServiceReport
import tv.own.owntv.core.health.inOrder
import tv.own.owntv.core.sync.work.EpgSyncScheduler

/** The findings of the service check, and whether it, or the guide's update it started, still runs. */
internal data class ServicesUi(
    val reports: List<ServiceReport> = emptyList(),
    val running: Boolean = false,
    val updatingGuide: Boolean = false,
)

/** The service check of "Fix problems". It runs when the page is opened and when the user asks, and stops with the page. */
internal class ServiceCheckViewModel(
    private val check: ServiceCheck,
    private val guideSync: EpgSyncScheduler,
    private val epgDao: EpgDao,
) : ViewModel() {
    private val _ui = MutableStateFlow(ServicesUi())
    val ui: StateFlow<ServicesUi> = _ui.asStateFlow()

    private var job: Job? = null
    private var shown = false

    /** When the last whole check ended; null once something was opened that may have changed the answers. */
    private var doneAt: Long? = null

    /** The page is on the screen: ask, unless it did so a moment ago. */
    fun onShown() {
        shown = true
        val at = doneAt
        if (at == null || SystemClock.elapsedRealtime() - at > FRESH_MS) run()
    }

    /** Nothing is asked behind the user's back. */
    fun onHidden() {
        shown = false
        job?.cancel()
        _ui.update { it.copy(running = false) }
    }

    /** The user goes to repair something, so the answers count no longer. */
    fun onRepair() { doneAt = null }

    fun run() {
        job?.cancel()
        doneAt = null
        _ui.update { it.copy(running = true) }
        job = viewModelScope.launch {
            var last = emptyList<ServiceReport>()
            check.run().collect { now ->
                last = now
                _ui.update { it.copy(reports = now.over(it.reports)) }
            }
            doneAt = SystemClock.elapsedRealtime()
            _ui.update { it.copy(reports = last, running = false) }
        }
    }

    /** Updates the guide feeds [ids] in the background, then asks again if the page is still open. */
    fun updateGuide(ids: List<Long>) {
        if (_ui.value.updatingGuide) return
        _ui.update { it.copy(updatingGuide = true) }
        doneAt = null
        viewModelScope.launch {
            ids.forEach { guideSync.enqueueSync(it, "service_check", epgDao.countForSources(listOf(it))) }
            ids.forEach { id ->
                withTimeoutOrNull(START_MS) { guideSync.observeSync(id).first { it.isActive } }
                guideSync.observeSync(id).first { !it.isActive }
            }
            _ui.update { it.copy(updatingGuide = false) }
            if (shown) run()
        }
    }

    private companion object {
        const val FRESH_MS = 5 * 60 * 1000L
        const val START_MS = 5_000L
    }
}

/** The new findings, and the [old] ones that have not been asked again yet: a second check does not empty the page. */
internal fun List<ServiceReport>.over(old: List<ServiceReport>): List<ServiceReport> {
    val asked = map { it.key }.toSet()
    return (this + old.filter { it.key !in asked }).inOrder()
}
