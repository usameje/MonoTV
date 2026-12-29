package tv.own.owntv.features.sports

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.sports.AutoRebuild
import tv.own.owntv.core.sports.FollowedTeam
import tv.own.owntv.core.sports.GoalAlerts
import tv.own.owntv.core.sports.MinQuality
import tv.own.owntv.core.sports.SportsCatalog
import tv.own.owntv.core.sports.SportsConfig
import tv.own.owntv.core.sports.SportsRefreshPolicy
import tv.own.owntv.core.sports.model.League
import tv.own.owntv.core.sports.model.Sport
import tv.own.owntv.features.settings.SettingHelp
import tv.own.owntv.features.settings.SettingValue
import tv.own.owntv.features.settings.StageFullPage
import tv.own.owntv.features.settings.StageSettingRow
import tv.own.owntv.features.settings.StageSearchFieldRow
import tv.own.owntv.features.settings.StageSettingsHeading
import tv.own.owntv.features.settings.page.SettingsChoiceRow
import tv.own.owntv.features.settings.page.SettingsFact
import tv.own.owntv.features.settings.page.SettingsInnerRow
import tv.own.owntv.features.settings.settingHelp
import tv.own.owntv.ui.components.MoveOrderOverlay
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.format.westernDigits

/** The pages of Settings → Sports: the main page and the ones its rows open. */
private enum class SportsSettingsPage { MAIN, LEAGUES, TEAMS, ALERTS, LANGUAGES, COUNTRIES, PLAYLISTS, REMEMBERED, ABOUT }

/** Commentary languages offered (ISO 639-1, upper case): the ones provider prefixes and names carry. */
private val LANGUAGES = listOf("DE", "EN", "FR", "ES", "IT", "TR", "AR", "PT", "NL", "PL", "RU", "EL", "RO", "SV", "NO", "DA", "FI", "HU", "CS", "UR", "HI", "BN")

/** Channel countries offered: the provider prefixes ("DE|"), two letters as Settings keeps them. */
private val COUNTRIES = listOf("DE", "AT", "CH", "UK", "US", "FR", "BE", "ES", "IT", "TR", "AR", "PT", "BR", "NL", "PL", "IN", "PK", "SA", "AE", "QA", "CA", "AU", "IE", "SE", "NO", "DK")

/**
 * Settings → Sports, drawn as every Settings page is, with its sub-pages: Sports
 * and leagues (the sports, and behind each its leagues), My teams (search + suggested), Goal
 * alerts (the TV's in-player toast only), languages, countries, playlists, Remembered channels and About
 * sports data. Every value is the profile's; backups carry it.
 */
