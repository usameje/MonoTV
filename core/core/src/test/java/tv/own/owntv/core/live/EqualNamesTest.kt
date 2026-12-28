package tv.own.owntv.core.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.LiveRow
import tv.own.owntv.core.home.mono.VideoResolutionEntity
import tv.own.owntv.core.home.mono.VideoResolutionOrigin
import tv.own.owntv.core.settings.SettingsRepository

/** Two channels of a list with the same shown name keep the provider's quality word until their badges differ. All names are invented. */
class EqualNamesTest {
    private fun row(id: Long, name: String) = LiveRow(id, 1, 1, "r$id", name, null)
    private fun size(w: Int, h: Int) = VideoResolutionEntity(1, "LIVE", "x", w, h, VideoResolutionOrigin.PLAYBACK, 1)
    private fun ask(cust: SectionCustomizations = SectionCustomizations(), headings: Set<Long> = emptySet()) =
        LiveListAsk(LiveKey.Folder(1), 1, listOf(1), "", SettingsRepository.SortMode.PLAYLIST, cust, emptySet(), headings, false, null, false)

    private val rows = listOf(row(1, "DE| North 1 HD"), row(2, "North 1 ᶠᴴᴰ"), row(3, "North 2 HD"), row(4, "North 3"), row(5, "North 3 SD"))

    @Test
    fun `only equal names get the provider's word`() {
        assertEquals(mapOf(1L to "HD", 2L to "FHD", 5L to "SD"), EqualNames.of(ask(), rows).mapValues { it.value.word })
    }

    @Test
    fun `the word goes once all are measured and the badges differ`() {
        val first = EqualNames.of(ask(), rows).getValue(1)
        assertEquals("HD", first.wordWith(emptyMap()))
        assertEquals("one measured", "HD", first.wordWith(mapOf("1:LIVE:r1" to size(1280, 720))))
        assertEquals("the same badge", "HD", first.wordWith(mapOf("1:LIVE:r1" to size(1920, 1080), "1:LIVE:r2" to size(1920, 1080))))
        assertNull(first.wordWith(mapOf("1:LIVE:r1" to size(1280, 720), "1:LIVE:r2" to size(1920, 1080))))
    }

    @Test
    fun `a name the user typed stays as typed, and what the list does not show counts for nothing`() {
        val typed = SectionCustomizations(itemNames = mapOf("1:r3" to "North 1", "1:r2" to "Mine"))
        assertEquals(mapOf(1L to "HD", 5L to "SD"), EqualNames.of(ask(typed), rows).mapValues { it.value.word })
        val hidden = SectionCustomizations(hiddenItems = mapOf("1:r2" to "North 1"))
        assertEquals(setOf(5L), EqualNames.of(ask(hidden), rows).keys)
        assertEquals(setOf(1L, 2L), EqualNames.of(ask(headings = setOf(4)), rows).keys)
    }

    @Test
    fun `a label tells two names apart`() {
        val labelled = listOf(row(1, "PRIME: North 1 HD"), row(2, "North 1 FHD"), row(3, "PRIME: North 1 4K"))
        assertEquals(setOf(1L, 3L), EqualNames.of(ask(), labelled, setOf("PRIME")).keys)
    }

    @Test
    fun `a very long list is left alone`() {
        val long = List(EqualNames.MOST_ROWS + 1) { row(it.toLong(), "North 1 HD") }
        assertEquals(emptyMap<Long, EqualName>(), EqualNames.of(ask(), long))
    }
}
