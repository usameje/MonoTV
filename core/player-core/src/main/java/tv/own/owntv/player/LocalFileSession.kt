package tv.own.owntv.player

import java.io.Closeable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tv.own.owntv.core.download.RemoteFileRelay
import tv.own.owntv.core.files.LocalFileProgress
import tv.own.owntv.core.files.LocalFileProgressStore

internal class LocalFileSession(
    private val scope: CoroutineScope,
    private val localProgress: LocalFileProgressStore?,
    private val contentFds: ContentFds?,
    private val currentMeta: () -> MediaMeta,
    private val durationMs: () -> Long,
    private val positionMs: () -> Long,
    private val playbackStarted: () -> Boolean,
    private val onMain: (() -> Unit) -> Unit,
    private val saveProgress: ((LocalFileProgress) -> Unit)? = localProgress?.let { store -> { store.enqueue(it) } },
    private val openRelay: (url: String, onUnavailable: (RelayHandle) -> Unit) -> RelayHandle? = ::openRemoteRelay,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    internal interface RelayHandle : Closeable {
        val url: String
    }

    private val _activeLocalFile = MutableStateFlow<String?>(null)
    val activeLocalFile: StateFlow<String?> = _activeLocalFile.asStateFlow()
    private var localProgressJob: Job? = null
    private var savedLocalPosition: Long? = null
    var localExoStarted = false
    private var fileRelay: RelayHandle? = null

    fun saveLocalPosition() {
        val save = saveProgress ?: return
        val meta = currentMeta()
        val file = meta.localFile?.takeIf { it.location == _activeLocalFile.value } ?: return
        val profile = meta.localProfileId?.takeIf { it >= 0 } ?: return
        val size = file.sizeBytes ?: return
        val length = durationMs()
        if (length <= 0 || (!playbackStarted() && !localExoStarted)) return
        val position = positionMs().coerceIn(0, length)
        if (savedLocalPosition == position) return
        savedLocalPosition = position
        val progress = LocalFileProgress(profile, file.location, size, position, length, nowMs())
        save(progress)
    }

    fun trackLocalFile(meta: MediaMeta) {
        saveLocalPosition()
        localProgressJob?.cancel()
        savedLocalPosition = null
        localExoStarted = false
        _activeLocalFile.value = meta.localFile?.location
        localProgressJob = if (saveProgress != null && meta.localProfileId != null) scope.launch {
            while (true) {
                delay(10_000)
                saveLocalPosition()
            }
        } else null
    }

    fun openRelayFor(url: String, onUnreachable: () -> Unit): Boolean {
        fileRelay?.close()
        fileRelay = null
        if (RemoteFileRelay.isRemote(url)) {
            fileRelay = openRelay(url) { failed ->
                onMain {
                    if (fileRelay === failed) onUnreachable()
                }
            }
            if (fileRelay == null) return false
        }
        return true
    }

    fun sourceUrl(url: String): String =
        if (RemoteFileRelay.isRemote(url)) requireNotNull(fileRelay).url else url

    fun playableUrl(url: String): String =
        contentFds?.playable(sourceUrl(url)) ?: sourceUrl(url)

    fun stop() {
        fileRelay?.close()
        fileRelay = null
        saveLocalPosition()
        localProgressJob?.cancel()
        _activeLocalFile.value = null
    }

    fun release() {
        fileRelay?.close()
        fileRelay = null
        saveLocalPosition()
        _activeLocalFile.value = null
        contentFds?.release()
    }

    companion object {
        private fun openRemoteRelay(url: String, onUnavailable: (RelayHandle) -> Unit): RelayHandle? =
            runCatching {
                var handle: RelayHandle? = null
                val relay = RemoteFileRelay.open(url) { handle?.let(onUnavailable) }
                object : RelayHandle {
                    override val url: String = relay.url
                    override fun close() = relay.close()
                }.also { handle = it }
            }.getOrNull()
    }
}
