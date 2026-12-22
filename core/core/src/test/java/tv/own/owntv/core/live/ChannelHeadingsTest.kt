package tv.own.owntv.core.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Dividers become headings; anything in doubt stays a channel. All names are invented. */
class ChannelHeadingsTest {

    private fun heading(name: String, title: String) = assertEquals(name, title, ChannelHeadings.titleOf(name))
    private fun channel(name: String) = assertNull(name, ChannelHeadings.titleOf(name))

    @Test
    fun framedNamesAreHeadings() {
        heading("##### NORTH SPORTS #####", "NORTH SPORTS")
        heading("=== Kids ===", "Kids")
        heading("★ ★ ★ Cinema ★ ★ ★", "Cinema")
        heading("- - - - News - - - -", "News")
        heading("►►► Films ◄◄◄", "Films")
        heading("DE| ##### SPORT #####", "SPORT")
        heading("  *** 24/7 ***  ", "24/7")
        heading("═══ رياضة ═══", "رياضة")
    }

    @Test
    fun aStrongStartIsEnough() {
        heading("###### DOCUMENTARY", "DOCUMENTARY")
        heading("━━━━━━ Music", "Music")
        channel("***** Hotel TV")
        channel("#### Four")
    }

    @Test
    fun aPureLineIsADivider() {
        heading("━━━━━━━━", "")
        heading("# # # # #", "")
        channel("####")
    }

    @Test
    fun everythingElseIsAChannel() {
        listOf(
            "#1 Hits", "News -- Live", "## North 1 ##", "North 1 ####", "North 1", "", "   ", "24", "+18 Films",
            "*Star* TV", "-1 Kelvin", "##=== Mixed ===##", "|UK| North 1", "UK: North 1",
            "##### " + "long ".repeat(12) + "#####",
        ).forEach(::channel)
    }

    private var nextId = 0L
    private fun entries(category: Long?, vararg names: String, isChannel: Boolean = false) =
        names.map { HeadingCandidate(++nextId, category, it, isChannel) }

    private fun shaped(count: Int) = Array(count) { "*** North ${it + 1} ***" }

    @Test
    fun aFewDividersInALongCategoryAreHeadings() {
        val found = ChannelHeadings.select(entries(1, "##### A #####", "##### B #####", "#1 Hits"), mapOf(1L to 40))
        assertEquals(setOf("A", "B"), found.values.map { it.title }.toSet())
        assertEquals(setOf(1L), found.values.map { it.categoryId }.toSet())
    }

    @Test
    fun aCategoryOfDecoratedNamesKeepsAllItsChannels() {
        assertEquals(emptyMap<Long, ChannelHeading>(), ChannelHeadings.select(entries(1, *shaped(12)), mapOf(1L to 12)))
        // Half is already too many.
        assertEquals(emptyMap<Long, ChannelHeading>(), ChannelHeadings.select(entries(1, *shaped(5)), mapOf(1L to 10)))
        assertEquals(4, ChannelHeadings.select(entries(1, *shaped(4)), mapOf(1L to 9)).size)
    }

    @Test
    fun aRealChannelWithTheShapeCountsTowardsTheHalf() {
        val candidates = entries(1, *shaped(3)) + entries(1, *shaped(2), isChannel = true)
        assertEquals(emptyMap<Long, ChannelHeading>(), ChannelHeadings.select(candidates, mapOf(1L to 10)))
    }

    private fun titlesIn(size: Int, vararg names: String) =
        ChannelHeadings.select(entries(1, *names), mapOf(1L to size)).values.map { it.title }

    @Test
    fun aShortCategoryHasOnlyHeadingsFramedStronglyOnBothSides() {
        val short = ChannelHeadings.MIN_CATEGORY_SIZE - 1
        listOf("#### A ####", "==== A ====", "━━━━ A ━━━━", "──── A ────", "# # # # A # # # #", "UK| ##### A #####").forEach {
            assertEquals(it, listOf("A"), titlesIn(short, it))
        }
        listOf("### A ###", "#### A ###", "****** A ******", "---- A ----", "###### A", "━━━━━━━━").forEach {
            assertEquals(it, emptyList<String>(), titlesIn(short, it))
            // The full length changes nothing about what a long category takes.
            if (it != "---- A ----") assertEquals(it, 1, titlesIn(ChannelHeadings.MIN_CATEGORY_SIZE, it).size)
        }
    }

    @Test
    fun aShortCategoryKeepsEveryOtherRule() {
        assertEquals("half or more", emptyList<String>(), titlesIn(2, "#### A ####"))
        assertEquals("half or more", emptyList<String>(), titlesIn(6, "#### A ####", "#### B ####", "*** C ***"))
        assertEquals(listOf("A"), titlesIn(3, "#### A ####", "North 1", "North 2"))
        assertEquals(emptyMap<Long, ChannelHeading>(), ChannelHeadings.select(entries(1, "#### A ####", isChannel = true), mapOf(1L to 5)))
    }

    @Test
    fun whatIsKnownToBeAChannelIsNeverAHeading() {
        val candidates = entries(1, "##### A #####") + entries(1, "##### B #####", isChannel = true)
        assertEquals(listOf("A"), ChannelHeadings.select(candidates, mapOf(1L to 40)).values.map { it.title })
    }

    @Test
    fun categoriesAreJudgedOnTheirOwnAndNoCategoryMeansNoHeading() {
        val candidates = entries(1, "##### A #####") + entries(2, *shaped(10)) + entries(null, "##### C #####")
        assertEquals(listOf("A"), ChannelHeadings.select(candidates, mapOf(1L to 30, 2L to 10)).values.map { it.title })
    }

    @Test
    fun aTitleIsTheProvidersWholeTextWithoutTheFrame() {
        val candidates = entries(
            1, "##### NORTH SPORT 8K & 4K #####", "##### NORTH SPORT 8K & UHD #####", "##### رياضة الشمال 8K & FHD #####",
            "##### NORTH ʰᵉᵛᶜ #####", "━━━━━━━━",
        )
        val whole = listOf("NORTH SPORT 8K & 4K", "NORTH SPORT 8K & UHD", "رياضة الشمال 8K & FHD", "NORTH ʰᵉᵛᶜ", "")
        assertEquals(whole, candidates.map { ChannelHeadings.select(candidates, mapOf(1L to 40)).getValue(it.id).title })
    }
}
