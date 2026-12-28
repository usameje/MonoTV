package tv.own.owntv.core.health

import java.io.IOException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.epg.EpgSource
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.repository.SourceTestResult

class ServiceCheckTest {
    private val day = 24 * 60 * 60 * 1000L
    private val now = 100 * day

    private open inner class Fake : ServiceProbes {
        var online = true
        var film: ServiceFinding = ServiceFinding.WORKS
        var answers = mapOf<Long, SourceTestResult>(1L to SourceTestResult.Ok())
        var free = 10L * 1024 * 1024 * 1024
        var asked = 0
        override suspend fun online() = online
        override suspend fun playlists() = answers.keys.map { source(it) }
        override suspend fun playlist(source: SourceEntity): SourceTestResult { asked++; return answers.getValue(source.id) }
        override suspend fun guides() = listOf(guide(-1, now))
        override suspend fun filmInfo() = film
        override suspend fun trailers(): ServiceFinding { asked++; return ServiceFinding.WORKS }
        override suspend fun subtitles(): ServiceFinding = ServiceFinding.NO_SUBTITLE_ACCOUNT
        override suspend fun skips(): ServiceFinding = ServiceFinding.WORKS
        override suspend fun freeBytes() = free
    }

    private fun source(id: Long, type: SourceType = SourceType.M3U) = SourceEntity(id = id, name = "list $id", type = type, url = "")
    private fun guide(id: Long, at: Long?, error: String? = null) = EpgSource(id, "guide", "", lastSyncAt = at, lastError = error)
    private suspend fun ServiceProbes.reports() = ServiceCheck(this) { now }.run().last()
    private fun List<ServiceReport>.of(kind: ServiceKind) = filter { it.kind == kind }.map { it.finding }

    @Test
    fun `problems come first, then what is not set up, then what works`() = runTest {
        val probes = Fake().apply { answers = mapOf(1L to SourceTestResult.Ok(), 2L to SourceTestResult.Expired(null)) }
        val states = probes.reports().map { it.state }
        assertEquals(ServiceState.PROBLEM, states.first())
        assertEquals(states.sortedBy { listOf(ServiceState.PROBLEM, ServiceState.NOT_SET_UP, ServiceState.WORKS).indexOf(it) }, states)
        assertEquals(9, states.size)
    }

    @Test
    fun `without internet nothing else on the network is asked`() = runTest {
        val probes = Fake().apply { online = false; film = ServiceFinding.SERVICE_SILENT }
        val reports = probes.reports()
        assertEquals(setOf(ServiceKind.INTERNET, ServiceKind.GUIDE, ServiceKind.STORAGE), reports.map { it.kind }.toSet())
        assertEquals(listOf(ServiceFinding.OFFLINE), reports.of(ServiceKind.INTERNET))
        assertEquals(0, probes.asked)
    }

    @Test
    fun `an answer proves the internet where the system does not`() = runTest {
        val reports = Fake().apply { online = false }.reports()
        assertEquals(listOf(ServiceFinding.WORKS), reports.of(ServiceKind.INTERNET))
        assertEquals(1, reports.of(ServiceKind.PLAYLIST).size)
    }

    @Test
    fun `an error or no answer is a silent service, and the others still report`() = runTest {
        val probes = object : Fake() {
            override suspend fun trailers(): ServiceFinding = throw IOException("no")
            override suspend fun skips(): ServiceFinding = awaitCancellation()
        }
        val reports = probes.reports()
        assertEquals(listOf(ServiceFinding.SERVICE_SILENT), reports.of(ServiceKind.TRAILERS))
        assertEquals(listOf(ServiceFinding.SERVICE_SILENT), reports.of(ServiceKind.SKIPS))
        assertEquals(listOf(ServiceFinding.WORKS), reports.of(ServiceKind.PLAYLIST))
    }

    @Test
    fun `findings arrive one by one`() = runTest {
        val sizes = ServiceCheck(Fake()) { now }.run().toList().map { it.size }
        assertEquals((1..8).toList(), sizes)
    }

    @Test
    fun `a provider's fault has no fix, a refused login has one`() {
        fun found(result: SourceTestResult?) = ServiceCheck.playlistReport(source(1), result).finding
        assertNull(found(SourceTestResult.Expired(null)).fix)
        assertNull(found(SourceTestResult.Unreachable(null)).fix)
        assertNull(found(null).fix)
        assertEquals(ServiceFix.PLAYLISTS, found(SourceTestResult.AuthFailed).fix)
    }

    @Test
    fun `retired and restored playlists are not checked`() = runTest {
        val probes = object : Fake() {
            override suspend fun playlists() = listOf(source(1, SourceType.LOCAL_BACKUP), source(2, SourceType.JELLYFIN))
        }
        assertEquals(listOf(ServiceFinding.NO_PLAYLIST), probes.reports().of(ServiceKind.PLAYLIST))
    }

    @Test
    fun `the guide's line names every feed an update helps`() {
        val report = ServiceCheck.guideReport(listOf(guide(-1, now - day), guide(-2, now - 5 * day), guide(-3, now, "x")), now)
        assertEquals(ServiceFinding.GUIDE_FAILED, report.finding)
        assertEquals(setOf(-2L, -3L), report.guides.toSet())
        assertEquals(5, report.days)
        val old = ServiceCheck.guideReport(listOf(guide(-1, null)), now)
        assertEquals(ServiceFinding.GUIDE_OLD, old.finding)
        assertNull(old.days)
        assertEquals(ServiceFinding.WORKS, ServiceCheck.guideReport(listOf(guide(-1, now - 2 * day)), now).finding)
        assertEquals(ServiceFinding.NO_GUIDE, ServiceCheck.guideReport(emptyList(), now).finding)
    }

    @Test
    fun `little space left is a problem`() {
        assertEquals(ServiceFinding.STORAGE_LOW, ServiceCheck.storageReport(ServiceCheck.LOW_BYTES - 1).finding)
        assertEquals(ServiceFinding.WORKS, ServiceCheck.storageReport(ServiceCheck.LOW_BYTES).finding)
    }

    @Test
    fun `every service that is not set up can be set up`() {
        assertTrue(ServiceFinding.entries.filter { it.state == ServiceState.NOT_SET_UP }.all { it.fix != null })
        assertFalse(ServiceFinding.entries.any { it.state == ServiceState.WORKS && it.fix != null })
    }
}
