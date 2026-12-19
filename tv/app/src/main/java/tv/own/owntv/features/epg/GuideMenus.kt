package tv.own.owntv.features.epg

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.ReminderEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.live.LivePlate
import tv.own.owntv.features.live.reminderLeadText
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.jumpLazyListTo
import tv.own.owntv.ui.components.mono.MonoMenuGroupLabel
import tv.own.owntv.ui.components.mono.MonoMenuHeader
import tv.own.owntv.ui.components.mono.MonoMenuItem
import tv.own.owntv.ui.components.mono.MonoMenuPopupHost
import tv.own.owntv.ui.components.mono.MonoPopupDialog
import tv.own.owntv.ui.components.mono.MonoSwitchTrack
import tv.own.owntv.ui.components.mono.MonoToolPill
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.epg.formatChannelLabel
import tv.own.owntv.ui.shared.epg.matchScorePercent
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val GuideSortOrder = listOf(
    SettingsRepository.GuideSort.PROVIDER to OwnTVIcon.SORT,
    SettingsRepository.GuideSort.ALPHA to OwnTVIcon.SORT,
    SettingsRepository.GuideSort.CATCHUP to OwnTVIcon.REWIND,
    SettingsRepository.GuideSort.FAVORITES to OwnTVIcon.FAVORITE,
)

/** Compatibility bridge for legacy callers (e.g., VodStage) delegating to near-opaque [MonoMenuPopupHost]. */
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun GuideMenuHost(
    x: Float,
    top: Dp,
    width: Dp,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    MonoMenuPopupHost(
        width = width.coerceAtLeast(320.dp),
        onDismiss = onDismiss,
        alignment = Alignment.Center,
        content = content,
    )
}

/** Programme options menu (Hold OK / Menu) using near-opaque MonoMenuPanel. */
@Composable
internal fun GuideProgrammeMenu(
    title: String,
    subtitle: String,
    actions: GuideProgrammeActions,
    leadMinutes: Int,
    onDetails: () -> Unit,
    onDismiss: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val locale = Locale.current.platformLocale
    MonoMenuPopupHost(width = 360.dp, onDismiss = onDismiss, alignment = Alignment.CenterEnd) {
        MonoMenuHeader(title = title, subtitle = subtitle)
        MonoMenuGroupLabel(stringResource(R.string.content_menu_group_details).uppercase(locale))
        MonoMenuItem(
            text = stringResource(R.string.content_programme_details),
            icon = OwnTVIcon.INFO,
            onClick = { onDismiss(); onDetails() },
            modifier = Modifier.focusRequester(focus),
        )
        GuideProgrammeWatchSection(actions, leadMinutes, locale, onDismiss)
        GuideProgrammeRecordChannelSection(actions, locale, onDismiss)
    }
}

@Composable
private fun GuideProgrammeWatchSection(
    actions: GuideProgrammeActions,
    leadMinutes: Int,
    locale: java.util.Locale,
    onDismiss: () -> Unit,
) {
    val formatTime = rememberSystemTimeFormatter()
    val player = actions.catchupPlayer
    val playerLabel = stringResource(
        when (player) {
            SettingsRepository.CatchupPlayer.ASK -> R.string.settings_catchup_player_ask
            SettingsRepository.CatchupPlayer.INTERNAL -> R.string.settings_catchup_player_internal
            SettingsRepository.CatchupPlayer.EXTERNAL -> R.string.settings_catchup_player_external
        },
    )
    MonoMenuGroupLabel(stringResource(R.string.content_menu_group_new).uppercase(locale))
    MonoMenuItem(
        text = stringResource(if (actions.reminderSet) R.string.content_reminder_set else R.string.content_remind_me),
        icon = OwnTVIcon.BELL,
        value = if (actions.reminderSet) null else reminderLeadText(leadMinutes).westernDigits(),
        checked = actions.reminderSet,
        enabled = actions.onReminder != null,
        onClick = { actions.onReminder?.invoke(); onDismiss() },
    )
    MonoMenuGroupLabel(stringResource(R.string.content_menu_group_watch).uppercase(locale))
    MonoMenuItem(text = stringResource(R.string.content_epg_watch_channel), icon = OwnTVIcon.LIVE_TV, onClick = { onDismiss(); actions.onWatchChannel() })
    MonoMenuItem(
        text = stringResource(R.string.content_epg_watch_start),
        icon = OwnTVIcon.REWIND,
        value = if (actions.onWatchFromStart == null && actions.startsAt > System.currentTimeMillis()) {
            stringResource(R.string.content_epg_after_time, formatTime(actions.startsAt).westernDigits())
        } else {
            null
        },
        enabled = actions.onWatchFromStart != null,
        onClick = { onDismiss(); actions.onWatchFromStart?.invoke() },
    )
    MonoMenuItem(
        text = stringResource(R.string.settings_catchup_player) + "…",
        icon = OwnTVIcon.EXTERNAL,
        value = playerLabel,
        onClick = {
            val all = SettingsRepository.CatchupPlayer.entries
            actions.onCatchupPlayer(all[(all.indexOf(player) + 1) % all.size])
        },
    )
}

