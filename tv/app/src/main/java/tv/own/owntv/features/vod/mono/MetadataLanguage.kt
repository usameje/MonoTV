package tv.own.owntv.features.vod.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.koin.compose.koinInject
import tv.own.owntv.core.settings.SettingsRepository

/** The user's metadata language ("ar-EG", blank for TMDB's default), warm for every screen that picks an overview. */
internal class MetadataLanguage(settings: SettingsRepository, scope: CoroutineScope) {
    val tag: StateFlow<String> = settings.metadataConfigFlow.map { it.resolvedLanguage }.stateIn(scope, SharingStarted.Eagerly, "")
}

@Composable
internal fun currentMetadataLanguage(): String {
    val tag by koinInject<MetadataLanguage>().tag.collectAsStateWithLifecycle()
    return tag
}
