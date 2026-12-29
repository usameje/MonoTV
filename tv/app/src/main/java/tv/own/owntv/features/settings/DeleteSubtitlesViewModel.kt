package tv.own.owntv.features.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.dao.LinkedSubtitle
import tv.own.owntv.core.subtitles.SubtitleController

/** Backs the "Delete subtitles" screen: downloaded subs per Movies/Series, with delete. */
class DeleteSubtitlesViewModel(
    private val controller: SubtitleController,
) : ViewModel() {

    enum class Section(val mediaType: String) {
        MOVIES("MOVIE"), SERIES("SERIES")
    }

    private val _items = MutableStateFlow<Map<Section, List<LinkedSubtitle>>>(emptyMap())
    val items: StateFlow<Map<Section, List<LinkedSubtitle>>> = _items.asStateFlow()

    init { refresh() }

    fun deleteOne(item: LinkedSubtitle) {
        viewModelScope.launch {
            controller.deleteCached(item.cacheId)
            refresh()
        }
    }

    fun deleteAll() {
        viewModelScope.launch { controller.deleteAllDownloads(); refresh() }
    }

    fun deleteAllMovies() {
        viewModelScope.launch { controller.deleteAllForType(Section.MOVIES.mediaType); refresh() }
    }

    fun deleteAllSeries() {
        viewModelScope.launch { controller.deleteAllForType(Section.SERIES.mediaType); refresh() }
    }

    private fun refresh() {
        viewModelScope.launch { _items.value = Section.entries.associateWith { controller.downloadsForType(it.mediaType) } }
    }
}
