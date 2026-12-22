package tv.own.owntv.features.more

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.BuildConfig
import tv.own.owntv.R
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.categorylock.PinDoor
import tv.own.owntv.core.settings.guardsPage
import tv.own.owntv.features.profiles.PinPrompt
import tv.own.owntv.features.settings.BackupScreen
import tv.own.owntv.features.settings.DeveloperScreen
import tv.own.owntv.features.settings.LocalSyncScreen
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.settings.lock.SettingsPinViewModel
import tv.own.owntv.features.settings.mono.MonoKeyHints
import tv.own.owntv.features.shell.belowShellTop
import tv.own.owntv.features.shell.components.SettingsGroup
import tv.own.owntv.features.shell.components.rememberSettingsGroupCounts
import tv.own.owntv.features.shell.mono.LocalMonoThemeId
import tv.own.owntv.player.PlaybackErrorLog
import tv.own.owntv.ui.components.OwnTVAvatar
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.monoFocusBorder
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.settings.formatSettingsCount
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeId
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private enum class MoreItem { SETTINGS, FAVORITES, HISTORY, BACKUP, LOCAL_SYNC, ERROR_LOG, ABOUT, DEVELOPER }

private val LIBRARY_PAGES = setOf(MoreItem.FAVORITES, MoreItem.HISTORY)

/** The playlist switch as an item under the profile: OK opens the menu beside [onBounds]. */
data class PlaylistSwitch(val onOpen: () -> Unit, val onBounds: (Rect?) -> Unit)

/** More in the top-tab shell. [playlist] is null when there is only one. */
data class TopTabsMore(val playlist: PlaylistSwitch?)

private val PIN_PAGES = setOf(MoreItem.BACKUP, MoreItem.LOCAL_SYNC, MoreItem.DEVELOPER)
private val SHEET_WIDTH = 256.dp

