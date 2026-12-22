package tv.own.owntv.features.settings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.more.SettingsGroupCards
import tv.own.owntv.features.settings.mono.monoThemeLabelRes
import tv.own.owntv.features.shell.components.SettingsGroup
import tv.own.owntv.features.shell.components.SettingsGroupCountInputs
import tv.own.owntv.features.shell.components.computeSettingsGroupCounts
import tv.own.owntv.features.shell.components.computeVideoSectionCounts
import tv.own.owntv.ui.shared.theme.MonoThemeId

class MonoSettingsUiTest {

    @Test
    fun `every MonoThemeId has a distinct non-zero string resource`() {
        val ids = MonoThemeId.entries.map { monoThemeLabelRes(it) }
        assertEquals(6, ids.size)
        assertTrue(ids.all { it != 0 })
        assertEquals(6, ids.toSet().size)
    }

    @Test
    fun `SettingsGroup ordinals stay aligned with More Settings cards and Language link`() {
        assertEquals(12, SettingsGroup.entries.size)
        assertEquals(0, SettingsGroup.QUICK.ordinal)
        assertEquals(1, SettingsGroup.PROFILE.ordinal)
        assertEquals(2, SettingsGroup.SOURCES.ordinal)
        assertEquals(3, SettingsGroup.APPEARANCE.ordinal)
        assertEquals(11, SettingsGroup.APP.ordinal)
        assertEquals(SettingsGroup.entries, SettingsGroupCards.map { it.group })

        val launcherSrc = File("src/main/java/tv/own/owntv/features/more/MonoSettingsLauncherPane.kt").readText()
        assertFalse(
            "MonoSettingsLauncherPane must not hardcode category counts",
            Regex("""SettingsGroupCard\([^)]*,\s*\d+\s*\)""").containsMatchIn(launcherSrc),
        )
    }

    @Test
    fun `computeVideoSectionCounts matches VIDEO_QUICK_ROWS and conditional gates`() {
        val videoSrc = File("src/main/java/tv/own/owntv/features/settings/VideoPlayerSettingsScreen.kt").readText()
        val sectionOrder = listOf(
            "SECTION_PLAYER", "SECTION_PICTURE", "SECTION_FRAME_RATE", "SECTION_STREAMING",
            "SECTION_LIVE", "SECTION_LIVE_TUNING", "SECTION_CONTROLS", "SECTION_MULTIVIEW",
            "SECTION_SOUND", "SECTION_LANGUAGES", "SECTION_RESUME", "SECTION_DIAGNOSTICS",
        )
        val countsFromCatalogue = Regex("""VideoQuickRef\("[^"]+",\s*(SECTION_\w+)""")
            .findAll(videoSrc)
            .groupingBy { it.groupValues[1] }
            .eachCount()
        val expectedAllOn = sectionOrder.map { countsFromCatalogue[it] ?: 0 }
        assertEquals(58, expectedAllOn.sum())

        val allOn = computeVideoSectionCounts(
            hasPlaylists = true, tunnelingSupported = true, livePreview = true,
            timeshift = true, multiview = true, pipSupported = true,
        )
        assertEquals(expectedAllOn, allOn)
        assertEquals(
            allOn[0] - 2,
            computeVideoSectionCounts(false, true, true, true, true, true)[0],
        )
        assertEquals(
            allOn[5] - 3,
            computeVideoSectionCounts(false, true, true, true, true, true)[5],
        )
        assertEquals(
            allOn[1] - 1,
            computeVideoSectionCounts(true, false, true, true, true, true)[1],
        )
        assertEquals(
            allOn[4] - 2,
            computeVideoSectionCounts(true, true, false, true, true, true)[4],
        )
        assertEquals(
            allOn[4] - 2,
            computeVideoSectionCounts(true, true, true, false, true, true)[4],
        )
        assertEquals(
            allOn[7] - 1,
            computeVideoSectionCounts(true, true, true, true, false, true)[7],
        )
        assertEquals(
            allOn[7] - 1,
            computeVideoSectionCounts(true, true, true, true, true, false)[7],
        )
    }

