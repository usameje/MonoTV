package tv.own.owntv.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleMatchScorerTest {
    private fun score(query: String, title: String, original: String? = null, qy: Int? = null, cy: Int? = null) =
        TitleMatchScorer.score(query, qy, title, original, cy)

    @Test
    fun aShortTitle_doesNotMatchInsideAnotherWord() {
        assertEquals(0.0, score("it", "Titanic"), 0.0)
        assertEquals(0.0, score("us", "Status Quo"), 0.0)
        assertEquals(0.0, score("it", "Gambit", original = "Gambit"), 0.0)
    }

    @Test
    fun aTitleInsideAnotherAsWholeWords_stillScoresAsContained() {
        assertEquals(0.75, score("it", "It Follows"), 0.0)
        assertEquals(0.75, score("dune", "Dune: Part Two"), 0.0)
        assertEquals(0.75, score("Dune: Part Two", "Dune"), 0.0)
    }

    @Test
    fun exactTitles_scoreOne_whateverTheLettersAreCalled() {
        assertEquals(1.0, score("IT", "It"), 0.0)
        assertEquals(1.0, score("1917", "1917"), 0.0)
        assertEquals(1.0, score("Amelie", "Am\u00E9lie"), 0.0)
        assertEquals(1.0, score("\u0627\u0641\u0627\u062A\u0627\u0631", "\u0623\u0641\u0627\u062A\u0627\u0631"), 0.0)
        assertEquals(1.0, score("Ocean's 8", "Oceans 8"), 0.0)
    }

    @Test
    fun aNumberIsAWord() {
        assertEquals(0.75, score("1917", "1917 Days of Rain"), 0.0)
        assertEquals(0.0, score("1917", "19170"), 0.0)
        assertEquals(0.0, score("300", "3000 Miles"), 0.0)
    }

    @Test
    fun theOriginalTitleCounts() {
        assertEquals(1.0, score("Parasite", "Gisaengchung", original = "Parasite"), 0.0)
    }

    @Test
    fun yearsMoveTheScoreAsBefore() {
        assertEquals(1.0, score("Dune", "Dune", qy = 2021, cy = 2021), 0.0)
        assertEquals(0.9, score("Dune", "Dune: Part Two", qy = 2021, cy = 2021), 1e-9)
        assertTrue(score("Dune", "Dune", qy = 2021, cy = 1984) < 0.7)
    }

    @Test
    fun tokenOverlap_isStillTheFallback() {
        assertEquals(0.5, score("The Dark Knight", "Dark Knight Rises"), 1e-9)
    }

    @Test
    fun arabicOrthographicVariantsAndDiacritics_scoreAsExactMatches() {
        assertEquals(1.0, score("الخروج الى البئر", "الخروج إلى البئر"), 0.0)
        assertEquals(1.0, score("العشاء الاخير", "العشاء الأخير"), 0.0)
        assertEquals(1.0, score("الارض", "الأرض"), 0.0)
        assertEquals(1.0, score("ادم", "آدم"), 0.0)
        assertEquals(1.0, score("اخر", "ٱخر"), 0.0)
        assertEquals(1.0, score("مكتبه", "مكتبة"), 0.0)
        assertEquals(1.0, score("سلوى", "سلوي"), 0.0)
        assertEquals(1.0, score("الخروج الى البئر", "الخُرُوجُ إِلَى البِئْرِ"), 0.0)
        assertEquals(1.0, score("الـعـشـاء الاخير", "العشاء الأخير"), 0.0)
    }
}