@Composable
fun SportsSettingsScreen(
    onBack: () -> Unit,
    /** OK on a followed team: its page in the Sports section. */
    onOpenTeam: (FollowedTeam) -> Unit,
    modifier: Modifier = Modifier,
    vm: SportsSettingsViewModel = koinViewModel(),
) {
    val c by vm.config.collectAsStateWithLifecycle()
    val shown by vm.shownInMenu.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf(SportsSettingsPage.MAIN) }
    /** The sport whose leagues are open. */
    var sport by rememberSaveable { mutableStateOf<Sport?>(null) }
    /** The page, and the sport, that Back came from: the focus goes to its row. */
    var from by remember { mutableStateOf<Any?>(null) }
    val fromFocus = remember(page, sport) { FocusRequester() }
    val main = { from = page; page = SportsSettingsPage.MAIN }
    // Each page opens with focus on its first row, or on the row that Back came from.
    val rowsFocus = remember(page, sport) { FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(page, sport) {
        for (attempt in 0 until 10) {
            androidx.compose.runtime.withFrameNanos { }
            if (from != null && runCatching { fromFocus.requestFocus() }.getOrDefault(false)) break
            if (runCatching { rowsFocus.requestFocus() }.getOrDefault(false)) break
        }
    }
    when (page) {
        SportsSettingsPage.MAIN -> StageFullPage(
            parents = emptyList(), title = stringResource(R.string.sports_title), count = "",
            onBack = onBack, modifier = modifier, rowsFocus = rowsFocus,
        ) { MainRows(vm, c, shown, { if (it == from) Modifier.focusRequester(fromFocus) else Modifier }) { from = null; page = it } }
        SportsSettingsPage.LEAGUES -> key(sport) {
            val leaguesCount = leaguesChosenSummary(LocalContext.current.resources, c, sport)
            StageFullPage(
                parents = emptyList(), title = sport?.let { sportLabel(it) } ?: stringResource(page.titleRes), count = leaguesCount,
                onBack = { if (sport == null) main() else { from = sport; sport = null } }, modifier = modifier, rowsFocus = rowsFocus,
            ) {
                val open = sport
                if (open == null) SportRows(vm, c, { if (it == from) Modifier.focusRequester(fromFocus) else Modifier }) { from = null; sport = it }
                else LeagueRows(vm, c, open)
            }
        }
        else -> StageFullPage(
            parents = emptyList(), title = stringResource(page.titleRes), count = "",
            onBack = main, modifier = modifier, rowsFocus = rowsFocus,
        ) {
            when (page) {
                SportsSettingsPage.TEAMS -> TeamRows(vm, c, onOpenTeam)
                SportsSettingsPage.ALERTS -> AlertRows(vm, c)
                SportsSettingsPage.LANGUAGES -> CodeRows(LANGUAGES, c.preferredLanguages(vm.appLanguage), { languageName(it) }) { code ->
                    vm.update { s -> val now = s.preferredLanguages(vm.appLanguage); s.copy(languages = if (code in now) now - code else now + code) }
                }
                SportsSettingsPage.COUNTRIES -> CodeRows(COUNTRIES, c.countries, { it }) { code ->
                    vm.update { s -> s.copy(countries = if (code in s.countries) s.countries - code else s.countries + code) }
                }
                SportsSettingsPage.PLAYLISTS -> PlaylistRows(vm, c)
                SportsSettingsPage.REMEMBERED -> RememberedRows(vm, c)
                SportsSettingsPage.ABOUT -> SettingsFact(OwnTVIcon.INFO, stringResource(R.string.sports_about), stringResource(R.string.sports_about_summary), stringResource(R.string.sports_live_refresh_description))
                SportsSettingsPage.MAIN, SportsSettingsPage.LEAGUES -> Unit
            }
        }
    }
}

private val SportsSettingsPage.titleRes: Int get() = when (this) {
    SportsSettingsPage.MAIN -> R.string.sports_title
    SportsSettingsPage.LEAGUES -> R.string.sports_leagues
    SportsSettingsPage.TEAMS -> R.string.sports_my_teams
    SportsSettingsPage.ALERTS -> R.string.sports_channel_goal_alerts
    SportsSettingsPage.LANGUAGES -> R.string.sports_languages
    SportsSettingsPage.COUNTRIES -> R.string.sports_countries
    SportsSettingsPage.PLAYLISTS -> R.string.settings_sort_playlist
    SportsSettingsPage.REMEMBERED -> R.string.sports_remembered_channels
    SportsSettingsPage.ABOUT -> R.string.sports_about
}

/** One row with its explanation, as every Settings page builds them. */
@Composable
private fun Row(icon: OwnTVIcon, title: String, desc: String?, value: SettingValue?, modifier: Modifier = Modifier, enabled: Boolean = true, okHint: Int? = null, onClick: () -> Unit) {
    val base = settingHelp(null, title, desc, value, pinnable = false)
    StageSettingRow(icon = icon, title = title, desc = desc, value = value, onClick = onClick, modifier = modifier, help = if (okHint != null) base.copy(okHint = okHint) else base, enabled = enabled)
}

internal fun formatLeaguesChosen(res: Resources, chosen: Int, total: Int): String =
    if (chosen <= 0) res.getString(R.string.sports_none_chosen)
    else res.getQuantityString(R.plurals.sports_leagues_chosen_of, chosen, chosen, total).westernDigits()

internal fun formatTeamsCount(res: Resources, count: Int): String =
    if (count <= 0) res.getString(R.string.sports_none_chosen)
    else res.getQuantityString(R.plurals.sports_team_count, count, count).westernDigits()

