package tv.own.owntv.features.shell

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reads the source: an engine or an external player is started only in the files below, and each of them asks
 * the PlaybackGate. A new way to play belongs in one of them, or here with the gate in it.
 */
class PlaybackGateCoverageTest {

    private val main = File("src/main/java/tv/own/owntv")

    private val start = Regex(
        """\bplayer\.(play|playEpisodes|playLocalFiles)\((?!\))|\blive\.(start|preview|playTile)\(|[eE]xternalPlayerLauncher\.launch\(|heroPreviewEngine\.play\(""",
    )

    private val starters = setOf(
        "features/downloads/DownloadsViewModel.kt",
        "features/epg/EpgViewModel.kt",
        "features/home/HomeViewModel.kt",
        "features/live/LiveViewModel.kt",
        "features/movies/MovieViewModel.kt",
        "features/recordings/RecordingsViewModel.kt",
        "features/series/SeriesViewModel.kt",
        "features/shell/ShellContent.kt",
    )

    private fun sources() = main.walkTopDown().filter { it.extension == "kt" }

    private fun pathOf(file: File) = file.relativeTo(main).invariantSeparatorsPath

    @Test
    fun `streams start only in the known files`() {
        assertTrue("run from tv/app", main.isDirectory)
        val found = sources()
            .filter { file -> file.readLines().any { !it.trimStart().startsWith("*") && start.containsMatchIn(it) } }
            .map(::pathOf).toSet()
        assertEquals(starters, found)
    }

    @Test
    fun `every one of them asks the gate`() {
        starters.forEach { path ->
            val text = File(main, path).readText()
            assertTrue(path, "gate.run(" in text || "gate.allows(" in text)
        }
    }

    @Test
    fun `no screen brings its own copy of the check`() {
        val copies = sources().filter { "AdultCategoryClassifier.allows(" in it.readText() }.map(::pathOf).toList()
        // The old dock's Continue pill; it goes with the dock.
        assertEquals(listOf("features/shell/RailCountsViewModel.kt"), copies)
    }
}
