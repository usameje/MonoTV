package tv.own.owntv.ui.shared.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OverviewChoiceTest {
    private val arabic = "ماري ليست بطلة عادية، وتقرر أن تأخذ حياتها بيدها."
    private val english = "Mary isn't your typical period drama heroine."

    @Test fun theUsersLanguageWins_whicheverSourceItComesFrom_inBothModes() {
        for (tmdbWins in listOf(true, false)) for (tag in listOf("ar", "ar-EG", "ar_SA")) {
            assertEquals(arabic, pickOverview(provider = arabic, tmdb = english, language = tag, tmdbWins = tmdbWins))
            assertEquals(arabic, pickOverview(provider = english, tmdb = arabic, language = tag, tmdbWins = tmdbWins))
        }
    }

    @Test fun theModeDecides_whenBothOrNeitherAreInTheLanguage() {
        assertEquals("نص المزوّد", pickOverview("نص المزوّد", arabic, "ar", tmdbWins = false))
        assertEquals(arabic, pickOverview("نص المزوّد", arabic, "ar", tmdbWins = true))
        assertEquals("Provider", pickOverview("Provider", english, "ar", tmdbWins = false))
        assertEquals(english, pickOverview("Provider", english, "ar", tmdbWins = true))
    }

    @Test fun latinLanguagesAndNoLanguage_keepTheModesOrder() {
        for (tag in listOf("en-US", "de", "tr", "")) {
            assertEquals(arabic, pickOverview(arabic, english, tag, tmdbWins = false))
            assertEquals(english, pickOverview(arabic, english, tag, tmdbWins = true))
        }
    }

    @Test fun otherScripts() {
        assertEquals("История о семье", pickOverview("История о семье", english, "ru", tmdbWins = true))
        assertEquals("Μια ιστορία", pickOverview(english, "Μια ιστορία", "el-GR", tmdbWins = false))
        assertEquals("סיפור משפחתי", pickOverview("סיפור משפחתי", english, "he", tmdbWins = true))
        // Han alone is Chinese, not Japanese.
        assertEquals("家族の物語", pickOverview(listOf("家庭故事", "家族の物語"), "ja"))
        assertEquals("家庭故事", pickOverview(listOf(english, "家庭故事"), "zh-CN"))
    }

    @Test fun aNameInAnotherScriptDoesNotChangeTheLanguage() {
        val mixed = "تحقيق جديد يقوده المحقق Alex Cross في مدينة كبيرة"
        assertEquals(mixed, pickOverview(mixed, english, "ar", tmdbWins = true))
        assertEquals(english, pickOverview("The Boys (الأولاد) return", english, "ar", tmdbWins = true))
    }

    @Test fun blankTextsAreNoTexts() {
        assertEquals(english, pickOverview("  ", english, "ar", tmdbWins = false))
        assertEquals(english, pickOverview("null", english, "ar", tmdbWins = false))
        assertNull(pickOverview(null, "", "ar", tmdbWins = true))
    }
}