internal fun formatChannelsCount(res: Resources, count: Int): String =
    if (count <= 0) res.getString(R.string.sports_none_chosen)
    else res.getQuantityString(R.plurals.content_live_channel_count, count, count).westernDigits()

private fun leaguesChosenSummary(res: Resources, c: SportsConfig, sport: Sport?): String =
    if (sport == null) formatLeaguesChosen(res, SportsCatalog.leagues.count { it.key in c.leagues }, SportsCatalog.leagues.size)
    else SportsCatalog.leaguesOf(sport).let { all -> formatLeaguesChosen(res, all.count { it.key in c.leagues }, all.size) }

/** The main page: What to show · Watching · While watching · Channels · Data. */
@Composable
private fun MainRows(vm: SportsSettingsViewModel, c: SportsConfig, shown: Boolean, at: (SportsSettingsPage) -> Modifier, open: (SportsSettingsPage) -> Unit) {
    val res = LocalContext.current.resources
    val sep = stringResource(R.string.content_epg_bits_separator)
    val leagues = c.leagues
    val sports = SportsCatalog.sports.filter { s -> leagues.any { SportsCatalog.league(it)?.sport == s } }
    val leaguesSummary = leaguesChosenSummary(res, c, null)

    StageSettingsHeading(stringResource(R.string.sports_settings_what), 5, first = true)
    Row(OwnTVIcon.TILES, stringResource(R.string.sports_show_in_menu), stringResource(R.string.sports_show_in_menu_description), SettingValue.Switch(shown)) { vm.setShownInMenu(!shown) }
    Row(
        OwnTVIcon.LAYERS, stringResource(R.string.sports_leagues),
        sports.take(4).map { sportLabel(it) }.joinToString(sep).ifBlank { null },
        SettingValue.Opens(leaguesSummary),
        at(SportsSettingsPage.LEAGUES),
    ) { open(SportsSettingsPage.LEAGUES) }
    val buttons = listOf(stringResource(R.string.sports_sport_buttons_mine), stringResource(R.string.sports_sport_buttons_all))
    SettingsChoiceRow(OwnTVIcon.TILES, stringResource(R.string.sports_sport_buttons), stringResource(R.string.sports_sport_buttons_description), buttons, if (c.allSports) 1 else 0) { at ->
        vm.update { it.copy(allSports = at == 1) }
    }
    Row(OwnTVIcon.STAR, stringResource(R.string.sports_my_teams), c.teams.joinToString(", ") { it.name }.ifBlank { null }, SettingValue.Opens(formatTeamsCount(res, c.teams.size)), at(SportsSettingsPage.TEAMS)) { open(SportsSettingsPage.TEAMS) }
    Row(OwnTVIcon.EYE_OFF, stringResource(R.string.sports_spoiler_free), stringResource(R.string.sports_spoiler_free_description), SettingValue.Switch(c.spoilerFree)) {
        vm.update { it.copy(spoilerFree = !it.spoilerFree) }
    }

    StageSettingsHeading(stringResource(R.string.sports_settings_watching), 6)
    val langs = c.preferredLanguages(vm.appLanguage).map { languageName(it) }
    Row(OwnTVIcon.LANGUAGE, stringResource(R.string.sports_languages), stringResource(R.string.sports_languages_description),
        SettingValue.Opens(langs.joinToString(", ").ifBlank { stringResource(R.string.sports_any) }), at(SportsSettingsPage.LANGUAGES)) { open(SportsSettingsPage.LANGUAGES) }
    Row(OwnTVIcon.NETWORK, stringResource(R.string.sports_countries), stringResource(R.string.sports_countries_description),
        SettingValue.Opens(c.countries.joinToString(", ").ifBlank { stringResource(R.string.sports_any) }), at(SportsSettingsPage.COUNTRIES)) { open(SportsSettingsPage.COUNTRIES) }
    val qualities = MinQuality.entries.map { qualityLabel(it) }
    SettingsChoiceRow(OwnTVIcon.VIDEO, stringResource(R.string.settings_vp_cat_picture), stringResource(R.string.sports_picture_description), qualities, c.minQuality.ordinal) { at ->
        vm.update { it.copy(minQuality = MinQuality.entries[at]) }
    }
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    // Only this device's playlists count: ids restored from another device name nothing here (core WatchFilter.from).
    val chosenLists = playlists.filter { it.first in c.sourceIds }
    Row(OwnTVIcon.PLAYLIST, stringResource(R.string.settings_sort_playlist), null,
        SettingValue.Opens(if (chosenLists.isEmpty()) stringResource(R.string.sports_all_playlists) else chosenLists.joinToString(", ") { it.second }), at(SportsSettingsPage.PLAYLISTS)) { open(SportsSettingsPage.PLAYLISTS) }
    Row(OwnTVIcon.EPG, stringResource(R.string.sports_only_confirmed), stringResource(R.string.sports_only_confirmed_description), SettingValue.Switch(c.onlyConfirmed)) {
        vm.update { it.copy(onlyConfirmed = !it.onlyConfirmed) }
    }
    Row(OwnTVIcon.LAYERS, stringResource(R.string.sports_strict_filter), stringResource(R.string.sports_strict_filter_description), SettingValue.Switch(c.strictFilter)) {
        vm.update { it.copy(strictFilter = !it.strictFilter) }
    }

    StageSettingsHeading(stringResource(R.string.sports_settings_while_watching), 3)
    Row(OwnTVIcon.LIVE_TV, stringResource(R.string.sports_score_info_bar), stringResource(R.string.sports_score_info_bar_description), SettingValue.Switch(c.scoreInInfoBar)) {
        vm.update { it.copy(scoreInInfoBar = !it.scoreInInfoBar) }
    }
    Row(OwnTVIcon.BELL, stringResource(R.string.sports_channel_goal_alerts), stringResource(R.string.sports_goal_alerts_description), SettingValue.Opens(alertsSummary(c)), at(SportsSettingsPage.ALERTS)) { open(SportsSettingsPage.ALERTS) }
    val leads = SportsConfig.REMINDER_LEAD_CHOICES
    SettingsChoiceRow(OwnTVIcon.CLOCK, stringResource(R.string.sports_channel_match_reminders), stringResource(R.string.sports_match_reminders_description),
        leads.map { pluralStringResource(R.plurals.recording_minutes, it, it) }, leads.indexOf(c.reminderLeadMinutes)) { at -> vm.update { it.copy(reminderLeadMinutes = leads[at]) } }

    StageSettingsHeading(stringResource(R.string.content_channel_overlay_title), 2)
    val first = c.rememberedChannels.entries.firstOrNull()
    val rememberedLine = first?.let { (k, ch) ->
        val name = SportsCatalog.league(k)?.name ?: k.substringAfter('/')
        if (c.rememberedChannels.size == 1) stringResource(R.string.sports_remembered_one, name, ch.name)
        else pluralStringResource(R.plurals.sports_remembered_summary, c.rememberedChannels.size - 1, name, ch.name, c.rememberedChannels.size - 1)
    }
    Row(OwnTVIcon.PLAYLIST, stringResource(R.string.sports_remembered_channels), rememberedLine, SettingValue.Opens(formatChannelsCount(res, c.rememberedChannels.size)), at(SportsSettingsPage.REMEMBERED)) { open(SportsSettingsPage.REMEMBERED) }
    Row(OwnTVIcon.EPG, stringResource(R.string.sports_show_likely), stringResource(R.string.sports_show_likely_description), SettingValue.Switch(c.showLikely)) {
        vm.update { it.copy(showLikely = !it.showLikely) }
    }

    StageSettingsHeading(stringResource(R.string.sports_settings_data), 5)
    val modes = AutoRebuild.entries
    SettingsChoiceRow(OwnTVIcon.HISTORY, stringResource(R.string.sports_auto_rebuild), stringResource(R.string.sports_auto_rebuild_description),
        modes.map { rebuildLabel(it) }, c.autoRebuild.ordinal) { at -> vm.update { it.copy(autoRebuild = modes[at]) } }
    val days = SportsConfig.CALENDAR_REFRESH_CHOICES
    SettingsChoiceRow(OwnTVIcon.CALENDAR, stringResource(R.string.sports_calendar_refresh), stringResource(R.string.sports_calendar_refresh_description),
        days.map { pluralStringResource(R.plurals.sports_calendar_refresh_days, it, it) }, days.indexOf(c.calendarRefreshDays)) { at -> vm.update { it.copy(calendarRefreshDays = days[at]) } }
    val refresh = SportsRefreshPolicy.LIVE_SECONDS_CHOICES
    SettingsChoiceRow(OwnTVIcon.LIVE_TV, stringResource(R.string.sports_live_refresh), stringResource(R.string.sports_live_refresh_description),
        refresh.map { pluralStringResource(R.plurals.settings_nav_hide_after_seconds, it, it) }, refresh.indexOf(c.liveRefreshSeconds)) { at -> vm.update { it.copy(liveRefreshSeconds = refresh[at]) } }
    val rebuilding by vm.rebuilding.collectAsStateWithLifecycle()
    val rebuiltAt by vm.rebuiltAt.collectAsStateWithLifecycle()
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val last = rebuiltAt?.let { at -> (dayOf(at, locale) ?: stringResource(R.string.content_epg_today)) + sep + timeText(at) }
    Row(OwnTVIcon.REFRESH, stringResource(R.string.sports_refresh_data_now),
        if (rebuilding) stringResource(R.string.sports_rebuilding) else last?.let { stringResource(R.string.sports_last_updated, it) }, null, okHint = R.string.player_subtitles_refresh) { if (!rebuilding) vm.rebuild() }
    Row(OwnTVIcon.INFO, stringResource(R.string.sports_about), stringResource(R.string.sports_about_summary), SettingValue.Opens(null), at(SportsSettingsPage.ABOUT)) { open(SportsSettingsPage.ABOUT) }
}

