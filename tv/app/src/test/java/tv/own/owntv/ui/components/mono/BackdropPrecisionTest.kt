package tv.own.owntv.ui.components.mono

import coil3.size.Precision
import org.junit.Assert.assertEquals
import org.junit.Test

class BackdropPrecisionTest {
    @Test
    fun `a poster behind the hero is never enlarged while decoding, a wide picture is decoded at screen size`() {
        assertEquals(Precision.INEXACT, backdropPrecision(portrait = true))
        assertEquals(Precision.EXACT, backdropPrecision(portrait = false))
    }
}