@Composable
fun MoreScreen(
    profileName: String,
    playlistLabel: String,
    avatarId: Int,
    avatarPath: String,
    onSwitchProfile: () -> Unit,
    onPickAvatar: () -> Unit,
    onOpenSettings: (group: Int?, search: Boolean) -> Unit,
    onPlayChannel: (Long) -> Unit,
    onPlayMovie: (Long, Long) -> Unit,
    onPlayEpisode: (seriesId: Long, episodeId: Long, positionMs: Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onChildFocused: () -> Unit,
    modifier: Modifier = Modifier,
    onEntryHook: (((() -> Boolean)?) -> Unit)? = null,
    restoreFocus: Boolean = false,
    onRestored: () -> Unit = {},
    topTabs: TopTabsMore? = null,
    vm: MoreCountsViewModel = koinViewModel(),
    settingsVm: SettingsViewModel = koinViewModel(),
    pinVm: SettingsPinViewModel = koinViewModel(),
) {
    val pinLock by pinVm.lock.collectAsStateWithLifecycle()
    var pinPagesUnlocked by remember(pinLock.profileId) { mutableStateOf(false) }
    var askPinFor by remember { mutableStateOf<MoreItem?>(null) }
    val pinShut: (MoreItem) -> Boolean = { it in PIN_PAGES && pinLock.guardsPage(pinPagesUnlocked) }
    var chosen by rememberSaveable { mutableStateOf(MoreItem.SETTINGS) }
    val moved = topTabs != null && chosen in LIBRARY_PAGES
    val selected by rememberUpdatedState(if (pinShut(chosen) || moved) MoreItem.SETTINGS else chosen)
    val itemFocus = remember { MoreItem.entries.associateWith { FocusRequester() } }
    val pageTarget = remember { FocusRequester() }
    var pageEntry by remember { mutableStateOf<(() -> Boolean)?>(null) }
    var pageFocused by remember { mutableStateOf(false) }
    val enterPage: () -> Boolean = { pageEntry?.invoke() ?: runCatching { pageTarget.requestFocus() }.getOrDefault(false) }
    val backToSheet: () -> Unit = { runCatching { itemFocus.getValue(selected).requestFocus() } }
    val choose: (MoreItem) -> Unit = { item ->
        when {
            !pinShut(item) -> if (item != selected) { chosen = item; pageEntry = null }
            pinLock.loaded -> askPinFor = item
        }
    }

    DisposableEffect(onEntryHook) {
        onEntryHook?.invoke { runCatching { itemFocus.getValue(selected).requestFocus() }.getOrDefault(false) }
        onDispose { onEntryHook?.invoke(null) }
    }
    LaunchedEffect(restoreFocus) {
        if (!restoreFocus) return@LaunchedEffect
        withFrameNanos { }; withFrameNanos { }
        if (!enterPage()) runCatching { itemFocus.getValue(selected).requestFocus() }
        onRestored()
    }
    BackHandler(enabled = pageFocused) { backToSheet() }

    MonoMoreScaffold(
        profileName, playlistLabel, avatarId, avatarPath, selected, itemFocus, pageTarget, topTabs, vm, settingsVm, pinVm,
        onSwitchProfile, onPickAvatar, choose, enterPage, backToSheet, onOpenSettings,
        onPlayChannel, onPlayMovie, onPlayEpisode, onOpenSeries, onChildFocused, { pageEntry = it }, { pageFocused = it }, modifier,
    )
    val pinItem = askPinFor
    val pin = pinLock.pin
    if (pinItem != null && pin != null) {
        val page = when (pinItem) {
            MoreItem.BACKUP -> R.string.settings_backup_title
            MoreItem.LOCAL_SYNC -> R.string.local_sync_title
            else -> MainSection.SETTINGS.labelRes
        }
        PinPrompt(pin, PinDoor.SETTINGS, stringResource(R.string.content_pin_unlocks, stringResource(page)), { pinPagesUnlocked = true; askPinFor = null; chosen = pinItem; pageEntry = null }, { askPinFor = null })
    }
}

@Composable
private fun MonoMoreScaffold(
    profileName: String,
    playlistLabel: String,
    avatarId: Int,
    avatarPath: String,
    selected: MoreItem,
    itemFocus: Map<MoreItem, FocusRequester>,
    pageTarget: FocusRequester,
    topTabs: TopTabsMore?,
    vm: MoreCountsViewModel,
    settingsVm: SettingsViewModel,
    pinVm: SettingsPinViewModel,
    onSwitchProfile: () -> Unit,
    onPickAvatar: () -> Unit,
    onChoose: (MoreItem) -> Unit,
    onEnterPage: () -> Boolean,
    backToSheet: () -> Unit,
    onOpenSettings: (group: Int?, search: Boolean) -> Unit,
    onPlayChannel: (Long) -> Unit,
    onPlayMovie: (Long, Long) -> Unit,
    onPlayEpisode: (Long, Long, Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onChildFocused: () -> Unit,
    setEntry: (() -> Boolean) -> Unit,
    onPageFocus: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeTheme = LocalMonoThemeId.current
    val context = LocalContext.current
    var logVersion by remember { mutableIntStateOf(0) }
    val logCount by produceState(0, logVersion) { value = withContext(Dispatchers.IO) { PlaybackErrorLog.read(context).size } }
    val spacing = MonoThemeTokens.spacing
    Box(modifier.fillMaxSize().background(MonoThemeTokens.colors.background).onFocusChanged { if (it.hasFocus) onChildFocused() }) {
        MonoMoreSheet(
            profileName, playlistLabel, avatarId, avatarPath, selected, logCount, itemFocus, topTabs, vm,
            onSwitchProfile, onPickAvatar, onChoose, onEnterPage,
        )
        MonoMorePageHost(
            selected, activeTheme, pageTarget, setEntry, { logVersion++ }, onPageFocus, backToSheet,
            onOpenSettings, onPlayChannel, onPlayMovie, onPlayEpisode, onOpenSeries, vm, settingsVm, pinVm,
            Modifier.padding(start = spacing.xl + SHEET_WIDTH + spacing.xl, top = belowShellTop(72.dp, 72.dp), end = spacing.tvSafeHorizontal, bottom = spacing.lg).fillMaxSize(),
        )
    }
}

@Composable
private fun MonoMoreSheet(
    profileName: String,
    playlistLabel: String,
    avatarId: Int,
    avatarPath: String,
    selected: MoreItem,
    logCount: Int,
    itemFocus: Map<MoreItem, FocusRequester>,
    topTabs: TopTabsMore?,
    vm: MoreCountsViewModel,
    onSwitchProfile: () -> Unit,
    onPickAvatar: () -> Unit,
    onChoose: (MoreItem) -> Unit,
    onEnterPage: () -> Boolean,
) {
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val sync by vm.sync.collectAsStateWithLifecycle()
    val lastBackup by vm.lastBackup.collectAsStateWithLifecycle()
    val playlists by vm.playlistCount.collectAsStateWithLifecycle()
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val enterKey = if (LocalLayoutDirection.current == LayoutDirection.Rtl) Key.DirectionLeft else Key.DirectionRight

    Column(
        Modifier
            .padding(start = spacing.xl, top = belowShellTop(16.dp), bottom = spacing.lg)
            .width(SHEET_WIDTH)
            .fillMaxHeight()
            .background(colors.surface, MonoThemeTokens.shapes.large)
            .padding(horizontal = spacing.md, vertical = spacing.lg)
            .focusProperties { onEnter = { runCatching { itemFocus.getValue(selected).requestFocus() } } }
            .onPreviewKeyEvent { e -> e.type == KeyEventType.KeyDown && e.key == enterKey && onEnterPage() }
            .focusGroup(),
    ) {
        MonoMoreProfileHeader(profileName, playlistLabel, playlists, avatarId, avatarPath, onSwitchProfile, onPickAvatar)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MonoMoreNavSections(
                playlistLabel, selected, logCount, topTabs, favorites.total, history.total,
                lastBackup?.at, sync.listening, itemFocus, onChoose,
            )
        }
        MonoKeyHints(
            listOf(
                stringResource(R.string.common_ok) to stringResource(R.string.content_key_select),
                "▶" to stringResource(R.string.content_key_enter),
                stringResource(R.string.common_back) to stringResource(R.string.content_key_menu),
            ),
            Modifier.padding(top = spacing.sm, start = spacing.xs),
        )
    }
}

@Composable
private fun MonoMoreNavSections(
    playlistLabel: String,
    selected: MoreItem,
    logCount: Int,
    topTabs: TopTabsMore?,
    favTotal: Int,
    historyTotal: Int,
    lastBackupAt: Long?,
    syncListening: Boolean,
    itemFocus: Map<MoreItem, FocusRequester>,
    onChoose: (MoreItem) -> Unit,
) {
    topTabs?.playlist?.let { switch ->
        DisposableEffect(Unit) { onDispose { switch.onBounds(null) } }
        MonoMoreNavItem(
            label = playlistLabel, icon = OwnTVIcon.LAYERS, value = null, selected = false, warn = false,
            onClick = switch.onOpen,
            modifier = Modifier.onGloballyPositioned { switch.onBounds(it.boundsInWindow()) },
        )
    }
    MonoMoreNavItem(stringResource(R.string.common_nav_settings), OwnTVIcon.SETTINGS, null, selected == MoreItem.SETTINGS, false, { onChoose(MoreItem.SETTINGS) }, Modifier.focusRequester(itemFocus.getValue(MoreItem.SETTINGS)))
    if (topTabs == null) {
        MonoMoreGroupLabel(stringResource(R.string.more_group_your_things))
        MonoMoreNavItem(stringResource(R.string.content_category_favorites), OwnTVIcon.FAVORITE, formatSettingsCount(favTotal), selected == MoreItem.FAVORITES, false, { onChoose(MoreItem.FAVORITES) }, Modifier.focusRequester(itemFocus.getValue(MoreItem.FAVORITES)))
        MonoMoreNavItem(stringResource(R.string.content_category_history), OwnTVIcon.HISTORY, formatSettingsCount(historyTotal), selected == MoreItem.HISTORY, false, { onChoose(MoreItem.HISTORY) }, Modifier.focusRequester(itemFocus.getValue(MoreItem.HISTORY)))
    }
    MonoMoreGroupLabel(stringResource(R.string.more_group_keep_safe))
    MonoMoreNavItem(
        stringResource(R.string.settings_backup_restore), OwnTVIcon.DOWNLOADS,
        lastBackupAt?.let { relativeShort(it).westernDigits() } ?: stringResource(R.string.common_never),
        selected == MoreItem.BACKUP, lastBackupAt == null, { onChoose(MoreItem.BACKUP) }, Modifier.focusRequester(itemFocus.getValue(MoreItem.BACKUP)),
    )
    MonoMoreNavItem(
        stringResource(R.string.local_sync_title), OwnTVIcon.PHONE,
        stringResource(if (syncListening) R.string.common_on else R.string.common_off),
        selected == MoreItem.LOCAL_SYNC, false, { onChoose(MoreItem.LOCAL_SYNC) }, Modifier.focusRequester(itemFocus.getValue(MoreItem.LOCAL_SYNC)),
    )
    MonoMoreGroupLabel(stringResource(R.string.settings_app_group))
    MonoMoreNavItem(stringResource(R.string.settings_playback_error_log), OwnTVIcon.WARNING, formatSettingsCount(logCount), selected == MoreItem.ERROR_LOG, false, { onChoose(MoreItem.ERROR_LOG) }, Modifier.focusRequester(itemFocus.getValue(MoreItem.ERROR_LOG)))
    MonoMoreNavItem(stringResource(R.string.settings_about), OwnTVIcon.INFO, BuildConfig.VERSION_NAME.westernDigits(), selected == MoreItem.ABOUT, false, { onChoose(MoreItem.ABOUT) }, Modifier.focusRequester(itemFocus.getValue(MoreItem.ABOUT)))
    if (BuildConfig.DEV_TOOLS || BuildConfig.DEBUG) {
        MonoMoreNavItem("Developer", OwnTVIcon.GEAR, "DEV", selected == MoreItem.DEVELOPER, false, { onChoose(MoreItem.DEVELOPER) }, Modifier.focusRequester(itemFocus.getValue(MoreItem.DEVELOPER)))
    }
}

@Composable
private fun MonoMoreNavItem(
    label: String,
    icon: OwnTVIcon,
    value: String?,
    selected: Boolean,
    warn: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg = when {
        focused -> colors.focusFill
        selected -> colors.surfaceVariant
        else -> Color.Transparent
    }
    val fg = if (focused) colors.onFocus else colors.onBackground
    val valueColor = when {
        focused && warn -> colors.onFocus
        focused -> colors.onFocusMuted
        warn -> colors.error
        else -> colors.onSurfaceMuted
    }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .background(bg, MonoThemeTokens.shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.md, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(icon, if (focused) colors.onFocus else colors.onSurfaceMuted, Modifier.size(16.dp))
        MonoText(label, style = MonoThemeTokens.typography.label, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (!value.isNullOrBlank()) {
            MonoText(value, style = MonoThemeTokens.typography.meta, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun MonoMorePageHost(
    selected: MoreItem,
    activeTheme: MonoThemeId,
    pageTarget: FocusRequester,
    setEntry: (() -> Boolean) -> Unit,
    onLogCountChanged: () -> Unit,
    onPageFocus: (Boolean) -> Unit,
    backToSheet: () -> Unit,
    onOpenSettings: (group: Int?, search: Boolean) -> Unit,
    onPlayChannel: (Long) -> Unit,
    onPlayMovie: (Long, Long) -> Unit,
    onPlayEpisode: (Long, Long, Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    vm: MoreCountsViewModel,
    settingsVm: SettingsViewModel,
    pinVm: SettingsPinViewModel,
    modifier: Modifier = Modifier,
) {
    Box(modifier.onFocusChanged { onPageFocus(it.hasFocus) }) {
        when (selected) {
            MoreItem.SETTINGS -> MonoSettingsLauncherPane(
                entry = pageTarget,
                groupCounts = rememberSettingsGroupCounts(settingsVm, pinVm),
                onOpenGroup = { onOpenSettings(it, false) },
                onSearch = { onOpenSettings(null, true) },
            )
            MoreItem.FAVORITES -> FavouritesPage(vm, setEntry, onPlayChannel, { onPlayMovie(it, 0L) }, onOpenSeries)
            MoreItem.HISTORY -> HistoryPage(vm, setEntry, { settingsVm.clearWatchHistory(it) }, onPlayChannel, onPlayMovie, onPlayEpisode, onOpenSeries)
            MoreItem.BACKUP -> BackupScreen(entry = pageTarget, modifier = Modifier.fillMaxSize())
            MoreItem.LOCAL_SYNC -> LocalSyncScreen(entry = pageTarget, modifier = Modifier.fillMaxSize())
            MoreItem.ERROR_LOG -> MonoErrorLogPane(setEntry = setEntry, onCountChanged = onLogCountChanged)
            MoreItem.ABOUT -> MonoAboutPane(vm = vm, activeTheme = activeTheme, entry = pageTarget, onOpenLanguage = { onOpenSettings(SettingsGroup.APP.ordinal, false) })
            MoreItem.DEVELOPER -> Box(Modifier.focusRequester(pageTarget).focusGroup()) { DeveloperScreen(onBack = backToSheet) }
        }
    }
}

@Composable
private fun MonoMoreProfileHeader(
    name: String,
    playlistLabel: String,
    playlists: Int,
    avatarId: Int,
    avatarPath: String,
    onSwitch: () -> Unit,
    onPickAvatar: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val switchInteraction = remember { MutableInteractionSource() }
    val switchFocused by switchInteraction.collectIsFocusedAsState()
    val sep = stringResource(R.string.content_epg_bits_separator)
    Row(
        Modifier.fillMaxWidth().padding(bottom = spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoMoreAvatar(name, avatarId, avatarPath, onPickAvatar)
        Column(Modifier.weight(1f)) {
            MonoText(name, style = MonoThemeTokens.typography.heading, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            MonoText(
                (playlistLabel + sep + pluralStringResource(R.plurals.more_playlist_count, playlists, playlists)).westernDigits(),
                style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier
                .height(34.dp)
                .background(if (switchFocused) colors.focusFill else colors.surfaceVariant, MonoThemeTokens.shapes.medium)
                .combinedClickable(interactionSource = switchInteraction, indication = null, onClick = onSwitch)
                .padding(horizontal = spacing.md),
            contentAlignment = Alignment.Center,
        ) {
            MonoText(stringResource(R.string.more_profile_switch), style = MonoThemeTokens.typography.button, color = if (switchFocused) colors.onFocus else colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun MonoMoreAvatar(name: String, avatarId: Int, avatarPath: String, onPickAvatar: () -> Unit) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        Modifier
            .size(40.dp)
            .monoFocusBorder(focused, CircleShape, colors.accent)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onPickAvatar),
        contentAlignment = Alignment.Center,
    ) {
        if (avatarId != -1 || avatarPath.isNotBlank()) {
            OwnTVAvatar(avatarId = avatarId, imagePath = avatarPath, modifier = Modifier.fillMaxSize().clip(CircleShape))
        } else {
            Box(Modifier.fillMaxSize().background(colors.accent, CircleShape), contentAlignment = Alignment.Center) {
                MonoText(name.take(1).uppercase(), style = MonoThemeTokens.typography.heading, color = colors.onAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun MonoMoreGroupLabel(text: String) {
    val spacing = MonoThemeTokens.spacing
    MonoText(
        text.uppercase(LocalConfiguration.current.locales[0]),
        style = MonoThemeTokens.typography.meta,
        color = MonoThemeTokens.colors.onSurfaceMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = spacing.md, end = spacing.md, top = spacing.sm, bottom = 2.dp),
    )
}

private fun relativeShort(at: Long): String =
    DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
