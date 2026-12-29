package tv.own.owntv.features.profiles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileDraftTest {

    @Test
    fun `an untouched PIN keeps the stored one`() {
        assertNull(ProfileDraft().pinResult())
    }

    @Test
    fun `a typed PIN replaces the stored one`() {
        val draft = ProfileDraft()
        draft.pin = "1234"
        assertEquals("1234", draft.pinResult())
    }

    @Test
    fun `removing the PIN wins over a typed PIN`() {
        val draft = ProfileDraft()
        draft.pin = "1234"
        draft.removePin = true
        assertEquals("", draft.pinResult())
    }

    @Test
    fun `turning remove PIN on then off forgets the typed PIN`() {
        val draft = ProfileDraft()
        draft.pin = "1234"
        draft.removePin = true
        draft.removePin = false
        assertNull(draft.pinResult())
    }
}
