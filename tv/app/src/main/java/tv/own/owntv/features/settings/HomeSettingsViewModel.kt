@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package tv.own.owntv.features.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tv.own.owntv.core.model.HomeConfig
import tv.own.owntv.core.model.HomeRow
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.dao.TrendingDao
import tv.own.owntv.core.database.entity.TrendingSnapshotEntity
import tv.own.owntv.core.sync.TrendingActivityTracker
import tv.own.owntv.core.trending.TrendingAvailability
import tv.own.owntv.core.trending.trendingAvailability
import tv.own.owntv.core.sync.work.CatalogSyncScheduler
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class HomeSettingsViewModel(
    private val settings: SettingsRepository,
    private val sourceDao: SourceDao,
    private val trendingDao: TrendingDao,
    private val trendingActivity: TrendingActivityTracker,
    private val syncScheduler: CatalogSyncScheduler,
) : ViewModel() {
    val config: StateFlow<HomeConfig> = settings.activeProfileId
        .flatMapLatest { pid -> if (pid < 0) flowOf(HomeConfig()) else settings.homeConfig(pid) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeConfig())

    private data class TrendingSettingsData(
        val sourceIds: Set<Long> = emptySet(),
        val states: List<TrendingSnapshotEntity> = emptyList(),
        val metadataEnabled: Boolean = true,
    )

    private val trendingData = combine(settings.activeProfileId, settings.metadataConfigFlow) { profileId, metadata ->
        profileId to metadata.enabled
    }.flatMapLatest { (profileId, metadataEnabled) ->
        if (profileId < 0) {
            flowOf(TrendingSettingsData(metadataEnabled = metadataEnabled))
        } else {
            flow {
                val sourceIds = sourceDao.sourceIdsForProfile(profileId).toSet()
                if (sourceIds.isEmpty()) {
                    emit(TrendingSettingsData(metadataEnabled = metadataEnabled))
                } else {
                    emitAll(
                        trendingDao.observeStatesForSources(sourceIds.toList()).map { states ->
                            TrendingSettingsData(sourceIds, states, metadataEnabled)
                        },
                    )
                }
            }
        }
    }

    val trendingAvailability: StateFlow<TrendingAvailability> = combine(trendingData, trendingActivity.active) { data, active ->
        trendingAvailability(
            states = data.states,
            metadataEnabled = data.metadataEnabled,
            building = active.keys.any { it in data.sourceIds },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrendingAvailability.WaitingForSync)

    private val _devRebuild = MutableStateFlow(DevRebuildState.IDLE)

    /**
     * Maintainer-only ("Rebuild Now Trending" in Home settings, compiled out unless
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

    fun setRowHidden(row: HomeRow, hidden: Boolean) {
        updateConfig { config -> config.copy(hidden = if (hidden) config.hidden + row else config.hidden - row) }
    }

    private fun updateConfig(transform: (HomeConfig) -> HomeConfig) {
        viewModelScope.launch {
            val pid = settings.activeProfileId.first()
            if (pid < 0) return@launch
            settings.updateHomeConfig(pid) { current -> transform(current) }
        }
    }
}