@Composable
private fun GuideProgrammeRecordChannelSection(
    actions: GuideProgrammeActions,
    locale: java.util.Locale,
    onDismiss: () -> Unit,
) {
    MonoMenuGroupLabel(stringResource(R.string.content_menu_group_record).uppercase(locale))
    MonoMenuItem(text = actions.recordLabel, icon = OwnTVIcon.REC, iconFilled = true, enabled = actions.onRecord != null, onClick = { actions.onRecord?.invoke(); onDismiss() })
    MonoMenuItem(
        text = stringResource(if (actions.seriesActive) R.string.recording_stop_series else R.string.recording_record_series),
        icon = OwnTVIcon.REC,
        iconFilled = true,
        enabled = actions.onSeries != null,
        onClick = { actions.onSeries?.invoke(); onDismiss() },
    )
    MonoMenuItem(text = stringResource(R.string.recording_from_archive), icon = OwnTVIcon.REWIND, enabled = actions.onRecordFromCatchup != null, onClick = { actions.onRecordFromCatchup?.invoke(); onDismiss() })
    MonoMenuGroupLabel(stringResource(R.string.content_menu_group_channel).uppercase(locale))
    MonoMenuItem(
        text = stringResource(if (actions.isFavorite) R.string.content_epg_remove_favourite else R.string.content_epg_add_favourite),
        icon = OwnTVIcon.FAVORITE,
        onClick = { actions.onFavorite(); onDismiss() },
    )
    actions.onAutoMatch?.let { run ->
        MonoMenuItem(text = stringResource(R.string.content_epg_match_button), icon = OwnTVIcon.SPARKLE, onClick = { onDismiss(); run() })
    }
    actions.onPickEpg?.let { run ->
        MonoMenuItem(text = stringResource(R.string.content_epg_pick_manually), icon = OwnTVIcon.EPG, onClick = { onDismiss(); run() })
    }
    actions.onEpgOffset?.let { run ->
        MonoMenuItem(text = stringResource(R.string.content_epg_time_offset), icon = OwnTVIcon.CLOCK, value = actions.epgOffsetValue?.westernDigits(), onClick = { onDismiss(); run() })
    }
}

/** Compact Record menu for a programme. */
@Composable
internal fun GuideRecordMenu(title: String, actions: GuideProgrammeActions, onDismiss: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    MonoMenuPopupHost(width = 320.dp, onDismiss = onDismiss, alignment = Alignment.Center) {
        MonoMenuHeader(title = title)
        MonoMenuItem(
            text = actions.recordLabel,
            icon = OwnTVIcon.REC,
            iconFilled = true,
            enabled = actions.onRecord != null,
            onClick = { actions.onRecord?.invoke(); onDismiss() },
            modifier = Modifier.focusRequester(focus),
        )
        actions.onSeries?.let { run ->
            MonoMenuItem(
                text = stringResource(if (actions.seriesActive) R.string.recording_stop_series else R.string.recording_record_series),
                icon = OwnTVIcon.REC,
                iconFilled = true,
                onClick = { run(); onDismiss() },
            )
        }
    }
}

