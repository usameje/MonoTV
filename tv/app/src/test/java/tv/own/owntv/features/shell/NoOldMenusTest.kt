package tv.own.owntv.features.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The new pages have one panel at the end side and one question; the old centred menu does not come back. */
class NoOldMenusTest {
    @Test
    fun `no page opens the old centred menu`() {
        val main = File("src/main/java")
        assertTrue(main.isDirectory)
        val users = main.walkTopDown().filter { it.extension == "kt" && "MonoMenuPopupHost" in it.readText() }.map { it.name }.toList()
        assertEquals(emptyList<String>(), users)
    }
}
