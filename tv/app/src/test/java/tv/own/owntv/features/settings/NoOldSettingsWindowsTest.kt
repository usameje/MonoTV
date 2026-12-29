package tv.own.owntv.features.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Everything that opens from Settings is drawn with the Mono windows, rows and buttons; the old ones do not come back. */
class NoOldSettingsWindowsTest {
    private val root = File("src/main/java/tv/own/owntv")

    /** The pages, and the windows elsewhere that they open. */
    private val files: List<File> =
        listOf("features/settings", "features/customize").flatMap { dir -> root.resolve(dir).walkTopDown().filter { it.extension == "kt" } } +
            root.resolve("features/sports").listFiles { f -> f.name.startsWith("SportsSettings") }.orEmpty() +
            listOf(
                "features/shell/components/StartupSettingsDialogs.kt",
                "ui/components/BackgroundImageChooserDialog.kt",
                "ui/components/DayStepperDialog.kt",
                "ui/components/StorageBrowser.kt",
            ).map(root::resolve)

    private fun users(pattern: String): Set<String> {
        val regex = Regex(pattern)
        return files.filter { regex.containsMatchIn(it.readText()) }.map { it.name }.toSet()
    }

    @Test
    fun `no old window, button, toggler or search field`() {
        assertTrue(files.size > 30 && files.all(File::isFile))
        assertEquals(emptySet<String>(), users("""\bStage(Popup\w*|Button|Pill|Switch|SearchField|Surface|Segmented|Stepper|Menu\w*|ColorPopup)\b"""))
    }

    /** [SettingsPanels] hosts the long list in the bare window; the row menu has no caller left. */
    @Test
    fun `no window of its own`() {
        assertEquals(setOf("SettingsPanels.kt", "MonoSettingsRowMenu.kt"), users("""\bOwnTVPopup\("""))
    }
}
