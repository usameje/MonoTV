package tv.own.owntv.core.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileAvatarNameTest {
    @Test
    fun `a new picture never takes the name of the one before`() {
        val first = ProfileAvatarStore.newPictureName(7L, emptySet(), now = 1_000L)
        assertEquals("profile_7_1000.jpg", first)
        assertEquals("profile_7_1001.jpg", ProfileAvatarStore.newPictureName(7L, setOf(first), now = 1_000L))
    }

    @Test
    fun `only the profile's own files are its pictures, the old name too`() {
        assertTrue(ProfileAvatarStore.isPictureOf(7L, "profile_7.jpg"))
        assertTrue(ProfileAvatarStore.isPictureOf(7L, "profile_7_1000.jpg"))
        assertFalse(ProfileAvatarStore.isPictureOf(7L, "profile_71.jpg"))
        assertFalse(ProfileAvatarStore.isPictureOf(7L, "profile_71_1000.jpg"))
        assertFalse(ProfileAvatarStore.isPictureOf(1L, "profile_7_1.jpg"))
    }
}
