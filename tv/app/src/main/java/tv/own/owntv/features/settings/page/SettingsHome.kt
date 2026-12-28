package tv.own.owntv.features.settings.page

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import tv.own.owntv.R
import tv.own.owntv.core.sports.FollowedTeam
import tv.own.owntv.features.customize.CategoriesPage
import tv.own.owntv.features.more.MonoErrorLogPane
import tv.own.owntv.features.settings.DnsSettingsScreen
import tv.own.owntv.features.settings.EpgSourcesScreen
import tv.own.owntv.features.settings.ManageSourcesScreen
import tv.own.owntv.features.settings.MetadataSettingsScreen
import tv.own.owntv.features.settings.NetworkSettingsScreen
import tv.own.owntv.features.settings.OpenSubtitlesAccountScreen
import tv.own.owntv.features.settings.SubtitleStylePage
import tv.own.owntv.features.settings.WeatherSettingsScreen
import tv.own.owntv.features.sports.SportsSettingsScreen
import tv.own.owntv.ui.components.mono.heroBarHeight
import tv.own.owntv.ui.components.mono.rememberHeroLines
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** What another part of the app asks Settings to open with. */
internal data class SettingsLinks(
    val start: SettingsStart? = null,
    /** The guide's "Add a guide": the guide sources with the form open. */
    val addGuide: Boolean = false,
    /** The start page's "Add a playlist": the playlists with the form open. */
    val addPlaylist: Boolean = false,
    val onTaken: () -> Unit = {},
)

/** Settings behind its lock: the page with its menu, or the page of one setting. */
@Composable
internal fun SettingsHome(
    uiZoomPercent: Int,
    onSetZoom: (Int) -> Unit,
    links: SettingsLinks,
    onFocusBar: () -> Unit,
    onBack: () -> Unit,
    onOpenSportsTeam: (FollowedTeam) -> Unit,
    onOpenDownloads: () -> Unit,
    onEntryHook: ((() -> Boolean)?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberSettingsPageState(links.start)
    var addGuide by remember { mutableStateOf(false) }
    var addPlaylist by remember { mutableStateOf(false) }
    LaunchedEffect(links.start, links.addGuide, links.addPlaylist) {
        if (links.addGuide) { addGuide = true; state.jump(SettingsPlace.PLAYLISTS, SettingsSub.GUIDES, "guides") }
        if (links.addPlaylist) { addPlaylist = true; state.jump(SettingsPlace.PLAYLISTS, SettingsSub.PLAYLISTS, "playlists") }
        links.start?.let { if (state.sub == null && it.place != state.place) state.enter(it.place) }
        links.onTaken()
    }
    // The page a link asks for comes at once, not after a glimpse of the menu.
    if (links.addGuide || links.addPlaylist) return
    val sub = state.sub
    if (sub == null) {
        val env = rememberSettingsEnv(state, onOpenDownloads)
        ServiceCheckRun(env.services, state.place)
        SettingsPage(state, { settingsCards(env, it, uiZoomPercent) }, onFocusBar, onBack, modifier, onEntryHook)
        SettingsSheetHost(env, uiZoomPercent, onSetZoom)
        ProfileSheetsHost(env)
        return
    }
    val close = { addGuide = false; addPlaylist = false; state.close() }
    val page = modifier.padding(top = heroBarHeight(rememberHeroLines()).dp + MonoThemeTokens.spacing.sm)
    when (sub) {
        SettingsSub.PLAYLISTS -> ManageSourcesScreen(
            onBack = close, modifier = page, startOnAdd = addPlaylist,
            onAddGuide = { addGuide = true; state.jump(SettingsPlace.PLAYLISTS, SettingsSub.GUIDES, "guides") },
        )
        SettingsSub.GUIDES -> EpgSourcesScreen(onBack = close, modifier = page, startOnAdd = addGuide)
        SettingsSub.SPORTS -> SportsSettingsScreen(onBack = close, onOpenTeam = onOpenSportsTeam, modifier = page)
        SettingsSub.CATEGORIES -> CategoriesPage(onFocusBar, close, onEntryHook, modifier)
        SettingsSub.ERROR_LOG -> ErrorLogPage(close, onEntryHook, page)
        else -> SimpleSubPage(sub, close, page)
    }
}

@Composable
private fun SimpleSubPage(sub: SettingsSub, onBack: () -> Unit, modifier: Modifier) = when (sub) {
    SettingsSub.WEATHER -> WeatherSettingsScreen(onBack = onBack, modifier = modifier)
    SettingsSub.SUBTITLE_STYLE -> SubtitleStylePage(onBack = onBack, modifier = modifier)
    SettingsSub.OPEN_SUBTITLES -> OpenSubtitlesAccountScreen(onBack = onBack, modifier = modifier)
    SettingsSub.PROXY -> NetworkSettingsScreen(onBack = onBack, modifier = modifier)
    SettingsSub.DNS -> DnsSettingsScreen(onBack = onBack, modifier = modifier)
    SettingsSub.TMDB -> MetadataSettingsScreen(onBack = onBack, modifier = modifier)
    else -> Unit
}

/** More's error log, opened from the row here. */
@Composable
private fun ErrorLogPage(onBack: () -> Unit, onEntryHook: ((() -> Boolean)?) -> Unit, modifier: Modifier) {
    BackHandler(onBack = onBack)
    var entry by remember { mutableStateOf<(() -> Boolean)?>(null) }
    DisposableEffect(Unit) { onDispose { onEntryHook(null) } }
    LaunchedEffect(entry) {
        val enter = entry ?: return@LaunchedEffect
        onEntryHook(enter)
        repeat(ENTER_FRAMES) {
            androidx.compose.runtime.withFrameNanos { }
            if (runCatching { enter() }.getOrDefault(false)) return@LaunchedEffect
        }
    }
    val spacing = MonoThemeTokens.spacing
    Column(modifier.fillMaxSize().padding(horizontal = spacing.tvSafeHorizontal)) {
        MonoText(
            stringResource(R.string.settings_playback_error_log),
            style = MonoThemeTokens.typography.title,
            color = MonoThemeTokens.colors.onBackground,
            modifier = Modifier.padding(bottom = spacing.lg),
            maxLines = 1,
        )
        MonoErrorLogPane(setEntry = { entry = it }, onCountChanged = {})
    }
}

private const val ENTER_FRAMES = 20
