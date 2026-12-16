package tv.own.owntv.ui.components.mono

import org.junit.Assert.assertEquals
import org.junit.Test

class TabBarFitTest {

    private fun fit(available: Int) =
        fitBarEnd(available, fixed = 500, logo = 100, time = 50, withCity = 120, withoutCity = 60)

    @Test
    fun `the city goes first, then the weather, then the logo`() {
        assertEquals(BarEnd(logo = true, BarWeather.WITH_CITY), fit(720))
        assertEquals(BarEnd(logo = true, BarWeather.WITHOUT_CITY), fit(719))
        assertEquals(BarEnd(logo = true, BarWeather.NONE), fit(659))
        assertEquals(BarEnd(logo = false, BarWeather.NONE), fit(649))
    }
}
