package tv.own.owntv.features.shell.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.shell.PlayerMode
import tv.own.owntv.player.MediaKind

class ShellOverlayPolicyTest {
    private val bools = listOf(false, true)

    private fun back(
        mode: PlayerMode,
        audioKeeps: Boolean = true,
        avatar: Boolean = false,
        playlist: Boolean = false,
        exit: Boolean = false,
        section: MainSection = MainSection.HOME,
        searchReturn: MainSection? = null,
        chrome: Boolean = false,
    ) = resolveBackAction(mode, audioKeeps, avatar, playlist, exit, section, searchReturn, chrome)

    @Test
    fun backWinnerInEveryModeWithoutPickers() {
        val expected = mapOf(
            PlayerMode.NONE to BackAction.FOCUS_CHROME,
            PlayerMode.FULLSCREEN to BackAction.EXIT_PLAYER,
            PlayerMode.MINI to BackAction.FOCUS_CHROME,
            PlayerMode.AUDIO to BackAction.FOCUS_CHROME,
            PlayerMode.AUDIO_HUD to BackAction.MINIMIZE_AUDIO,
        )
        for (mode in PlayerMode.entries) assertEquals("$mode", expected.getValue(mode), back(mode))
    }

    @Test
    fun backWinnerInEveryModeWithEachPicker() {
        for (mode in PlayerMode.entries) {
            val player = when (mode) {
                PlayerMode.FULLSCREEN -> BackAction.EXIT_PLAYER
                PlayerMode.AUDIO_HUD -> BackAction.MINIMIZE_AUDIO
                else -> null
            }
            assertEquals("$mode avatar", player ?: BackAction.CLOSE_AVATAR_PICKER, back(mode, avatar = true))
            assertEquals("$mode playlist", player ?: BackAction.CLOSE_PLAYLIST_PICKER, back(mode, playlist = true))
            assertEquals("$mode exit", player ?: BackAction.CLOSE_EXIT_DIALOG, back(mode, exit = true))
            assertEquals("$mode all", player ?: BackAction.CLOSE_AVATAR_PICKER, back(mode, avatar = true, playlist = true, exit = true))
        }
    }

    @Test
    fun audioHudBackStopsWhenItShouldNotKeepPlaying() {
        assertEquals(BackAction.EXIT_PLAYER, back(PlayerMode.AUDIO_HUD, audioKeeps = false))
    }

    @Test
    fun navigationBack() {
        assertEquals(BackAction.SETTINGS_TO_MORE, back(PlayerMode.NONE, section = MainSection.SETTINGS, chrome = true))
        assertEquals(
            BackAction.RETURN_TO_SEARCH,
            back(PlayerMode.NONE, section = MainSection.MOVIES, searchReturn = MainSection.MOVIES),
        )
        assertEquals(
            BackAction.OPEN_EXIT_DIALOG,
            back(PlayerMode.NONE, section = MainSection.MOVIES, searchReturn = MainSection.MOVIES, chrome = true),
        )
        assertEquals(BackAction.OPEN_EXIT_DIALOG, back(PlayerMode.MINI, chrome = true))
    }

    /** Exactly one of the two Back handlers is enabled, and it is the one that owns the winner. */
    @Test
    fun hostHandlerIsEnabledExactlyWhenTheWinnerIsTheHosts() {
        for (mode in PlayerMode.entries) for (keeps in bools) for (avatar in bools) for (playlist in bools) for (exit in bools) {
            val action = hostBackAction(mode, keeps, avatar, playlist, exit)
            val host = action != null
            for (section in MainSection.entries) for (searchReturn in listOf(null, section)) for (chrome in bools) {
                val winner = back(mode, audioKeeps = keeps, avatar = avatar, playlist = playlist, exit = exit, section = section, searchReturn = searchReturn, chrome = chrome)
                assertEquals("$mode $avatar $playlist $exit $section", winner.takeIf { it in HostBackActions }, action)
            }
            val covered = mode == PlayerMode.FULLSCREEN || mode == PlayerMode.AUDIO_HUD
            if (covered) assertTrue("$mode: the player is the host's", host)
            if (!covered && !avatar && !playlist && !exit) assertFalse("$mode: browsing Back stays the shell's", host)
        }
    }