/** Guide Order & display toggles menu (near-opaque Mono popup). */
@Composable
internal fun GuideOrderMenu(
    current: SettingsRepository.GuideSort,
    onPick: (SettingsRepository.GuideSort) -> Unit,
    showEmpty: Boolean,
    onShowEmpty: (Boolean) -> Unit,
    showPreview: Boolean,
    onShowPreview: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    MonoMenuPopupHost(width = 340.dp, onDismiss = onDismiss, alignment = Alignment.Center) {
        MonoMenuHeader(title = stringResource(R.string.content_epg_order_title), subtitle = stringResource(R.string.content_epg_order_hint))
        GuideSortOrder.forEach { (sort, icon) ->
            val selected = sort == current || (sort == SettingsRepository.GuideSort.PROVIDER && current == SettingsRepository.GuideSort.LIVE_TV)
            MonoMenuItem(
                text = guideSortLabel(sort),
                icon = icon,
                checked = selected,
                onClick = { onPick(sort); onDismiss() },
                modifier = if (selected) Modifier.focusRequester(focus) else Modifier,
            )
        }
        MonoMenuGroupLabel(stringResource(R.string.content_menu_group_show).uppercase(Locale.current.platformLocale))
        MonoMenuItem(
            text = stringResource(R.string.content_epg_show_empty),
            icon = OwnTVIcon.EYE_OFF,
            value = stringResource(if (showEmpty) R.string.common_on else R.string.common_off),
            onClick = { onShowEmpty(!showEmpty); onDismiss() },
        )
        MonoMenuItem(
            text = stringResource(R.string.content_epg_show_preview),
            icon = OwnTVIcon.VIDEO,
            value = stringResource(if (showPreview) R.string.common_on else R.string.common_off),
            onClick = { onShowPreview(!showPreview); onDismiss() },
        )
    }
}

/** Hold OK / Menu on a gap or channel without guide data. */
@Composable
internal fun GuideChannelMenu(
    channel: ChannelEntity,
    isFavorite: Boolean,
    epgOffsetValue: String,
    showNumber: Boolean,
    onWatch: () -> Unit,
    onFavorite: () -> Unit,
    onAutoMatch: () -> Unit,
    onPickEpg: () -> Unit,
    onEpgOffset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val locale = Locale.current.platformLocale
    MonoMenuPopupHost(width = 360.dp, onDismiss = onDismiss, alignment = Alignment.CenterEnd) {
        MonoMenuHeader(
            title = formatChannelLabel(channel.number, showNumber, ProviderTags.parse(channel.name).name),
            subtitle = stringResource(R.string.content_epg_no_programme),
        )
        MonoMenuGroupLabel(stringResource(R.string.content_menu_group_watch).uppercase(locale))
        MonoMenuItem(text = stringResource(R.string.content_epg_watch_channel), icon = OwnTVIcon.LIVE_TV, onClick = { onDismiss(); onWatch() }, modifier = Modifier.focusRequester(focus))
        MonoMenuGroupLabel(stringResource(R.string.content_menu_group_channel).uppercase(locale))
        MonoMenuItem(
            text = stringResource(if (isFavorite) R.string.content_epg_remove_favourite else R.string.content_epg_add_favourite),
            icon = OwnTVIcon.FAVORITE,
            onClick = { onFavorite(); onDismiss() },
        )
        MonoMenuItem(text = stringResource(R.string.content_epg_match_button), icon = OwnTVIcon.SPARKLE, onClick = { onDismiss(); onAutoMatch() })
        MonoMenuItem(text = stringResource(R.string.content_epg_pick_manually), icon = OwnTVIcon.EPG, onClick = { onDismiss(); onPickEpg() })
        MonoMenuItem(text = stringResource(R.string.content_epg_time_offset), icon = OwnTVIcon.CLOCK, value = epgOffsetValue.westernDigits(), onClick = { onDismiss(); onEpgOffset() })
    }
}

/** Day switcher popup for the Guide toolbar. */
@Composable
internal fun GuideDayMenu(days: List<Long>, currentDay: Long, onPick: (Long) -> Unit, onDismiss: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    MonoMenuPopupHost(width = 300.dp, onDismiss = onDismiss, alignment = Alignment.Center) {
        days.forEach { day ->
            MonoMenuItem(
                text = guideDayLabel(day),
                icon = OwnTVIcon.CALENDAR,
                checked = day == currentDay,
                onClick = { onPick(day); onDismiss() },
                modifier = if (day == currentDay) Modifier.focusRequester(focus) else Modifier,
            )
        }
    }
}

