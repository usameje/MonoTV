package tv.own.owntv.features.shell.host

import tv.own.owntv.core.nav.MainSection

/**
 * The player's guide button. Closing the player asks the page behind it to go on as it was left, and that wish
 * would win over the guide: so the guide is asked for as a section of its own, on the channel that was playing.
 */
internal fun openGuideFromPlayer(
    exitPlayer: () -> Unit,
    hooks: () -> ShellNavigationHooks?,
    onSelectSection: (MainSection) -> Unit,
    revealPlaying: () -> Unit,
) {
    exitPlayer()
    hooks()?.onShortcutSection?.invoke(MainSection.EPG)
    revealPlaying()
    onSelectSection(MainSection.EPG)
}