/** "My teams", "Followed leagues", both, or Off — what Goal alerts covers on this profile. */
@Composable
private fun alertsSummary(c: SportsConfig): String {
    val a = c.alerts
    if (!a.enabled) return stringResource(R.string.common_off)
    return listOfNotNull(
        stringResource(R.string.sports_my_teams).takeIf { a.myTeams },
        stringResource(R.string.sports_followed_leagues).takeIf { a.followedLeagues },
    ).joinToString(", ").ifBlank { stringResource(R.string.common_on) }
}

/** An Auto rebuild choice as the row shows it: "Every 4 hours", "On every app start", "Manual". */
@Composable
private fun rebuildLabel(mode: AutoRebuild): String = when (mode) {
    AutoRebuild.APP_START -> stringResource(R.string.sports_auto_rebuild_app_start)
    AutoRebuild.MANUAL -> stringResource(R.string.settings_manual)
    else -> SportsRefreshPolicy.hoursOf(mode).let { h -> pluralStringResource(R.plurals.sports_auto_rebuild_hours, h, h) }
}

/** One reorderable list in Sports and leagues: the sports, or one sport's chosen leagues. */
private class MoveList(val title: String, val keys: List<String>, val names: List<String>, val start: Int, val commit: (List<String>) -> Unit)

