package tv.own.owntv.features.settings.page

import android.app.Application
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import tv.own.owntv.core.database.dao.EpgDao
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.epg.EpgSource
import tv.own.owntv.core.health.ServiceCheck
import tv.own.owntv.core.health.ServiceFinding
import tv.own.owntv.core.health.ServiceProbes
import tv.own.owntv.core.sync.work.EpgSyncScheduler

/** When the service check runs: with the page and when asked, and never without either. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ServiceCheckViewModelTest {
    private var asked = 0
    private var answer = CompletableDeferred(ServiceFinding.WORKS)
    private val probes = object : ServiceProbes {
        override suspend fun online() = true
        override suspend fun playlists() = emptyList<SourceEntity>()
        override suspend fun playlist(source: SourceEntity) = error("there is none")
        override suspend fun guides() = emptyList<EpgSource>()
        override suspend fun filmInfo(): ServiceFinding { asked++; return answer.await() }
        override suspend fun trailers() = ServiceFinding.WORKS
        override suspend fun subtitles() = ServiceFinding.WORKS
        override suspend fun skips() = ServiceFinding.WORKS
        override suspend fun freeBytes() = Long.MAX_VALUE
    }
    private val noDao = Proxy.newProxyInstance(EpgDao::class.java.classLoader, arrayOf(EpgDao::class.java)) { _, method, _ -> error(method.name) } as EpgDao

    @Before fun before() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun after() = Dispatchers.resetMain()

    private fun model() = ServiceCheckViewModel(ServiceCheck(probes), EpgSyncScheduler(RuntimeEnvironment.getApplication()), noDao)

    @Test
    fun `it runs with the page, not again a moment later, and again after a repair`() {
        val vm = model()
        assertEquals(0, asked)
        vm.onShown()
        assertEquals(1, asked)
        assertEquals(false, vm.ui.value.running)
        vm.onHidden()
        vm.onShown()
        assertEquals(1, asked)
        vm.onRepair()
        vm.onHidden()
        vm.onShown()
        assertEquals(2, asked)
        vm.run()
        assertEquals(3, asked)
    }

    @Test
    fun `leaving the page ends the check, and coming back asks again`() {
        answer = CompletableDeferred()
        val vm = model()
        vm.onShown()
        assertEquals(true, vm.ui.value.running)
        vm.onHidden()
        assertEquals(false, vm.ui.value.running)
        answer.complete(ServiceFinding.WORKS)
        assertEquals(emptyList<Any>(), vm.ui.value.reports)
        vm.onShown()
        assertEquals(2, asked)
    }
}
