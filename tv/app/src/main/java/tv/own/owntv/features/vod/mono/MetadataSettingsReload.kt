package tv.own.owntv.features.vod.mono

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import tv.own.owntv.core.metadata.MetadataConfig

/**
 * Calls [onReload] when the metadata mode or language changes, never for the initial config or for
 * unrelated edits (such as the API key). Callers clear their session caches there and let their
 * existing reload path fetch them again.
 */
internal class MetadataSettingsReload(
    config: Flow<MetadataConfig>,
    scope: CoroutineScope,
    onReload: () -> Unit,
) {
    init {
        scope.launch {
            config
                .map { it.mode to it.language }
                .distinctUntilChanged()
                .drop(1)
                .collect { onReload() }
        }
    }
}
