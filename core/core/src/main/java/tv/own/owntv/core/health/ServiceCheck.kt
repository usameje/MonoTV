package tv.own.owntv.core.health

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.epg.EpgSource
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.repository.SourceTestResult

/** The questions [ServiceCheck] asks. Each may throw; that counts as no answer. */
interface ServiceProbes {
    /** Whether the system itself says that the internet is reached. */
    suspend fun online(): Boolean
    suspend fun playlists(): List<SourceEntity>
    suspend fun playlist(source: SourceEntity): SourceTestResult
    suspend fun guides(): List<EpgSource>
    suspend fun filmInfo(): ServiceFinding
    suspend fun trailers(): ServiceFinding
    suspend fun subtitles(): ServiceFinding
    suspend fun skips(): ServiceFinding
    suspend fun freeBytes(): Long
}

/**
 * Asks every service once whether it works. It runs only when it is called, writes nothing and never opens a stream.
 */
class ServiceCheck(private val probes: ServiceProbes, private val now: () -> Long = System::currentTimeMillis) {

    /** The findings so far, more with every answer. The flow ends when all have answered. */
    fun run(): Flow<List<ServiceReport>> = channelFlow {
        val found = mutableListOf<ServiceReport>()
        val lock = Mutex()
        suspend fun report(vararg reports: ServiceReport) = lock.withLock {
            found += reports
            send(found.inOrder())
        }
        // Film information is asked first: its answer also proves the internet where the system has not.
        val filmInfo = finding { probes.filmInfo() }
        val online = answer { probes.online() } == true || filmInfo == ServiceFinding.WORKS
        report(ServiceReport(ServiceKind.INTERNET, if (online) ServiceFinding.WORKS else ServiceFinding.OFFLINE))
        launch { report(guideReport(answer { probes.guides() }.orEmpty(), now())) }
        launch { answer { probes.freeBytes() }?.let { report(storageReport(it)) } }
        // Without internet all the others would only repeat the same problem.
        if (!online) return@channelFlow
        report(ServiceReport(ServiceKind.FILM_INFO, filmInfo))
        launch { report(ServiceReport(ServiceKind.TRAILERS, finding { probes.trailers() })) }
        launch { report(ServiceReport(ServiceKind.SUBTITLES, finding { probes.subtitles() })) }
        launch { report(ServiceReport(ServiceKind.SKIPS, finding { probes.skips() })) }
        val playlists = answer { probes.playlists() }.orEmpty().filter { it.type != SourceType.LOCAL_BACKUP && it.type != SourceType.JELLYFIN }
        if (playlists.isEmpty()) report(ServiceReport(ServiceKind.PLAYLIST, ServiceFinding.NO_PLAYLIST))
        playlists.forEach { source -> launch { report(playlistReport(source, answer { probes.playlist(source) })) } }
    }

    private suspend fun finding(ask: suspend () -> ServiceFinding): ServiceFinding = answer(ask) ?: ServiceFinding.SERVICE_SILENT

    private suspend fun <T> answer(ask: suspend () -> T): T? = try {
        withTimeoutOrNull(ANSWER_MS) { ask() }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    companion object {
        /** How long a service may take before it counts as silent. */
        const val ANSWER_MS = 20_000L
        const val GUIDE_OLD_DAYS = 3
        const val LOW_BYTES = 500L * 1024 * 1024
        private const val DAY_MS = 24 * 60 * 60 * 1000L

        internal fun playlistReport(source: SourceEntity, result: SourceTestResult?): ServiceReport = ServiceReport(
            kind = ServiceKind.PLAYLIST,
            finding = when (result) {
                is SourceTestResult.Ok -> ServiceFinding.WORKS
                is SourceTestResult.Expired -> ServiceFinding.PLAYLIST_ENDED
                SourceTestResult.AuthFailed -> ServiceFinding.PLAYLIST_REFUSED
                is SourceTestResult.Unreachable, null -> ServiceFinding.PLAYLIST_SILENT
            },
            sourceId = source.id,
            name = source.name,
        )

        /** One line for all guide feeds: the worst of them, and every feed an update would help. */
        internal fun guideReport(guides: List<EpgSource>, now: Long): ServiceReport {
            if (guides.isEmpty()) return ServiceReport(ServiceKind.GUIDE, ServiceFinding.NO_GUIDE)
            fun days(guide: EpgSource): Int? = guide.lastSyncAt?.let { ((now - it) / DAY_MS).toInt().coerceAtLeast(0) }
            val failed = guides.filter { it.lastError != null }
            val old = guides.filter { guide -> days(guide).let { it == null || it >= GUIDE_OLD_DAYS } }
            val bad = (failed + old).distinctBy { it.id }
            if (bad.isEmpty()) return ServiceReport(ServiceKind.GUIDE, ServiceFinding.WORKS)
            val oldest = if (old.any { it.lastSyncAt == null }) null else old.mapNotNull(::days).maxOrNull()
            return ServiceReport(
                ServiceKind.GUIDE,
                if (failed.isNotEmpty()) ServiceFinding.GUIDE_FAILED else ServiceFinding.GUIDE_OLD,
                guides = bad.map { it.id },
                days = oldest,
            )
        }

        internal fun storageReport(freeBytes: Long): ServiceReport = ServiceReport(
            ServiceKind.STORAGE,
            if (freeBytes < LOW_BYTES) ServiceFinding.STORAGE_LOW else ServiceFinding.WORKS,
            freeBytes = freeBytes,
        )
    }
}
