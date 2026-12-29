package tv.own.owntv.features.shell.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.first
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.home.GateOpenTarget
import tv.own.owntv.core.home.GateTitle
import tv.own.owntv.core.home.GateTitlesReader
import tv.own.owntv.core.launcher.LauncherDeepLink
import tv.own.owntv.core.launcher.LauncherIntegrationRepository
import tv.own.owntv.core.launcher.LauncherLaunch
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.profiles.ProfileGateSessionViewModel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.shell.ShellViewModel
import tv.own.owntv.ui.components.ToastKind

/**
 * The profile's start-up choice and launcher deep links. Both wait until the shell has registered its
 * hooks. Composed after the shell, so the shell's own first effects run first, as before.
 */
@Composable
internal fun ShellStartupEffects(
    state: ShellOverlayState,
    activeProfileId: Long?,
    pendingDeepLink: LauncherDeepLink?,
    onDeepLinkConsumed: () -> Unit,
    onSelectSection: (MainSection) -> Unit,
    onStartupSettled: () -> Unit,
) {
    val shellVm = koinViewModel<ShellViewModel>()
    var playerMode by shellVm.playerMode
    var zapSource by shellVm.zapSource
    val liveVm = koinViewModel<LiveViewModel>()
    val movieVm = koinViewModel<MovieViewModel>()
    val seriesVm = koinViewModel<SeriesViewModel>()
    val launcherIntegrationRepository = koinInject<LauncherIntegrationRepository>()
    val gateSession = koinViewModel<ProfileGateSessionViewModel>()
    val gateTitles = koinInject<GateTitlesReader>()
    var restoreFocus by state::restoreFocus
    // Per-profile startup action runs once when the authenticated shell first appears. With one unlocked
    // profile that is immediately; profile/PIN gates keep the shell out of composition until authorized.
    val resumeSettings = koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    val startupChannelUnavailable = stringResource(R.string.settings_startup_channel_unavailable)
    LaunchedEffect(Unit) {
        // Not before the shell is there to be steered.
        snapshotFlow { state.isShellRegistered }.first { it }
        val wanted = gateSession.takeWantedTitle()
        if (playerMode != PlayerMode.NONE) { onStartupSettled(); return@LaunchedEffect }
        val pid = resumeSettings.activeProfileId.first()
        // The title chosen on the start screen comes before the start-up choice, if this profile may open it.
        val opened = wanted?.let { openWantedTitle(gateTitles, pid, it, movieVm, seriesVm) { restoreFocus = false } } ?: false
        if (opened) { onStartupSettled(); return@LaunchedEffect }
        when (val startupMode = resumeSettings.startupMode(pid).first()) {
            tv.own.owntv.core.settings.StartupMode.LAST_CHANNEL -> {
                val ch = liveVm.lastWatchedLiveChannel()
                if (ch != null && playerMode == PlayerMode.NONE) {
                    // There is no caller-owned browse rail here. Let LiveViewModel build the channel's
                    // provider context instead of permanently arming a one-item list that disables CH+/CH-.
                    liveVm.watchFullscreen(ch, emptyList()) {
                        zapSource = MainSection.LIVE_TV
                        playerMode = PlayerMode.FULLSCREEN
                    }.join()
                }
            }
            // The TV Guide or Live TV on the last channel's category, the channel focused and in the preview,
            // as TiviMate opens. Live TV's list scrolls to it (revealChannel); a guide focuses its row on load.
            // The category is shown for this run, not saved as the user's pick.
            tv.own.owntv.core.settings.StartupMode.LAST_CHANNEL_GUIDE,
            tv.own.owntv.core.settings.StartupMode.LAST_CHANNEL_LIVE -> {
                val ch = liveVm.lastWatchedLiveChannel()?.takeIf { liveVm.isVisibleToActiveProfile(it) }
                val toGuide = startupMode == tv.own.owntv.core.settings.StartupMode.LAST_CHANNEL_GUIDE
                if (ch != null && playerMode == PlayerMode.NONE) {
                    // The new Live page finds the channel itself, in its cards and in its timetable.
                    liveVm.revealChannel(ch, atStart = true)
                    onSelectSection(if (toGuide) MainSection.EPG else MainSection.LIVE_TV)
                }
            }
            // Open straight to Live TV on the Favorites folder, with focus landing inside the channel list
            // (restoreFocus drives the Live page to focus the first/last channel, not the nav panel). Favorites
            // is this startup's choice, not the user's pick: the remembered category stays as it was.
            tv.own.owntv.core.settings.StartupMode.FAVORITES -> {
                onSelectSection(MainSection.LIVE_TV)
                liveVm.show(tv.own.owntv.core.live.LiveKey.Favorites)
                restoreFocus = true
            }
            tv.own.owntv.core.settings.StartupMode.SPECIFIC_CHANNEL -> {
                val ref = resumeSettings.startupChannel(pid).first()
                var launch: LauncherLaunch? = null
                if (ref != null) {
                    if (!ref.remoteId.isNullOrBlank()) {
                        launch = launcherIntegrationRepository.resolveLaunch(
                            pid,
                            LauncherDeepLink.Live(sourceId = ref.sourceId, remoteId = ref.remoteId),
                        )
                    }
                    if (launch == null) {
                        launch = launcherIntegrationRepository.resolveLaunch(
                            pid,
                            LauncherDeepLink.Live(sourceId = ref.sourceId, name = ref.name),
                        )
                    }
                    if (launch == null && ref.itemId > 0L) {
                        launch = launcherIntegrationRepository.resolveLaunch(
                            pid,
                            LauncherDeepLink.Live(sourceId = ref.sourceId, itemId = ref.itemId),
                        )
                    }
                }
                val channel = (launch as? LauncherLaunch.Live)?.channel
                if (channel != null && liveVm.isVisibleToActiveProfile(channel) && playerMode == PlayerMode.NONE) {
                    liveVm.watchFullscreen(channel, emptyList()) {
                        zapSource = MainSection.LIVE_TV
                        playerMode = PlayerMode.FULLSCREEN
                    }.join()
                } else {
                    onSelectSection(MainSection.HOME)
                    state.showToast(startupChannelUnavailable, ToastKind.ERROR)
                }
            }
            tv.own.owntv.core.settings.StartupMode.HOME -> Unit
        }
        tv.own.owntv.core.util.Perf.stamp("startup-settled")
        onStartupSettled()
    }

    LaunchedEffect(pendingDeepLink, activeProfileId) {
        // Not before the shell is there to be steered.
        snapshotFlow { state.isShellRegistered }.first { it }
        val deepLink = pendingDeepLink ?: return@LaunchedEffect
        val pid = activeProfileId ?: return@LaunchedEffect
        if (pid < 0) return@LaunchedEffect
        when (deepLink) {
            LauncherDeepLink.OpenLiveSection -> {
                onSelectSection(MainSection.LIVE_TV)
                onDeepLinkConsumed()
            }
            else -> when (val launch = launcherIntegrationRepository.resolveLaunch(pid, deepLink)) {
                is LauncherLaunch.Movie -> {
                    onSelectSection(MainSection.MOVIES)
                    movieVm.play(launch.movie, launch.startPositionMs) { state.playback.openFullscreen(MainSection.MOVIES) }
                    onDeepLinkConsumed()
                }
                is LauncherLaunch.Episode -> {
                    onSelectSection(MainSection.SERIES)
                    seriesVm.playEpisodeQueue(launch.show, launch.queue, launch.episode, launch.startPositionMs) {
                        state.playback.openFullscreen(MainSection.SERIES)
                    }
                    onDeepLinkConsumed()
                }
                is LauncherLaunch.Live -> {
                    onSelectSection(MainSection.LIVE_TV)
                    // A launcher tile has no browse rail, so arm the channel's provider context before
                    // opening the player. A bare ensurePlaying() leaves CH+/CH- with no list to step through.
                    liveVm.watchFullscreen(launch.channel, emptyList()) { state.playback.openFullscreen(MainSection.LIVE_TV) }
                    onDeepLinkConsumed()
                }
                is LauncherLaunch.Series -> {
                    onSelectSection(MainSection.SERIES)
                    seriesVm.openSeries(launch.show)
                    onDeepLinkConsumed()
                }
                null -> {
                    onDeepLinkConsumed()
                }
            }
        }
    }
}

/** Opens [title]'s details, never playback. False when [profileId] may not open it, or it is gone. */
internal suspend fun openWantedTitle(
    titles: GateTitlesReader,
    profileId: Long,
    title: GateTitle,
    movieVm: MovieViewModel,
    seriesVm: SeriesViewModel,
    onOpen: () -> Unit,
): Boolean {
    when (val target = titles.opensFor(profileId, title) ?: return false) {
        is GateOpenTarget.Movie -> movieVm.openMovie(target.movie) { onOpen(); seriesVm.closeAllSeries() }
        is GateOpenTarget.Series -> seriesVm.openSeries(target.series) { onOpen(); movieVm.closeAllMovies() }
    }
    return true
}
