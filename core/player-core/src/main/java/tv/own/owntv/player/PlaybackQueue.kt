package tv.own.owntv.player

import androidx.core.net.toUri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tv.own.owntv.core.files.LocalFile

internal class PlaybackQueue(
    private val activeLocalFile: () -> String?,
    private val currentUrl: () -> String?,
    private val onLoadItem: (PlaylistItem) -> Unit,
    private val onQueueItemChanged: (Int) -> Unit,
    private val shuffler: (List<Int>) -> List<Int> = { it.shuffled() },
) {
    var playlist: List<PlaylistItem> = emptyList()
        private set
    var playlistIndex = 0
        private set
    // The source-level UA for the queue currently loaded (playEpisodes). Each item re-derives
    // currentUserAgent from its own headers and falls back to this.
    var queueUserAgent: String? = null
        private set

    private val _audioQueue = MutableStateFlow(AudioQueue())
    val audioQueue: StateFlow<AudioQueue> = _audioQueue.asStateFlow()
    private val _audioShuffle = MutableStateFlow(false)
    val audioShuffle: StateFlow<Boolean> = _audioShuffle.asStateFlow()
    private val _audioRepeat = MutableStateFlow(AudioRepeat.OFF)
    val audioRepeat: StateFlow<AudioRepeat> = _audioRepeat.asStateFlow()
    private var shuffledAudioOrder = emptyList<Int>()
    private val deletingFiles = mutableSetOf<String>()

    private val _nav = MutableStateFlow(NavState(false, false))
    val nav: StateFlow<NavState> = _nav.asStateFlow()

    // Title of the next queued item (in-season next episode), for the HUD's "Next episode in Ns" card.
    // Null when there's no next item (single movie, or the season's last episode).
    private val _nextUpTitle = MutableStateFlow<String?>(null)
    val nextUpTitle: StateFlow<String?> = _nextUpTitle.asStateFlow()
    private val _nextUp = MutableStateFlow<MediaMeta?>(null)
    /** The item [nextUpTitle] names. */
    val nextUp: StateFlow<MediaMeta?> = _nextUp.asStateFlow()

    val currentItem: PlaylistItem? get() = playlist.getOrNull(playlistIndex)
    val isEmpty: Boolean get() = playlist.isEmpty()
    val hasNextInPlaylist: Boolean get() = playlistIndex < playlist.size - 1

    private fun audioOrder(): List<Int> =
        if (_audioShuffle.value) shuffledAudioOrder else playlist.indices.toList()

    fun isAudioQueue(): Boolean =
        playlist.getOrNull(playlistIndex)?.meta?.kind == MediaKind.AUDIO &&
            playlist.all { it.meta.kind == MediaKind.AUDIO }

    fun clear() {
        playlist = emptyList()
        playlistIndex = 0
        updateNav()
    }

    fun prepareQueue(
        items: List<PlaylistItem>,
        startIndex: Int,
        userAgent: String?,
        preserveAudioOrder: Boolean,
    ): PlaylistItem? {
        queueUserAgent = userAgent?.takeIf { it.isNotBlank() }
        playlist = items
        playlistIndex = startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        val item = items.getOrNull(playlistIndex) ?: return null
        if (_audioShuffle.value && isAudioQueue() &&
            (shuffledAudioOrder.size != items.size || !preserveAudioOrder)
        ) {
            shuffledAudioOrder = shuffledFromCurrent()
        }
        return item
    }

    fun toggleAudioShuffle() {
        _audioShuffle.value = !_audioShuffle.value
        shuffledAudioOrder = if (_audioShuffle.value && isAudioQueue()) shuffledFromCurrent() else emptyList()
        updateNav()
    }

    /** The current track first, the rest of the queue in a random order after it. */
    private fun shuffledFromCurrent(): List<Int> =
        listOf(playlistIndex) + shuffler(playlist.indices.filterNot { it == playlistIndex })

    fun cycleAudioRepeat() {
        _audioRepeat.value = AudioRepeat.entries[(_audioRepeat.value.ordinal + 1) % AudioRepeat.entries.size]
        updateNav()
    }

    suspend fun deleteLocalFile(file: LocalFile, action: suspend () -> Boolean): Boolean {
        val path = file.location
        val opened = currentUrl()
        if (activeLocalFile() == path || opened == path ||
            (opened?.startsWith("file:") == true && opened.toUri().path == path) ||
            !deletingFiles.add(path)
        ) return false
        try {
            if (!action()) return false
            val index = playlist.indexOfFirst { it.meta.localFile?.location == path }
            if (index >= 0 && index != playlistIndex) {
                playlist = playlist.filterIndexed { i, _ -> i != index }
                shuffledAudioOrder = shuffledAudioOrder.filterNot { it == index }.map { if (it > index) it - 1 else it }
                if (playlistIndex > index) playlistIndex--
                updateNav()
            }
            return true
        } finally {
            deletingFiles.remove(path)
        }
    }

    private fun queueItemAvailable(index: Int): Boolean =
        playlist[index].meta.localFile?.location !in deletingFiles

    fun playAudioQueueItem(index: Int) {
        if (playlist.getOrNull(playlistIndex)?.meta?.kind != MediaKind.AUDIO) return
        val order = if (isAudioQueue()) audioOrder() else playlist.indices.toList()
        playlistIndex = order.getOrNull(index)?.takeIf(::queueItemAvailable) ?: return
        playCurrent()
    }

    fun next() = moveInQueue(1)

    fun previous() = moveInQueue(-1)

    private fun moveInQueue(direction: Int) {
        val audio = isAudioQueue()
        val order = (if (audio) audioOrder() else playlist.indices.toList()).filter(::queueItemAvailable)
        val candidate = order.indexOf(playlistIndex) + direction
        val target = order.getOrNull(candidate)
            ?: if (audio && _audioRepeat.value == AudioRepeat.ALL && order.size > 1) {
                if (direction > 0) order.first() else order.last()
            } else return
        playlistIndex = target
        playCurrent()
    }

    private fun playCurrent() {
        val item = playlist.getOrNull(playlistIndex) ?: return
        onLoadItem(item)
        updateNav()
        onQueueItemChanged(playlistIndex)
    }

    fun advanceAudioOnEnd() {
        audioQueueNext(audioOrder().filter(::queueItemAvailable), playlistIndex, _audioRepeat.value)?.let {
            playlistIndex = it
            playCurrent()
        }
    }

    fun updateNav() {
        val audio = isAudioQueue()
        val order = if (audio) audioOrder() else emptyList()
        val index = if (audio) order.indexOf(playlistIndex) else playlistIndex
        val size = if (audio) order.size else playlist.size
        val wraps = audio && _audioRepeat.value == AudioRepeat.ALL && size > 1
        _nav.value = NavState(index > 0 || wraps, index < size - 1 || wraps)
        val next = (if (audio) order.getOrNull(index + 1) else playlistIndex + 1)?.let { playlist.getOrNull(it)?.meta }
        _nextUp.value = next
        _nextUpTitle.value = next?.title
        _audioQueue.value = when {
            audio -> AudioQueue(order.map { playlist[it].meta }, index)
            playlist.getOrNull(playlistIndex)?.meta?.kind == MediaKind.AUDIO -> AudioQueue(playlist.map { it.meta }, index)
            else -> AudioQueue()
        }
    }
}