private fun leagueName(l: League, cricket: String) = if (l.key == "cricket/all") cricket else l.name

/** The sports, each with how many of its leagues are chosen. Holding OK moves one; that order is the hub's and Home's. */
@Composable
private fun SportRows(vm: SportsSettingsViewModel, c: SportsConfig, at: (Sport) -> Modifier, open: (Sport) -> Unit) {
    val res = LocalContext.current.resources
    val sports = c.orderSports(SportsCatalog.sports)
    val names = sports.map { sportLabel(it) }
    val warning = stringResource(R.string.sports_load_time_warning)
    var moving by remember { mutableStateOf<MoveList?>(null) }
    val held = remember { FocusRequester() }
    var heldSport by remember { mutableStateOf<Sport?>(null) }
    AfterMove(moving != null, held)
    StageSettingsHeading(leaguesChosenSummary(res, c, null), null, first = true)
    sports.forEachIndexed { i, s ->
        key(s) {
            val all = SportsCatalog.leaguesOf(s)
            val chosen = all.count { it.key in c.leagues }
            SettingsInnerRow(
                OwnTVIcon.SPORTS, names[i], null, SettingValue.Opens(formatLeaguesChosen(res, chosen, all.size)),
                { open(s) }, at(s).then(if (s == heldSport) Modifier.focusRequester(held) else Modifier), SettingHelp(names[i], warning),
                onHold = {
                    heldSport = s
                    moving = MoveList(names[i], sports.map { it.name }, names, i) { keys -> vm.setSportOrder(keys.mapNotNull { k -> Sport.entries.firstOrNull { it.name == k } }) }
                },
                holdHint = R.string.content_move,
            )
        }
    }
    moving?.let { list -> MovePopup(list, stringResource(R.string.content_move), onDone = { moving = null }, onCancel = { moving = null }) }
}

