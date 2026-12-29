package tv.own.owntv.features.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class MonoColorWindowTest {

    @Test
    fun defaultStoredOpensOnDefault() {
        assertEquals(0, startingPresetIndex(listOf(true, false, false, false)))
    }

    @Test
    fun whiteStoredOpensOnWhiteNotDefault() {
        assertEquals(1, startingPresetIndex(listOf(false, true, false, false)))
    }

    @Test
    fun chosenPresetOpensOnItsIndex() {
        assertEquals(2, startingPresetIndex(listOf(false, false, true, false)))
    }

    @Test
    fun customColourOpensOnYours() {
        assertEquals(-1, startingPresetIndex(listOf(false, false, false, false)))
    }
}
