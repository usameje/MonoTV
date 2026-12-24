package tv.own.owntv.core.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FontCustomizationTest {

    @Test
    fun `readex pro and ibm plex sans arabic need tall subtitle lines, the rest do not`() {
        assertTrue(AppFontFamily.READEX_PRO.needsTallLines)
        assertTrue(AppFontFamily.IBM_PLEX_SANS_ARABIC.needsTallLines)
        assertFalse(AppFontFamily.LORA.needsTallLines)
        assertFalse(AppFontFamily.POPPINS.needsTallLines)
    }

    @Test
    fun `ibm plex sans arabic restores from its stored name`() {
        assertEquals(
            AppFontFamily.IBM_PLEX_SANS_ARABIC,
            AppFontFamily.fromStored("IBM_PLEX_SANS_ARABIC", AppFontFamily.READEX_PRO),
        )
    }
}