/** Catch-up player chooser popup from the Guide grid. */
@Composable
internal fun GuideCatchupChooser(onInternal: () -> Unit, onExternal: () -> Unit, onDismiss: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    MonoMenuPopupHost(width = 340.dp, onDismiss = onDismiss, alignment = Alignment.Center) {
        MonoMenuHeader(title = stringResource(R.string.settings_catchup_player), subtitle = stringResource(R.string.content_epg_player_choice_description))
        MonoMenuItem(text = stringResource(R.string.content_epg_own_player), icon = OwnTVIcon.PLAY, onClick = { onDismiss(); onInternal() }, modifier = Modifier.focusRequester(focus))
        MonoMenuItem(text = stringResource(R.string.content_epg_external_player), icon = OwnTVIcon.EXTERNAL, onClick = { onDismiss(); onExternal() })
    }
}

/** Auto-match EPG review popup built on near-opaque [MonoPopupDialog]. */
@Composable
internal fun GuideReviewPopup(
    suggestions: List<EpgViewModel.EpgMatchSuggestion>,
    matchedCount: Int?,
    includeLogos: Boolean,
    onIncludeLogos: (Boolean) -> Unit,
    onAccept: (EpgViewModel.EpgMatchSuggestion) -> Unit,
    onSkip: (EpgViewModel.EpgMatchSuggestion) -> Unit,
    onAcceptAll: () -> Unit,
    onSkipAll: () -> Unit,
    onDone: () -> Unit,
    chNavEnabled: Boolean,
    chNavUpSkip: Int,
    chNavDownSkip: Int,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val rowFocus = remember { HashMap<Int, FocusRequester>() }
    fun acceptFocus(i: Int) = rowFocus.getOrPut(i) { FocusRequester() }
    val bulkFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var focusedRow by remember { mutableIntStateOf(0) }
    var listFocused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(60); runCatching { acceptFocus(0).requestFocus() } }
    val eyebrow = listOfNotNull(
        stringResource(R.string.content_epg_match_button),
        matchedCount?.let { pluralStringResource(R.plurals.content_epg_channels_matched, it, it).westernDigits() },
    ).joinToString(" · ")
    MonoPopupDialog(
        onDismiss = onDone,
        title = pluralStringResource(R.plurals.content_epg_review_count, suggestions.size, suggestions.size).westernDigits(),
        body = stringResource(R.string.content_epg_review_description),
        width = 760.dp,
        scroll = false,
    ) {
        BackHandler { onDone() }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = spacing.sm)) {
            OwnTVIcon(OwnTVIcon.SPARKLE, colors.accent, Modifier.size(14.dp))
            MonoText(eyebrow, style = MonoThemeTokens.typography.meta, color = colors.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp)
                .onFocusChanged { listFocused = it.hasFocus }
                .chNavPaging(
                    enabled = chNavEnabled,
                    upSkip = chNavUpSkip,
                    downSkip = chNavDownSkip,
                    isFocused = { listFocused },
                    lastIndex = { suggestions.lastIndex },
                    currentTargetIndex = { focusedRow },
                    onJumpToIndex = { i -> scope.jumpLazyListTo(listState, i) { acceptFocus(i).requestFocus() } },
                ),
        ) {
            itemsIndexed(suggestions, key = { _, s -> s.channel.id }, contentType = { _, _ -> "review_row" }) { index, s ->
                GuideReviewRow(s, { onAccept(s) }, { onSkip(s) }, acceptFocus(index), bulkFocus) { focusedRow = index }
            }
        }
        Spacer(Modifier.height(spacing.md))
        GuideReviewFooter(suggestions.size > 1, includeLogos, onIncludeLogos, onSkipAll, onAcceptAll, onDone, bulkFocus)
    }
}