/** One sport's leagues, each a switch, the chosen ones first in the user's order. Holding OK moves a chosen one. */
@Composable
private fun LeagueRows(vm: SportsSettingsViewModel, c: SportsConfig, sport: Sport) {
    // Ordered once (and after a move), not on every switch: a league that jumped to the top when switched on took the focus with it.
    var version by remember { mutableIntStateOf(0) }
    // A saved move orders the page again once the new order has reached the settings (the save is async).
    var pending by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(c.leagues) { if (pending) { pending = false; version++ } }
    var moving by remember { mutableStateOf<MoveList?>(null) }
    val held = remember { FocusRequester() }
    var heldKey by remember { mutableStateOf<String?>(null) }
    AfterMove(moving != null, held)
    val res = LocalContext.current.resources
    val cricket = stringResource(R.string.sports_sport_cricket)
    val all = SportsCatalog.leaguesOf(sport)
    val chosen = c.leagues.mapNotNull { k -> all.firstOrNull { it.key == k } }
    val ordered = remember(sport, version) { chosen + all.filter { it !in chosen } }
    StageSettingsHeading(formatLeaguesChosen(res, chosen.size, all.size), null, first = true)
    ordered.forEach { l ->
        key(l.key) {
            val name = leagueName(l, cricket)
            val on = l.key in c.leagues
            // Only a chosen league has a place in the order, and only with another one to change places with.
            val movable = on && chosen.size > 1
            SettingsInnerRow(
                OwnTVIcon.SPORTS, name, null, SettingValue.Switch(on), { vm.toggleLeague(l.key) },
                if (l.key == heldKey) Modifier.focusRequester(held) else Modifier, SettingHelp(name, l.country.orEmpty()),
                onHold = if (!movable) null else ({
                    heldKey = l.key
                    moving = MoveList(name, chosen.map { it.key }, chosen.map { leagueName(it, cricket) }, chosen.indexOf(l)) { keys -> vm.setLeagueOrder(keys) }
                }),
                holdHint = R.string.content_move,
            )
        }
    }
    moving?.let { list -> MovePopup(list, stringResource(R.string.content_move), onDone = { moving = null; pending = true }, onCancel = { moving = null }) }
}

/** The move window closed: the focus goes back to the row that was held. */
@Composable
private fun AfterMove(moving: Boolean, held: FocusRequester) {
    var was by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(moving) {
        if (!moving && was) {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { held.requestFocus() }
        }
        was = moving
    }
}

/** One item of [list] being moved; only OK writes the new order. */
@Composable
private fun MovePopup(list: MoveList, title: String, onDone: () -> Unit, onCancel: () -> Unit) {
    // Positions into list.keys, in the new order.
    var order by remember { mutableStateOf(list.keys.indices.toList()) }
    MoveOrderOverlay(
        title = title,
        itemNames = order.map { list.names[it] },
        activeIndex = list.start,
        icon = OwnTVIcon.SPORTS,
        onMove = { from, to -> order = order.toMutableList().apply { add(to, removeAt(from)) } },
        onCommit = { list.commit(order.map { list.keys[it] }); onDone() },
        onCancel = onCancel,
    )
}

/** The Playlist filter: All playlists, or the chosen ones (this device's live playlists). */
@Composable
private fun PlaylistRows(vm: SportsSettingsViewModel, c: SportsConfig) {
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val chosen = playlists.map { it.first }.filter { it in c.sourceIds }.toSet()
    Row(OwnTVIcon.PLAYLIST, stringResource(R.string.sports_all_playlists), null, SettingValue.Switch(chosen.isEmpty())) {
        vm.update { it.copy(sourceIds = emptySet()) }
    }
    playlists.forEach { (id, name) ->
        Row(OwnTVIcon.PLAYLIST, name, null, SettingValue.Switch(id in chosen)) {
            vm.update { s -> s.copy(sourceIds = if (id in chosen) chosen - id else chosen + id) }
        }
    }
}

