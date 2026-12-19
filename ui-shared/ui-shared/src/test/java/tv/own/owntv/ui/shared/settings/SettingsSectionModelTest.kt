package tv.own.owntv.ui.shared.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsSectionModelTest {

    @Test
    fun backUnwindsInPriorityOrder() {
        assertEquals(
            SettingsBackOutcome.DISMISS_DIALOG,
            resolveSettingsBack(
                hasDialog = true,
                hasSubScreen = true,
                hasSearchQuery = true,
                inSearchMode = true,
                searchFromMore = true,
                hasQuickDeepReturn = true,
                inQuickGroup = false,
                paneFocus = MonoSettingsPaneFocus.CONTENT,
            ),
        )
        assertEquals(
            SettingsBackOutcome.CLOSE_SUB_SCREEN,
            resolveSettingsBack(
                hasDialog = false,
                hasSubScreen = true,
                hasSearchQuery = true,
                inSearchMode = true,
                searchFromMore = false,
                hasQuickDeepReturn = true,
                inQuickGroup = false,
                paneFocus = MonoSettingsPaneFocus.CONTENT,
            ),
        )
        assertEquals(
            SettingsBackOutcome.CLEAR_SEARCH_QUERY,
            resolveSettingsBack(
                hasDialog = false,
                hasSubScreen = false,
                hasSearchQuery = true,
                inSearchMode = true,
                searchFromMore = true,
                hasQuickDeepReturn = false,
                inQuickGroup = false,
                paneFocus = MonoSettingsPaneFocus.CONTENT,
            ),
        )
        assertEquals(
            SettingsBackOutcome.EXIT_SEARCH_MODE,
            resolveSettingsBack(
                hasDialog = false,
                hasSubScreen = false,
                hasSearchQuery = false,
                inSearchMode = true,
                searchFromMore = false,
                hasQuickDeepReturn = false,
                inQuickGroup = false,
                paneFocus = MonoSettingsPaneFocus.CONTENT,
            ),
        )
        assertEquals(
            SettingsBackOutcome.EXIT_SETTINGS,
            resolveSettingsBack(
                hasDialog = false,
                hasSubScreen = false,
                hasSearchQuery = false,
                inSearchMode = true,
                searchFromMore = true,
                hasQuickDeepReturn = false,
                inQuickGroup = false,
                paneFocus = MonoSettingsPaneFocus.CONTENT,
            ),
        )
        assertEquals(
            SettingsBackOutcome.RETURN_FROM_QUICK_JUMP,
            resolveSettingsBack(
                hasDialog = false,
                hasSubScreen = false,
                hasSearchQuery = false,
                inSearchMode = false,
                searchFromMore = false,
                hasQuickDeepReturn = true,
                inQuickGroup = false,
                paneFocus = MonoSettingsPaneFocus.CONTENT,
            ),
        )
        assertEquals(
            SettingsBackOutcome.FOCUS_RAIL,
            resolveSettingsBack(
                hasDialog = false,
                hasSubScreen = false,
                hasSearchQuery = false,
                inSearchMode = false,
                searchFromMore = false,
                hasQuickDeepReturn = false,
                inQuickGroup = false,
                paneFocus = MonoSettingsPaneFocus.CONTENT,
            ),
        )
        assertEquals(
            SettingsBackOutcome.EXIT_SETTINGS,
            resolveSettingsBack(
                hasDialog = false,
                hasSubScreen = false,
                hasSearchQuery = false,
                inSearchMode = false,
                searchFromMore = false,
                hasQuickDeepReturn = false,
                inQuickGroup = true,
                paneFocus = MonoSettingsPaneFocus.RAIL,
            ),
        )
    }

    @Test
    fun formattingNormalizesArabicIndicAndPersianDigitsToWestern() {
        assertEquals("12", formatSettingsCount(12))
        assertEquals("v0.5.0", formatVersionBadge("\u0660.\u0665.\u0660"))
        assertEquals("v1.0.0", formatVersionBadge("v1.0.0"))
        assertEquals("90%", formatPercentLabel(90))
        assertEquals(
            "3 playlists · 12 profiles",
            formatRatioOrDotList(listOf("\u0663 playlists", " ", "\u06F1\u06F2 profiles"), " · "),
        )
    }
}
