package tv.own.owntv.features.settings.page

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reads the source: the rows are the agreed ones (`docs/design/settings-31.md`), and everything they open is drawn. */
class SettingsRowsTest {
    private val dir = File("src/main/java/tv/own/owntv/features/settings/page")
    private val sources = dir.listFiles().orEmpty().associate { it.name to it.readText() }
    private val all = sources.values.joinToString("\n")

    /** The engine and decoder rows stay until a 4K and a DTS film have been played without them. */
    private val untilTried = setOf(
        "live_engine", "film_engine", "live_engine_playlist", "film_engine_playlist",
        "hardware_decoding", "software_above_1080p", "tunneled", "ffmpeg_audio", "passthrough",
    )

    private val agreed = setOf(
        "profile_\${profile.id}", "profile_add", "profile_history", "profile_downloads", "settings_lock", "settings_lock_menus",
        "playlists", "guides", "guide_time", "categories",
        "theme", "display_size", "weather",
        "next_episode", "skip", "channel_preview", "timeshift", "audio_language", "subtitle_language", "subtitle_style",
        "reminders", "reminder_lead",
        "language", "info_language", "startup", "start_on_boot", "start_on_wake", "tabs", "sports", "open_subtitles",
        "frame_rate", "prefer_sdr", "max_quality", "surround", "audio_delay", "external_player", "clear_choices",
        "proxy", "dns", "tmdb_key", "error_log", "detailed_log",
        // From the old More page.
        "playlist_in_use", "backup", "local_sync", "about", "developer",
    )

    @Test
    fun `the rows are the agreed ones`() {
        assertTrue(sources.isNotEmpty())
        val keys = Regex("""(?:key = |toggle\(\s*)"([^"]+)"""").findAll(all).map { it.groupValues[1] }.toList()
        // The service check stands at the top of "Fix problems" and is not one of the agreed rows.
        // "unlock" and "avatar" are there only while Settings is locked.
        assertEquals(agreed + untilTried + setOf("services", "unlock", "avatar"), keys.toSet())
        assertEquals("a key stands for one row", keys.distinct(), keys)
    }

    private fun entries(name: String): Set<String> {
        val body = Regex("""enum class $name \{([^}]*)\}""").find(sources.getValue("SettingsPlace.kt"))!!.groupValues[1]
        return Regex("""[A-Z_]{2,}""").findAll(body).map { it.value }.toSet()
    }

    @Test
    fun `every panel is opened by a row and drawn`() {
        val host = sources.getValue("SettingsSheets.kt") + sources.getValue("SettingsProfile.kt")
        val rows = sources.filterKeys { it !in setOf("SettingsPlace.kt") }.values.joinToString("\n")
        entries("SettingsSheet").forEach { sheet ->
            assertTrue("$sheet is not drawn", Regex("""SettingsSheet\.$sheet\b""").containsMatchIn(host))
            assertTrue("$sheet is never opened", Regex("""(opens|open|swap)\(SettingsSheet\.$sheet\b|-> SettingsSheet\.$sheet\b""").containsMatchIn(rows))
        }
    }

    @Test
    fun `every page of its own is opened by a row and drawn`() {
        val home = sources.getValue("SettingsHome.kt")
        entries("SettingsSub").forEach { sub ->
            assertTrue("$sub is not drawn", "SettingsSub.$sub ->" in home)
            assertTrue("$sub is never opened", Regex("""opens\(SettingsSub\.$sub\b""").containsMatchIn(all))
        }
    }

    /** Locked, the page has only the rows that never asked for the PIN, and nothing else of it is made. */
    @Test
    fun `a locked page shows no setting`() {
        assertEquals(setOf(SettingsSub.ERROR_LOG, SettingsSub.ABOUT), OPEN_SUBS)
        val locked = sources.getValue("SettingsOpen.kt").substringAfter("fun lockedCards(").substringBefore("\n}\n")
        assertEquals(
            setOf("unlockRow", "avatarRow", "aboutRow", "playlistInUseRow", "errorLogRow"),
            Regex("""(\w+(?:Rows?|Cards))\(env""").findAll(locked).map { it.groupValues[1] }.toSet(),
        )
        val home = sources.getValue("SettingsHome.kt")
        assertTrue("state.sub?.takeIf { !gate.locked || it in OPEN_SUBS }" in home)
        val lockedAt = home.indexOf("if (gate.locked) {")
        val gone = home.indexOf("return\n", lockedAt)
        for (open in listOf("ServiceCheckRun(", "settingsCards(", "SettingsSheetHost(", "ProfileSheetsHost(")) {
            assertTrue(open, lockedAt in 0 until gone && gone < home.indexOf(open))
        }
    }

    /** The PIN comes before Settings itself, so no link into one of its pages goes around it. */
    @Test
    fun `Settings is opened in one place, behind its PIN`() {
        val main = File("src/main/java").walkTopDown().filter { it.extension == "kt" }
        assertEquals(listOf("SettingsHome.kt", "SettingsSection.kt"), main.filter { "SettingsHome(" in it.readText() }.map { it.name }.toList().sorted())
        val section = File("src/main/java/tv/own/owntv/features/shell/SettingsSection.kt").readText()
        assertTrue(section.indexOf("SettingsPinGate(") in 0 until section.indexOf("SettingsHome("))
    }
}