    @Test
    fun playerBackIsTheHosts() {
        fun host(mode: PlayerMode, keeps: Boolean) = hostBackAction(mode, keeps, false, false, false)
        assertEquals(BackAction.MINIMIZE_AUDIO, host(PlayerMode.AUDIO_HUD, keeps = true))
        assertEquals(BackAction.EXIT_PLAYER, host(PlayerMode.AUDIO_HUD, keeps = false))
        assertEquals(BackAction.EXIT_PLAYER, host(PlayerMode.FULLSCREEN, keeps = true))
        assertNull(host(PlayerMode.MINI, keeps = true))
        assertNull(host(PlayerMode.AUDIO, keeps = true))
    }

    @Test
    fun longPressBackOnlyForTheMiniPlayerWithNoDialog() {
        for (mode in PlayerMode.entries) {
            assertEquals("$mode", mode == PlayerMode.MINI, isLongPressBackArmed(mode, false, false, false))
        }
        assertFalse(isLongPressBackArmed(PlayerMode.MINI, true, false, false))
        assertFalse(isLongPressBackArmed(PlayerMode.MINI, false, true, false))
        assertFalse(isLongPressBackArmed(PlayerMode.MINI, false, false, true))
    }

    @Test
    fun watchingSourceFollowsTheSectionThatArmedTheStream() {
        fun source(mode: PlayerMode, zap: MainSection?) = resolveWatchingSourceId(mode, zap, 1L, 2L, 3L)
        assertNull(source(PlayerMode.NONE, MainSection.LIVE_TV))
        assertEquals(1L, source(PlayerMode.FULLSCREEN, MainSection.LIVE_TV))
        assertEquals(2L, source(PlayerMode.MINI, MainSection.MOVIES))
        assertEquals(3L, source(PlayerMode.AUDIO, MainSection.SERIES))
        assertNull(source(PlayerMode.FULLSCREEN, MainSection.FILES))
        assertNull(source(PlayerMode.FULLSCREEN, null))
    }

    @Test
    fun browseContentAndSyncPill() {
        for (mode in PlayerMode.entries) {
            val covered = mode == PlayerMode.FULLSCREEN || mode == PlayerMode.AUDIO_HUD
            assertEquals("$mode", !covered, shouldShowBrowseContent(mode))
            assertEquals("$mode", mode != PlayerMode.FULLSCREEN, shouldShowSyncPill(mode))
        }
    }

    @Test
    fun guideOnScreen() {
        assertTrue(isGuideOnScreen(PlayerMode.NONE, false, MainSection.EPG, false))
        assertTrue(isGuideOnScreen(PlayerMode.MINI, false, MainSection.LIVE_TV, true))
        assertFalse(isGuideOnScreen(PlayerMode.NONE, false, MainSection.LIVE_TV, false))
        assertFalse(isGuideOnScreen(PlayerMode.FULLSCREEN, false, MainSection.EPG, true))
        assertFalse(isGuideOnScreen(PlayerMode.NONE, true, MainSection.EPG, true))
        assertFalse(isGuideOnScreen(PlayerMode.NONE, false, MainSection.MOVIES, true))
    }

    @Test
    fun expandAndOpenModes() {
        assertEquals(PlayerMode.AUDIO_HUD, resolveExpandMode(MainSection.FILES, MediaKind.AUDIO))
        assertEquals(PlayerMode.FULLSCREEN, resolveExpandMode(MainSection.FILES, MediaKind.VIDEO))
        assertEquals(PlayerMode.FULLSCREEN, resolveExpandMode(MainSection.LIVE_TV, MediaKind.AUDIO))
        for (mode in PlayerMode.entries) {
            val expected = if (mode == PlayerMode.MINI) PlayerMode.MINI else PlayerMode.FULLSCREEN
            assertEquals("$mode", expected, resolveOpenFullscreenMode(mode))
        }
    }

    @Test
    fun hudIsInertWhileAnyOneOverlayIsOpen() {
        fun inert(open: List<Boolean>) = isPlayerHudInert(
            open[0], open[1], open[2], open[3], open[4], open[5], open[6], open[7], open[8],
        )
        assertFalse(inert(List(9) { false }))
        for (i in 0 until 9) for (b in bools) assertEquals("$i", b, inert(List(9) { it == i && b }))
    }
}
