package tv.own.owntv.core.content

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.metadata.NameKey

class SearchMergeTest {
    private fun movie(id: Long, name: String) = MovieEntity(id = id, sourceId = 1, name = name, streamUrl = "u$id")

    private fun merge(fts: List<MovieEntity>, query: String, folded: List<MovieEntity>, limit: Int = 500) = runBlocking {
        SearchReader.mergeFolded(fts, NameKey.of(query), limit, { it.id }, SearchReader.MOVIE_ORDER) { folded }
    }

    @Test
    fun foldedRowsAreAddedWithoutDuplicates() {
        val a = movie(1, "Avatar"); val b = movie(2, "أفاتار")
        val out = merge(listOf(a), "افاتار", listOf(a, b))
        assertEquals(listOf(1L, 2L), out.map { it.id }.sorted())
    }

    @Test
    fun limitIsKept() {
        val rows = (1L..5L).map { movie(it, "Film $it") }
        assertEquals(3, merge(rows.take(2), "film", rows, limit = 3).size)
    }

    @Test
    fun emptyFoldedKeyAddsNothing() {
        val a = movie(1, "x")
        assertEquals(listOf(a), merge(listOf(a), "!!", listOf(movie(2, "y"))))
    }

    @Test
    fun foldedQueriesLikeTheStoredMatchKeyPrefix() {
        // the DAO matches matchKey at its start or at any word start, with the query folded the same way
        val cases = listOf(
            "افاتار" to "أفاتار", "المدرسه" to "المدرسة", "isparta" to "ISPARTA", "ısparta" to "İsparta",
            "uber" to "Über", "cafe" to "Café",
        )
        for ((query, title) in cases) {
            val key = NameKey.of(title)
            val q = NameKey.of(query)
            assertEquals("$query vs $title", true, key.startsWith(q) || key.contains(" $q"))
        }
    }
}
