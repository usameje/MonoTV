package tv.own.owntv.core.content

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.dao.matchesEpgProgrammeTitle

class EpgTitleSearchTest {

    @Test
    fun matchesArabicTitlesWithAndWithoutDiacritics() {
        assertTrue(matchesEpgProgrammeTitle("الاخبار", "الْأَخْبَار"))
        assertTrue(matchesEpgProgrammeTitle("مُحَمَّد", "محمد"))
        assertTrue(matchesEpgProgrammeTitle("النشرة المسائية", "المسائيه"))
    }

    @Test
    fun matchesArabicOrthographicVariantsAndTatweel() {
        assertTrue(matchesEpgProgrammeTitle("أخبار العالم", "اخبار"))
        assertTrue(matchesEpgProgrammeTitle("المدرسة القديمة", "المدرسه"))
        assertTrue(matchesEpgProgrammeTitle("موسيقى هادئة", "موسيقي"))
        assertTrue(matchesEpgProgrammeTitle("المساء", "الـمـسـاء"))
    }

    @Test
    fun matchesCyrillicAndAccentedLatinFolding() {
        assertTrue(matchesEpgProgrammeTitle("Один дома", "один"))
        assertTrue(matchesEpgProgrammeTitle("Café Night", "café"))
    }

    @Test
    fun rejectsPunctuationOnlyAndNonMatchingQueries() {
        assertFalse(matchesEpgProgrammeTitle("الأخبار", "—"))
        assertFalse(matchesEpgProgrammeTitle("الأخبار", "،"))
        assertFalse(matchesEpgProgrammeTitle("الأخبار", "الرياضة"))
    }
}
