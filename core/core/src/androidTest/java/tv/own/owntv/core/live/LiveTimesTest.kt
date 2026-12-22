package tv.own.owntv.core.live

import android.os.SystemClock
import android.util.Log
import androidx.paging.PagingSource
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import tv.own.owntv.core.CorePerf
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.database.ownTVTestDatabase
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.model.SourceType

/**
 * What the Live page's parts cost on a real device, over 20,000 invented channels in 200 categories in a
 * database in memory. Not a pass or fail: read the lines with `adb logcat -s OwnTVPerf`.
 */
@RunWith(AndroidJUnit4::class)
class LiveTimesTest {

    private fun log(what: String, times: List<Long>, per: Int = 1) {
        val sorted = times.sorted()
        Log.i(CorePerf.TAG, "bench $what medianUs=${sorted[sorted.size / 2] / 1_000 / per} maxUs=${sorted.last() / 1_000 / per} runs=${times.size}")
    }

    private inline fun timed(block: () -> Unit): Long {
        val started = SystemClock.elapsedRealtimeNanos()
        block()
        return SystemClock.elapsedRealtimeNanos() - started
    }

    @Test
    fun names() {
        val kinds = mapOf<String, (String) -> String>(
            "bare" to { "North Sports $it" }, "tagged" to { "DE| North Sports $it HD" }, "raised" to { "DE| North Sports $it ᴴᴰ" },
            "decorated" to { "DE| 8K: North SP⚽RTS $it ᴴᴰ HEVC" },
        )
        repeat(3) { warm -> kinds.values.forEach { kind -> repeat(500) { val name = kind("w$warm-$it"); ProviderTags.parse(name); LiveNames.read(name) } } }
        for ((label, kind) in kinds) {
            fun names(run: Int) = List(500) { kind("$run-$it") }
            log("name_before_$label", List(6) { run -> val all = names(run); timed { all.forEach { ProviderTags.parse(it) } } }, per = 500)
            log("name_now_$label", List(6) { run -> val all = names(run); timed { all.forEach { LiveNames.read(it) } } }, per = 500)
        }
        val known = List(500) { "North Sports 0-$it" }
        log("names_500_again", List(10) { timed { known.forEach { LiveNames.read(it) } } })
    }

    @Test
    fun guideRow() {
        val row = List(120) { EpgProgrammeEntity(sourceId = 1, epgChannelId = "a", startMs = it * 3_600_000L, stopMs = (it + 1) * 3_600_000L, title = "North Report, part $it") }
        repeat(20) { row.filter(GuidePlausibility::believable) }
        log("guide_row_filter_120", List(20) { timed { assertEquals(120, row.filter(GuidePlausibility::believable).size) } })
    }

    @Test
    fun database() = runBlocking {
        val db = ownTVTestDatabase()
        val source = db.sourceDao().insert(SourceEntity(name = "Test", type = SourceType.M3U, url = "http://test"))
        val categories = db.categoryDao().insertAll(List(200) { CategoryEntity(sourceId = source, mediaType = MediaType.LIVE, name = "North $it HD", sortOrder = it) })
        List(20_000) { i ->
            val name = if (i % 25 == 0) "##### NORTH $i #####" else "DE| North Sports $i HD"
            ChannelEntity(sourceId = source, categoryId = categories[i % 200], name = name, streamUrl = "http://test/$i", remoteId = "$i", sortOrder = i)
        }.chunked(1_000).forEach { db.channelDao().insertAll(it) }
        val dao = db.channelDao()
        log("heading_query_20000", List(8) { timed { assertEquals(800, dao.observeHeadingRows(listOf(source), ChannelHeadings.SYMBOLS).first().size) } })
        log("first_page_of_category", List(20) { run ->
            timed { dao.pagingByCategory(categories[run]).load(PagingSource.LoadParams.Refresh(null, 120, false)) }
        })
        log("gate_category_reads_3", List(20) { run -> timed { repeat(3) { db.categoryDao().getById(categories[run]) } } })
        val all = db.categoryDao().observe(listOf(source), MediaType.LIVE).first()
        log("category_quality_200", List(1) { timed { assertEquals(200, ChannelQuality.ofCategories(all).size) } })
        db.close()
    }
}