/**
 * My teams: a search over the followed leagues' teams, the followed ones (OK opens the team's page,
 * Hold OK stops following), and suggestions.
 */
@Composable
private fun TeamRows(vm: SportsSettingsViewModel, c: SportsConfig, onOpenTeam: (FollowedTeam) -> Unit) {
    var query by remember { mutableStateOf("") }
    val searchFocus = remember { FocusRequester() }
    val teamFocusers = remember { mutableMapOf<String, FocusRequester>() }
    val suggestionFocusers = remember { mutableMapOf<String, FocusRequester>() }
    var pendingTeam by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var pendingSuggestion by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val searchTitle = stringResource(R.string.sports_search_teams)
    StageSearchFieldRow(
        label = searchTitle, query = query, onQueryChange = { query = it },
        modifier = Modifier.focusRequester(searchFocus),
        help = settingHelp(null, searchTitle, null, null, pinnable = false), placeholder = searchTitle,
    )
    val found by produceState(emptyList<FollowedTeam>(), query) { value = vm.searchTeams(query) }
    found.forEach { t ->
        val on = c.teams.any { it.key == t.key }
        Row(OwnTVIcon.STAR, t.name, (t.leagueName ?: sportLabel(t.sport)), SettingValue.Switch(on)) { vm.toggleTeam(t) }
    }
    if (c.teams.isNotEmpty()) {
        StageSettingsHeading(stringResource(R.string.sports_my_teams), c.teams.size)
        c.teams.forEachIndexed { index, t ->
            key(t.key) {
                val requester = remember(t.key) { teamFocusers.getOrPut(t.key) { FocusRequester() } }
                // A team with a page: OK opens it, Hold OK stops following. Athletes have none: OK stops following.
                if (hasTeamPages(t.sport)) {
                    val value = SettingValue.Opens(stringResource(R.string.sports_team_page))
                    SettingsInnerRow(
                        OwnTVIcon.STAR, t.name, t.leagueName ?: sportLabel(t.sport), SettingValue.Opens(null), { onOpenTeam(t) },
                        modifier = Modifier.focusRequester(requester),
                        help = SettingHelp(t.name, stringResource(R.string.sports_team_page)),
                        onHold = { pendingTeam = t.key to index; vm.toggleTeam(t) }, holdHint = R.string.sports_hint_follow_unfollow,
                    )
                } else {
                    Row(OwnTVIcon.STAR, t.name, (t.leagueName ?: sportLabel(t.sport)), SettingValue.Switch(true), Modifier.focusRequester(requester)) {
                        pendingTeam = t.key to index; vm.toggleTeam(t)
                    }
                }
            }
        }
    }
    val suggestions = vm.suggestions(c)
    if (suggestions.isNotEmpty()) {
        StageSettingsHeading(stringResource(R.string.sports_suggested), suggestions.size)
        suggestions.forEachIndexed { index, s ->
            key(s.key) {
                val requester = remember(s.key) { suggestionFocusers.getOrPut(s.key) { FocusRequester() } }
                val line = if (s.team != null) pluralStringResource(R.plurals.sports_watched_matches, s.plays, s.plays) else stringResource(R.string.sports_league_label)
                Row(OwnTVIcon.STAR, s.name, line, SettingValue.Action(stringResource(R.string.sports_follow)), Modifier.focusRequester(requester)) {
                    pendingSuggestion = s.key to index
                    val team = s.team
                    if (team != null) vm.toggleTeam(team) else vm.toggleLeague(s.key)
                }
            }
        }
    }
    RecoverSectionFocus(c.teams.map { it.key }, pendingTeam, teamFocusers, searchFocus) { pendingTeam = null }
    val suggestionFallback = c.teams.lastOrNull()?.let { teamFocusers[it.key] } ?: searchFocus
    RecoverSectionFocus(suggestions.map { it.key }, pendingSuggestion, suggestionFocusers, suggestionFallback) { pendingSuggestion = null }
}

