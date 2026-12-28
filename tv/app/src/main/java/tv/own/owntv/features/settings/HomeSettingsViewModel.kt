package tv.own.owntv.features.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.sync.work.CatalogSyncScheduler
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the developer page does to Home. */
class HomeSettingsViewModel(
    private val settings: SettingsRepository,
    private val sourceDao: SourceDao,
    private val syncScheduler: CatalogSyncScheduler,
) : ViewModel() {
    private val _devRebuild = MutableStateFlow(DevRebuildState.IDLE)

    /**
     * Maintainer-only ("Rebuild Now Trending" in More's developer page, compiled out unless
     * `BuildConfig.DEV_TOOLS` is set). Normal rebuilds only re-download the trending list every few
     * days; this forces one so a reported problem can be reproduced immediately. Deliberately
     * unthrottled — it never reaches a normal build, and a maintainer chasing a bug needs to be able
     * to press it as often as the bug requires.
     */
    fun rebuildTrendingNow() {
        if (_devRebuild.value != DevRebuildState.IDLE) return
        viewModelScope.launch {
            val profileId = settings.activeProfileId.first()
            val sourceIds = if (profileId < 0) emptyList() else sourceDao.sourceIdsForProfile(profileId)
            if (sourceIds.isEmpty()) return@launch
            sourceIds.forEach { syncScheduler.enqueueTrendingRefresh(it, force = true) }
            _devRebuild.value = DevRebuildState.STARTED
            delay(2_500)
            _devRebuild.value = DevRebuildState.IDLE
        }
    }

    val devRebuild: StateFlow<DevRebuildState> = _devRebuild.asStateFlow()

    enum class DevRebuildState { IDLE, STARTED }
}
