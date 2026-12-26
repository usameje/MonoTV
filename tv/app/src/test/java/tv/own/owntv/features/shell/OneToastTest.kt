package tv.own.owntv.features.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Pages send to the app's one toast; none draws its own, and none uses the system's. */
class OneToastTest {
    private val sources = File("src/main/java").walkTopDown().filter { it.extension == "kt" }.associate { it.name to it.readText() }

    private fun filesWith(text: String) = sources.filterValues { text in it }.keys

    @Test
    fun `only the app and its popups draw the toast`() {
        assertTrue(sources.isNotEmpty())
        assertEquals(setOf("MonoToast.kt", "OwnTVPopup.kt"), filesWith("MonoToastLayer("))
        assertEquals(setOf("MonoToast.kt", "MainActivity.kt"), filesWith("MonoToastHost("))
        assertEquals(emptySet<String>(), filesWith("Toast.makeText"))
    }

    @Test
    fun `no page makes a toast state of its own`() {
        assertEquals(setOf("InAppToast.kt", "MainActivity.kt"), filesWith("InAppToastState()"))
    }

    /** A second window drawn any other way would hide the toast behind it. */
    @Test
    fun `every window goes through the popup that draws the toast`() {
        val window = Regex("""(?<![A-Za-z])(Dialog|Popup)\(\s*\n?\s*(onDismissRequest|properties|alignment)""")
        assertEquals(setOf("OwnTVPopup.kt"), sources.filterValues { window.containsMatchIn(it) }.keys)
    }

    /** What is no longer said can be seen: a received key stands in its field, the engine in the player's top bar. */
    @Test
    fun `the dropped messages have a visible result`() {
        assertTrue("key = received.apiKey" in sources.getValue("MetadataSettingsScreen.kt"))
        val introDb = sources.getValue("TheIntroDbSettingsScreen.kt")
        assertTrue("keyDraft = received.apiKey" in introDb && "showAccount = true" in introDb)
        assertTrue("backendLabel" in sources.getValue("StreamInfoOverlay.kt"))
        assertTrue("backendToggleLabel" in sources.getValue("PlayerMorePanel.kt"))
    }
}