@Composable
private fun GuideReviewFooter(
    showBulk: Boolean,
    includeLogos: Boolean,
    onIncludeLogos: (Boolean) -> Unit,
    onSkipAll: () -> Unit,
    onAcceptAll: () -> Unit,
    onDone: () -> Unit,
    bulkFocus: FocusRequester,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .heightIn(min = 38.dp)
                .background(if (focused) colors.focusFill else colors.surfaceVariant, MonoThemeTokens.shapes.pill)
                .combinedClickable(interactionSource = interaction, indication = null) { onIncludeLogos(!includeLogos) }
                .padding(horizontal = spacing.md, vertical = spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MonoText(
                stringResource(R.string.content_epg_include_logos),
                style = MonoThemeTokens.typography.meta,
                color = if (focused) colors.onFocus else colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            MonoSwitchTrack(checked = includeLogos, onFocusSurface = focused)
        }
        Spacer(Modifier.weight(1f))
        if (showBulk) {
            PillButton(stringResource(R.string.content_epg_skip_all), onClick = onSkipAll)
            PillButton(stringResource(R.string.content_epg_accept_all), onClick = onAcceptAll, modifier = Modifier.focusRequester(bulkFocus))
        }
        PillButton(
            stringResource(R.string.common_done),
            onClick = onDone,
            primary = true,
            modifier = if (showBulk) Modifier else Modifier.focusRequester(bulkFocus),
        )
    }
}

@Composable
private fun GuideReviewRow(
    s: EpgViewModel.EpgMatchSuggestion,
    onAccept: () -> Unit,
    onSkip: () -> Unit,
    acceptFocus: FocusRequester,
    bulkFocus: FocusRequester,
    onFocused: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    var hasFocus by remember { mutableStateOf(false) }
    val pct = stringResource(R.string.common_percent, matchScorePercent(s.score)).westernDigits()
    Row(
        Modifier
            .fillMaxWidth()
            .height(50.dp)
            .onFocusChanged { hasFocus = it.hasFocus; if (it.hasFocus) onFocused() }
            .background(if (hasFocus) colors.surfaceVariant else Color.Transparent, MonoThemeTokens.shapes.medium)
            .padding(horizontal = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LivePlate(s.channel.displayLogoUrl, 40.dp, 28.dp, radius = 6.dp)
        MonoText(s.channel.name, style = MonoThemeTokens.typography.label, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Content, textAlign = TextAlign.Start, modifier = Modifier.width(170.dp))
        MonoText("→", style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            MonoText(s.epgName ?: s.epgChannelId, style = MonoThemeTokens.typography.meta, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Content, textAlign = TextAlign.Start, modifier = Modifier.weight(1f, fill = false))
            Box(Modifier.background(colors.surfaceVariant, MonoThemeTokens.shapes.small).padding(horizontal = 6.dp, vertical = 2.dp)) {
                MonoText(pct, style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.SemiBold), color = colors.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        MonoToolPill(text = stringResource(R.string.content_epg_accept), icon = OwnTVIcon.CHECK, onClick = onAccept, modifier = Modifier.focusRequester(acceptFocus))
        MonoToolPill(text = stringResource(R.string.content_epg_skip), icon = OwnTVIcon.CLOSE, onClick = onSkip, modifier = Modifier.focusProperties { right = bulkFocus })
    }
}

/** Programme reminder prompt shown over any screen (including player) in near-opaque Mono dialog. */
@Composable
internal fun ReminderPrompt(
    reminder: ReminderEntity,
    onWatch: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val focus = remember { FocusRequester() }
    LaunchedEffect(reminder.id) { delay(60); runCatching { focus.requestFocus() } }
    val eyebrow = reminderEyebrow(reminder)
    MonoPopupDialog(
        onDismiss = onDismiss,
        title = reminder.title,
        width = 480.dp,
        buttons = {
            PillButton(stringResource(R.string.common_dismiss), onClick = onDismiss)
            PillButton(
                stringResource(R.string.content_epg_watch_channel),
                onClick = onWatch,
                primary = true,
                modifier = Modifier.focusRequester(focus),
            )
        },
    ) {
        BackHandler { onDismiss() }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            OwnTVIcon(OwnTVIcon.BELL, colors.accent, Modifier.size(16.dp))
            MonoText(
                text = eyebrow,
                style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.Medium),
                color = colors.accent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
            )
        }
    }
}
