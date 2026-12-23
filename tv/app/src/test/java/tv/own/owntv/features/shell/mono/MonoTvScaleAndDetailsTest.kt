package tv.own.owntv.features.shell.mono

import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.theme.UiZoom
import tv.own.owntv.features.shell.LibraryPage
import tv.own.owntv.features.shell.isDetachedDetails
import tv.own.owntv.features.shell.shouldFocusSearchOnDetailsClose

class MonoTvScaleAndDetailsTest {

    @Test
    fun `monoTvDensity calibrates Mono TV 100 percent zoom to what 90 percent was before`() {
        val base = Density(density = 2f, fontScale = 1f)
        val mono100 = monoTvDensity(base, uiZoomPercent = 100, fontSizePercent = 100, monoUi = true)
        assertEquals("90 percent of the 0.90 base before", 2f * 0.90f * 0.90f, mono100.density, 0.0001f)
        assertEquals(1.0f, mono100.fontScale, 0.0001f)

        val mono80 = monoTvDensity(base, uiZoomPercent = 80, fontSizePercent = 100, monoUi = true)
        assertEquals(1.296f, mono80.density, 0.0001f)

        val mono120 = monoTvDensity(base, uiZoomPercent = 120, fontSizePercent = 115, monoUi = true)
        assertEquals(1.944f, mono120.density, 0.0001f)
        assertEquals(1.15f, mono120.fontScale, 0.0001f)
    }

    @Test
    fun `the TV starts at 100 percent zoom, and hands that one default to core`() {
        assertEquals(100, MONO_TV_DEFAULT_ZOOM)
        val app = java.io.File("src/main/java/tv/own/owntv/OwnTVApp.kt").readText()
        org.junit.Assert.assertTrue(app.contains("coreModule(defaultUiZoom = MONO_TV_DEFAULT_ZOOM)"))
    }

    @Test
    fun `the low-memory warning comes at the same real size as before`() {
        val before = UiZoom.LOW_RAM_WARN - UiZoom.STEP..UiZoom.LOW_RAM_WARN step UiZoom.STEP
        assertEquals("the old UI is as it was", UiZoom.LOW_RAM_WARN, lowRamZoom(monoUi = false))
        val line = lowRamZoom(monoUi = true)
        // The last size without a warning and the first with one, each the nearest step to what it was.
        for ((then, now) in before.zip(line - UiZoom.STEP..line step UiZoom.STEP)) {
            assertEquals(then * 0.90f, now * MONO_TV_BASE_SCALE, UiZoom.STEP * MONO_TV_BASE_SCALE / 2)
        }
    }

    @Test
    fun `monoTvDensity leaves legacy OwnTVShell unscaled`() {
        val base = Density(density = 2f, fontScale = 1f)
        val legacy100 = monoTvDensity(base, uiZoomPercent = 100, fontSizePercent = 100, monoUi = false)
        assertEquals(2.0f, legacy100.density, 0.0001f)
        assertEquals(1.0f, legacy100.fontScale, 0.0001f)

        val legacy90 = monoTvDensity(base, uiZoomPercent = 90, fontSizePercent = 100, monoUi = false)
        assertEquals(1.8f, legacy90.density, 0.0001f)
    }

    @Test
    fun `isDetachedDetails distinguishes detached origins from matching browse tabs`() {
        val detachedMovieSections = listOf(
            MainSection.SEARCH,
            MainSection.HOME,
            MainSection.DOWNLOADS,
            MainSection.MORE,
            MainSection.SERIES,
        )
        for (section in detachedMovieSections) {
            assertEquals(true, isDetachedDetails(section, null, hasOpenedMovie = true, hasOpenedSeries = false))
        }
        val detachedSeriesSections = listOf(
            MainSection.SEARCH,
            MainSection.HOME,
            MainSection.DOWNLOADS,
            MainSection.MORE,
            MainSection.MOVIES,
        )
        for (section in detachedSeriesSections) {
            assertEquals(true, isDetachedDetails(section, null, hasOpenedMovie = false, hasOpenedSeries = true))
        }
        assertEquals(true, isDetachedDetails(MainSection.DOWNLOADS, LibraryPage.FAVOURITES, hasOpenedMovie = true, hasOpenedSeries = false))
        assertEquals(true, isDetachedDetails(MainSection.DOWNLOADS, LibraryPage.HISTORY, hasOpenedMovie = false, hasOpenedSeries = true))
        assertEquals(true, isDetachedDetails(MainSection.MOVIES, LibraryPage.FAVOURITES, hasOpenedMovie = true, hasOpenedSeries = false))

        assertEquals(false, isDetachedDetails(MainSection.MOVIES, null, hasOpenedMovie = true, hasOpenedSeries = false))
        assertEquals(false, isDetachedDetails(MainSection.SERIES, null, hasOpenedMovie = false, hasOpenedSeries = true))
        assertEquals(false, isDetachedDetails(MainSection.HOME, null, hasOpenedMovie = false, hasOpenedSeries = false))
    }

    @Test
    fun `shouldFocusSearchOnDetailsClose matches only Search`() {
        for (section in MainSection.entries) {
            assertEquals(section == MainSection.SEARCH, shouldFocusSearchOnDetailsClose(section))
        }
    }
}
