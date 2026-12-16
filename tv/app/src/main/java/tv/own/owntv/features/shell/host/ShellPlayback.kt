package tv.own.owntv.features.shell.host

import tv.own.owntv.core.nav.MainSection

/** The player's mode changes, as callbacks. */
internal class ShellPlayback(
    val openFullscreen: (MainSection) -> Unit,
    val expandPlayer: () -> Unit,
    val exitPlayer: () -> Unit,
    val dockPlayer: () -> Unit,
    val toAudioMode: () -> Unit,
)