    @Test
    fun `computeSettingsGroupCounts matches SettingsScreen rootItems base and conditional counts`() {
        val screenSrc = File("src/main/java/tv/own/owntv/features/shell/components/SettingsScreen.kt").readText()
        val start = screenSrc.indexOf("val rootItems: List<RootItem> = listOfNotNull(")
        val end = screenSrc.indexOf("// --- Two-pane root:", start)
        assertTrue("could not slice rootItems", start in 0 until end)
        val parts = Regex("""RootGroup\("([^"]+)"[^)]*\)""").split(screenSrc.substring(start, end))
        val keys = Regex("""RootGroup\("([^"]+)"[^)]*\)""").findAll(screenSrc.substring(start, end))
            .map { it.groupValues[1] }.toList()
        val bodies = keys.zip(parts.drop(1)).toMap()

        fun countRows(groupKey: String, includeConditional: Boolean): Int {
            val body = bodies.getValue(groupKey)
            val unconditional = Regex("""(?m)^\s*RootRow\(""").findAll(body).count()
            val conditional = Regex("""(?m)^\s*if\s*\([^\n]+\)\s*RootRow\(""").findAll(body).count()
            var helpers = 0
            if ("stageGuideRows(" in body) helpers += 2
            if ("navigationRootRow(" in body) helpers += 1
            if ("liveLayoutRootRow(" in body) helpers += 1
            if ("stageLayoutRows(" in body) helpers += 1
            if ("autoStartRootRows(" in body) helpers += if (includeConditional) 2 else 1
            if ("settingsLockRootRows(" in body) helpers += if (includeConditional) 2 else 1
            return unconditional + helpers + if (includeConditional) conditional else 0
        }

        val allOff = computeSettingsGroupCounts(
            SettingsGroupCountInputs(
                quickPinnedCount = 0, profileCount = 3, hasPlaylists = false,
                showAmbientGlow = false, wakeOffered = false, settingsLockOn = false,
                tunnelingSupported = false, livePreview = false, timeshift = false,
                multiview = false, pipSupported = false,
            ),
        )
        val allOn = computeSettingsGroupCounts(
            SettingsGroupCountInputs(
                quickPinnedCount = 5, profileCount = 3, hasPlaylists = true,
                showAmbientGlow = true, wakeOffered = true, settingsLockOn = true,
                tunnelingSupported = true, livePreview = true, timeshift = true,
                multiview = true, pipSupported = true,
            ),
        )

        assertEquals(countRows("group_sources", false), allOff[SettingsGroup.SOURCES])
        assertEquals(countRows("group_sources", true), allOn[SettingsGroup.SOURCES])
        assertEquals(countRows("group_appearance", false), allOff[SettingsGroup.APPEARANCE])
        assertEquals(countRows("group_appearance", true), allOn[SettingsGroup.APPEARANCE])
        assertEquals(countRows("group_layout", false), allOff[SettingsGroup.LAYOUT])
        assertEquals(countRows("group_content_metadata", false), allOff[SettingsGroup.CONTENT])
        assertEquals(countRows("group_app", false) + 2, allOff[SettingsGroup.APP])
        assertEquals(countRows("group_app", true) + 2, allOn[SettingsGroup.APP])
        assertEquals(8, allOn[SettingsGroup.SOURCES])
        assertEquals(10, allOff[SettingsGroup.APPEARANCE])
        assertEquals(11, allOn[SettingsGroup.APPEARANCE])
        assertEquals(10, allOff[SettingsGroup.LAYOUT])
        assertEquals(8, allOff[SettingsGroup.CONTENT])
        assertEquals(13, allOff[SettingsGroup.APP])
        assertEquals(15, allOn[SettingsGroup.APP])
    }
}