/** Goal alerts on the TV: the in-player toast only (no background alerts on a television). */
@Composable
private fun AlertRows(vm: SportsSettingsViewModel, c: SportsConfig) =
    GoalAlertsRows(c.alerts) { change -> vm.update { it.copy(alerts = change(it.alerts)) } }

@Composable
internal fun GoalAlertsRows(alerts: GoalAlerts, onUpdate: ((GoalAlerts) -> GoalAlerts) -> Unit) {
    Row(OwnTVIcon.BELL, stringResource(R.string.sports_channel_goal_alerts), stringResource(R.string.sports_goal_alerts_description), SettingValue.Switch(alerts.enabled)) {
        onUpdate { it.copy(enabled = !it.enabled) }
    }
    StageSettingsHeading(stringResource(R.string.sports_alert_me_about), 2)
    Row(OwnTVIcon.STAR, stringResource(R.string.sports_my_teams), null, SettingValue.Switch(alerts.myTeams), enabled = alerts.enabled) {
        onUpdate { it.copy(myTeams = !it.myTeams) }
    }
    Row(OwnTVIcon.LAYERS, stringResource(R.string.sports_followed_leagues), stringResource(R.string.sports_followed_leagues_description), SettingValue.Switch(alerts.followedLeagues), enabled = alerts.enabled) {
        onUpdate { it.copy(followedLeagues = !it.followedLeagues) }
    }
}

/** A list of codes, each a switch: the commentary languages or the countries. */
@Composable
private fun CodeRows(codes: List<String>, chosen: Set<String>, label: @Composable (String) -> String, onToggle: (String) -> Unit) {
    codes.forEach { code -> Row(OwnTVIcon.LANGUAGE, label(code), code, SettingValue.Switch(code in chosen)) { onToggle(code) } }
}

/** Remembered channels: "Bundesliga → Sky Sport Bundesliga 1"; OK forgets it. */
@Composable
private fun RememberedRows(vm: SportsSettingsViewModel, c: SportsConfig) {
    val res = LocalContext.current.resources
    val entries = c.rememberedChannels.entries.toList()
    val keys = entries.map { it.key }
    val focusers = remember { mutableMapOf<String, FocusRequester>() }
    val emptyFocus = remember { FocusRequester() }
    var pending by remember { mutableStateOf<Pair<String, Int>?>(null) }
    if (entries.isEmpty()) {
        SettingsFact(
            OwnTVIcon.PLAYLIST, stringResource(R.string.sports_remembered_channels), formatChannelsCount(res, 0),
            modifier = Modifier.focusRequester(emptyFocus),
        )
    } else {
        entries.forEachIndexed { index, (key, ch) ->
            key(key) {
                val name = SportsCatalog.league(key)?.name ?: key.substringAfter('/')
                val requester = remember(key) { focusers.getOrPut(key) { FocusRequester() } }
                Row(OwnTVIcon.PLAYLIST, name, ch.name, SettingValue.Action(stringResource(R.string.common_delete)), Modifier.focusRequester(requester)) {
                    pending = key to index
                    vm.update { it.copy(rememberedChannels = it.rememberedChannels - key) }
                }
            }
        }
    }
    RecoverSectionFocus(keys, pending, focusers, emptyFocus) { pending = null }
}

/** Moves focus to the neighbor (or [fallback]) once a removed [pending] key leaves [keys]. */
@Composable
private fun RecoverSectionFocus(
    keys: List<String>,
    pending: Pair<String, Int>?,
    focusers: Map<String, FocusRequester>,
    fallback: FocusRequester,
    onDone: () -> Unit,
) {
    androidx.compose.runtime.LaunchedEffect(keys, pending) {
        val (removedKey, index) = pending ?: return@LaunchedEffect
        if (removedKey in keys) return@LaunchedEffect
        val target = keys.getOrNull(index.coerceAtMost(keys.lastIndex))?.let { focusers[it] } ?: fallback
        for (attempt in 0 until 10) {
            androidx.compose.runtime.withFrameNanos { }
            if (runCatching { target.requestFocus() }.getOrDefault(false)) break
        }
        onDone()
    }
}
