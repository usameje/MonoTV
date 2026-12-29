package tv.own.owntv.ui.shared.profile

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.PathParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileFaceTest {

    @Test
    fun twentyFacesAndEveryPathParses() {
        assertEquals(ProfileFaceIds.COUNT, ProfileFaces.size)
        assertEquals(20, ProfileFaces.size)
        assertEquals((10..29).toList(), ProfileFaceIds.all)
        for (face in ProfileFaces) {
            assertTrue(face.parts.isNotEmpty())
            for (part in face.parts) {
                val parser = PathParser().parsePathString(part.path)
                assertTrue("Expected path nodes for ${part.path}", parser.toNodes().isNotEmpty())
                parser.toPath()
            }
        }
    }

    @Test
    fun faceTintMatchesAccentHueAndStrength() {
        val midnight = faceTint(Color(0xFF8B9BFF))
        assertEquals(232f, midnight.hue, 2f)
        assertEquals(1f, midnight.strength, 0.05f)

        val graphite = faceTint(Color(0xFFA3A8B3))
        assertTrue("Expected grey accent strength < 0.2, got ${graphite.strength}", graphite.strength < 0.2f)
    }

    @Test
    fun profileFaceIdsRange() {
        assertFalse(ProfileFaceIds.has(-1))
        assertFalse(ProfileFaceIds.has(0))
        assertFalse(ProfileFaceIds.has(9))
        assertFalse(ProfileFaceIds.has(30))
        assertTrue(ProfileFaceIds.has(10))
        assertTrue(ProfileFaceIds.has(29))
    }
}
