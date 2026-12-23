package tv.own.owntv.core.epg

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.KoinApplication
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import tv.own.owntv.core.backup.BackupContainer
import tv.own.owntv.core.backup.BackupManager
import tv.own.owntv.core.content.SearchReader
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.dao.LiveRow
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.database.entity.ProfileSourceCrossRef
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.database.ownTVTestDatabase
import tv.own.owntv.core.di.coreModule
import tv.own.owntv.core.di.dataModule
import tv.own.owntv.core.di.databaseModule
import tv.own.owntv.core.live.GuideReader
import tv.own.owntv.core.live.LiveEpgReader
import tv.own.owntv.core.live.LiveGuideGrouping
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.LiveListAsk
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.repository.ActiveProfileSources
import tv.own.owntv.core.repository.EpgRepository
import tv.own.owntv.core.repository.SourceRepository
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sports.RoomWatchData
import tv.own.owntv.core.sync.AutoRefresh
import java.io.File

/**
 * "Use the provider's guide" held against every reader, on the app's own wiring over an in-memory database:
 * off hides the playlist's guide everywhere and asks its provider nothing, the user's own guide goes on, and
 * back on everything is there at once. Runs in this test APK's own sandbox, never on the app's data.
 */
@RunWith(AndroidJUnit4::class)
class ProviderGuideSwitchTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var app: KoinApplication
    private lateinit var db: OwnTVDatabase
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** What the provider answers, and how often it was asked. */
    @Volatile private var answer: () -> String = { """{"epg_listings":[]}""" }
    @Volatile private var asked = 0

    private val now = System.currentTimeMillis()
    private val none = SectionCustomizations()
    private lateinit var playlist: SourceEntity
    private var ownFeed = 0L
    private var userFeed = 0L

    private inline fun <reified T : Any> get(): T = app.koin.get()
    private val filter get() = get<GuideSourceFilter>()
    private val liveReader by lazy { LiveEpgReader(get(), get(), get(), get(), get(), get()) }
    private val guideReader by lazy { GuideReader(get(), get(), get(), liveReader, get()) }

    @Before
    fun setUp() = runBlocking {
        db = ownTVTestDatabase()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            asked++
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(answer().toResponseBody("text/plain".toMediaType())).build()
        }.build()
        app = koinApplication {
            allowOverride(true)
            androidContext(context)
            modules(coreModule(), databaseModule, dataModule, module {
                single { db }
                single { HttpClient(client) }
                // As the app builds it, but in a scope that ends with the test.
                single { GuideSourceFilter(db.sourceDao().observeAll(), get<EpgSourceStore>().sources, { get<EpgRepository>().guideUrls(it) }, scope) }
            })
        }
        clearFeeds()
        db.profileDao().insert(ProfileEntity(id = 1, name = "Me", avatarColor = 0))
        playlist = SourceEntity(id = 1, name = "P", type = SourceType.XTREAM, url = "http://p.test", username = "u", password = "p")
        db.sourceDao().insert(playlist)
        db.sourceDao().link(ProfileSourceCrossRef(1, 1))
        get<SettingsRepository>().setActiveProfile(1)
        val feeds = get<EpgSourceStore>()
        ownFeed = feeds.add("Own", get<EpgRepository>().guideUrls(playlist).single()).id
        userFeed = feeds.add("Mine", "http://mine.test/guide.xml").id
        db.channelDao().insertAll(
            listOf(
                ChannelEntity(id = 11, sourceId = 1, name = "One", streamUrl = "http://p.test/1", epgChannelId = "one", remoteId = "1"),
                ChannelEntity(id = 12, sourceId = 1, name = "Two", streamUrl = "http://p.test/2", epgChannelId = "two", remoteId = "2"),
            ),
        )
        db.epgDao().upsertChannels(
            listOf(
                EpgChannelEntity(sourceId = ownFeed, epgChannelId = "one", displayName = "One", iconUrl = "http://icon.test/1"),
                EpgChannelEntity(sourceId = userFeed, epgChannelId = "two", displayName = "Two", iconUrl = "http://icon.test/2"),
            ),
        )
        db.epgDao().upsertProgrammes(listOf(ownFeed to "one", userFeed to "two").flatMap { (feed, key) ->
            listOf(programme(feed, key, -HOUR / 2, "Show $key"), programme(feed, key, HOUR / 2, "Later $key"))
        })
    }

    @After
    fun tearDown() = runBlocking {
        // The app never closes its graph. Here the filter and the logos have to be done with it first.
        scope.coroutineContext.job.cancelAndJoin()
        clearFeeds()
        get<SettingsRepository>().setEpgUseLogos(ownFeed, false)
        get<SettingsRepository>().setEpgUseLogos(userFeed, false)
        app.close()
        db.close()
    }

    private suspend fun clearFeeds() = get<EpgSourceStore>().let { store -> store.getAll().forEach { store.remove(it.id) } }

    private fun programme(feed: Long, key: String, startsIn: Long, title: String) =
        EpgProgrammeEntity(sourceId = feed, epgChannelId = key, startMs = now + startsIn, stopMs = now + startsIn + HOUR, title = title)

    private suspend fun switch(on: Boolean) {
        db.sourceDao().updateUseProviderGuide(1, on)
        withTimeout(10_000) { filter.hidden.first { it.isEmpty() == on } }
    }

    private suspend fun channel(id: Long) = requireNotNull(db.channelDao().getById(id))

    /** [read] finds both guides, then only the user's own, then both again. */
    private fun follows(read: suspend () -> Set<String>) = runBlocking {
        assertEquals("on", setOf("one", "two"), read())
        switch(false)
        assertEquals("off", setOf("two"), read())
        switch(true)
        assertEquals("on again", setOf("one", "two"), read())
    }

    private fun List<String>.keys() = mapNotNullTo(HashSet()) { t -> t.substringAfterLast(' ').takeIf { it == "one" || it == "two" } }

    @Test
    fun nowAndNext() = follows { listOf(11L, 12L).mapNotNull { liveReader.nowNext(channel(it), none, 0)?.now?.title }.keys() }

    @Test
    fun theProgrammesOnNow() = follows { liveReader.nowPlayingFor(listOf(channel(11), channel(12)), none, 0).values.toList().keys() }

    @Test
    fun pastProgrammesAndTheOneAfter() {
        follows { listOf(11L, 12L).mapNotNull { liveReader.nowNextAt(channel(it), now, none, 0)?.now?.title }.keys() }
        follows { listOf(11L, 12L).mapNotNull { liveReader.programmeAfter(channel(it), now, none, 0, listOf(1L))?.title }.keys() }
        follows { listOf(11L, 12L).filter { liveReader.hasProgrammes(channel(it), none, now, now + HOUR) }.map { if (it == 11L) "x one" else "x two" }.keys() }
    }

    @Test
    fun theGuidesRows() {
        follows { listOf(11L, 12L).flatMap { id -> guideReader.row(channel(id), none, 0, now, now + HOUR).map { it.title } }.keys() }
        follows { guideReader.slice(listOf(channel(11), channel(12)), none, 0, now, now + HOUR).values.flatten().map { it.title }.keys() }
        follows { db.channelDao().channelsWithGuide(listOf(1L), guideReader.guideSourceIds(), "", 100).mapNotNullTo(HashSet()) { it.epgChannelId } }
    }

    @Test
    fun theTimetablesGroups() = follows {
        val rows = listOf(11L to "one", 12L to "two").map { (id, key) -> LiveRow(id, 1, null, "$id", key, null, key) }
        val ask = LiveListAsk(LiveKey.All, 1, listOf(1), "", SettingsRepository.SortMode.PLAYLIST, none, emptySet(), emptySet(), true, null, false)
        LiveGuideGrouping(db.liveRowDao()).split(ask, rows, 0, now - HOUR, now + HOUR, filter.hidden(), liveReader.shortGuideMayFill()).withGuide
            .mapTo(HashSet()) { if (it == 11L) "one" else "two" }
    }

    @Test
    fun matchingAndSearchAndSports() {
        follows { get<GuideCandidates>().all().mapTo(HashSet()) { it.epgChannelId } }
        follows { db.epgDao().epgIdsWithProgrammes(listOf("one", "two"), filter.hidden()).toSet() }
        val search = SearchReader(get(), get(), get(), get(), get(), get(), get(), get(), get())
        follows { search.search(1, ActiveProfileSources(1, listOf(playlist)), "Show").programmes.map { it.programme.title }.keys() }
        val sports = RoomWatchData(get(), get(), get(), get(), get(), get(), get(), get())
        follows { sports.programmes(now - HOUR, now + HOUR, now).map { it.title }.keys() }
        runBlocking {
            val before = sports.fingerprint()
            switch(false)
            assertTrue("matches found before are looked up again", before != sports.fingerprint())
        }
    }

    @Test
    fun logos() = runBlocking {
        val settings = get<SettingsRepository>()
        settings.setEpgUseLogos(ownFeed, true)
        settings.setEpgUseLogos(userFeed, true)
        EpgLogoStore.start(scope, settings, get(), get(), filter)
        suspend fun shown(keys: Set<String>) = withTimeout(10_000) { while (EpgLogoStore.icons.keys != keys) delay(20) }
        shown(setOf("one", "two"))
        switch(false)
        shown(setOf("two"))
        switch(true)
        shown(setOf("one", "two"))
    }

    @Test
    fun onlyShownFeedsAreRefreshed() = follows {
        get<AutoRefresh>().shownFeeds().mapTo(HashSet()) { if (it.id == ownFeed) "one" else "two" }
    }

    @Test
    fun offAsksTheProviderNothing() = runBlocking {
        db.epgDao().clearSource(ownFeed)
        switch(false)
        asked = 0
        assertNull(liveReader.nowNext(channel(11), none, 0)?.now)
        assertEquals(emptyList<EpgProgrammeEntity>(), guideReader.row(channel(11), none, 0, now, now + HOUR))
        assertEquals(0, asked)
        val shortGuide = liveReader.shortGuideMayFill()
        assertEquals(false, shortGuide(LiveRow(11, 1, null, "1", "One", null, "one")))
        switch(true)
        guideReader.row(channel(11), none, 0, now, now + HOUR)
        assertTrue("on, it is asked", asked > 0)
    }

    /** What the provider's short guide gave before the switch is not shown after it. */
    @Test
    fun aShortGuideReadBeforeIsLetGo() = runBlocking {
        db.epgDao().clearSource(ownFeed)
        fun coded(text: String) = android.util.Base64.encodeToString(text.toByteArray(), android.util.Base64.NO_WRAP)
        answer = {
            """{"epg_listings":[{"title":"${coded("Short")}","description":"","start_timestamp":"${(now - HOUR / 2) / 1000}","stop_timestamp":"${(now + HOUR / 2) / 1000}"}]}"""
        }
        assertEquals(1, guideReader.row(channel(11), none, 0, now, now + HOUR).size)
        assertEquals(setOf(11L), liveReader.nowPlayingFor(listOf(channel(11)), none, 0).keys)
        switch(false)
        assertEquals(0, guideReader.row(channel(11), none, 0, now, now + HOUR).size)
        assertEquals(emptySet<Long>(), liveReader.nowPlayingFor(listOf(channel(11)), none, 0).keys)
    }

    @Test
    fun aSyncKeepsASwitchChangedWhileItRan() = runBlocking {
        val list = SourceEntity(id = 2, name = "L", type = SourceType.M3U, url = "http://l.test/list.m3u")
        db.sourceDao().insert(list)
        answer = {
            runBlocking { db.sourceDao().updateUseProviderGuide(2, false) }
            "#EXTM3U url-tvg=\"http://l.test/guide.xml\"\n#EXTINF:-1 group-title=\"News\",News One\nhttp://l.test/live/1.ts\n"
        }
        get<SourceRepository>().sync(list) { }
        val after = requireNotNull(db.sourceDao().getById(2))
        assertEquals("http://l.test/guide.xml", after.epgUrl)
        assertEquals(false, after.useProviderGuide)
    }

    @Test
    fun backupsKeepTheSwitch() = runBlocking {
        val folder = File(context.cacheDir, "provider-guide-backup").apply { deleteRecursively(); mkdirs() }
        try {
            val backups = get<BackupManager>()
            suspend fun restored(file: File): Boolean? {
                backups.import(file, setOf(BackupManager.Section.SOURCES)).getOrThrow()
                return db.sourceDao().getAllOnce().singleOrNull()?.useProviderGuide
            }
            switch(false)
            val file = File(backups.export(folder, setOf(BackupManager.Section.SOURCES)).getOrThrow())
            val old = JSONObject(BackupContainer.open(file).json).apply {
                getJSONArray("sources").let { all -> for (i in 0 until all.length()) assertNotNull(all.getJSONObject(i).remove("useProviderGuide")) }
            }
            val oldFile = File(folder, "old.own").apply { writeBytes(BackupContainer.pack(BackupContainer.Payload(old.toString(), null), null)) }

            assertEquals("an old backup leaves the playlist that is here as it is", false, restored(oldFile))
            switch(true)
            assertEquals("the backup's own choice", false, restored(file))
            db.sourceDao().getAllOnce().forEach { db.sourceDao().delete(it) }
            assertEquals("a playlist the old backup brings back has it on", true, restored(oldFile))
            db.sourceDao().getAllOnce().forEach { db.sourceDao().delete(it) }
            assertEquals("a playlist the backup brings back", false, restored(file))
        } finally {
            folder.deleteRecursively()
        }
        Unit
    }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
