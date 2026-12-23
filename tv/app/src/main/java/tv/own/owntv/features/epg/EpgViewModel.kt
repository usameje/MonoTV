@file:OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class) // debounce, flatMapLatest

package tv.own.owntv.features.epg

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.EpgDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.dao.resolveExistingProfileId
import tv.own.owntv.core.epg.EpgAutoMatcher
import tv.own.owntv.core.epg.GuideCandidate
import tv.own.owntv.core.epg.GuideCandidates
import tv.own.owntv.core.parser.XtreamClient
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeSourceIds
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.categorylock.onProfileSwitch

sealed interface EpgMatchSummary {
    data object MatchedNoProgrammes : EpgMatchSummary
    data object AddPlaylist : EpgMatchSummary
    data object NoData : EpgMatchSummary
    data class AutoMatched(val applied: Int, val review: Int) : EpgMatchSummary
    data object AllMatched : EpgMatchSummary
    data class NoMatch(val channelName: String) : EpgMatchSummary
}

/**
 * What can be done with a guide programme: record, remind, watch from the archive, shift or match a
 * channel's guide. The timetable reads its own rows and re-reads them on [cacheRevision].
 */
class EpgViewModel(
    private val settings: SettingsRepository,
    private val channelDao: ChannelDao,
    private val epgDao: EpgDao,
    private val profileDao: ProfileDao,
    private val guideMatches: tv.own.owntv.core.epg.GuideMatches,
    private val epgSourceStore: tv.own.owntv.core.epg.EpgSourceStore,
    private val customize: CustomizationStore,
    private val sourceDao: SourceDao,
    private val xtream: XtreamClient,
    private val recordings: tv.own.owntv.core.recording.RecordingManager,
    /** The provider-guide half of a row, for channels whose stored guide stops short — the app-wide
     *  reader Live TV uses too, so both screens share one cache. */
    private val liveEpgReader: tv.own.owntv.core.live.LiveEpgReader,
    /** Which guide feeds are syncing right now: the guide waits for them instead of refreshing per batch. */
    private val epgActivity: tv.own.owntv.core.sync.EpgActivityTracker,
    private val reminderManager: tv.own.owntv.core.reminder.ReminderManager,
    private val archiveGuide: tv.own.owntv.core.epg.ArchiveGuideFiller,
    private val gate: tv.own.owntv.core.categorylock.PlaybackGate,
    private val guideFilter: tv.own.owntv.core.epg.GuideSourceFilter,
) : ViewModel() {

    /** The one candidate set the picker and both auto-match paths read — see [GuideCandidates]. */
    private val guideCandidates = GuideCandidates(epgDao, guideFilter)

    /** The match scan itself — core's, so the television, the phone and the single-channel run agree. */
    private val autoMatcher = EpgAutoMatcher(channelDao, guideCandidates)

    // --- Recording, from the guide ---------------------------------------------------------------

    /**
     * This profile's recordings, so a programme cell knows whether it is already spoken for.
     *
     * The whole list rather than a per-programme lookup: the guide draws hundreds of cells and a
     * query each would be hundreds of queries. There are never many recordings.
     */
    val recordingRows: StateFlow<List<tv.own.owntv.core.database.entity.RecordingEntity>> =
        settings.activeProfileId
            .flatMapLatest { pid -> if (pid < 0) flowOf(emptyList()) else recordings.observe(pid) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The recording already covering this programme, if there is one. */
    fun recordingFor(
        channel: ChannelEntity,
        programme: EpgProgrammeEntity,
    ): tv.own.owntv.core.database.entity.RecordingEntity? = recordingRows.value.firstOrNull {
        it.channelId == channel.id && it.programmeStartMs == programme.startMs &&
            it.status != tv.own.owntv.core.model.RecordingStatus.CANCELLED
    }

    /**
     * Record this programme — scheduled if it is still to come, pulled from the archive if it has
     * already been on and the channel keeps one.
     *
     * A programme that has already finished and whose channel has no catch-up cannot be recorded at
     * all; [canRecord] is what stops the button being offered for it. [onScheduled] gets the start of a
     * programme still to come once its recording is saved.
     */
    fun record(channel: ChannelEntity, programme: EpgProgrammeEntity, onScheduled: (startMs: Long) -> Unit = {}) {
        viewModelScope.launch {
            val pid = currentProfileId() ?: return@launch
            if (!gate.run(channel.categoryId) {}) return@launch
            val source = sourceDao.getById(channel.sourceId) ?: return@launch
            val now = System.currentTimeMillis()
            if (programme.stopMs <= now) {
                recordings.recordFromArchive(
                    profileId = pid,
                    channel = channel,
                    programme = programme,
                    source = source,
                    timeZone = settings.resolveCatchupTimeZone(source),
                    xtream = xtream,
                )
                return@launch
            }
            val window = recordings.windowFor(programme.startMs, programme.stopMs)
            recordings.schedule(
                tv.own.owntv.core.database.entity.RecordingEntity(
                    profileId = pid,
                    sourceId = channel.sourceId,
                    channelId = channel.id,
                    channelName = channel.name,
                    channelIconUrl = channel.logoUrl,
                    epgChannelId = channel.epgChannelId,
                    streamUrl = channel.streamUrl,
                    httpHeaders = channel.httpHeaders,
                    title = programme.title,
                    description = programme.description,
                    programmeStartMs = programme.startMs,
                    programmeStopMs = programme.stopMs,
                    startMs = window.first,
                    stopMs = window.last,
                ),
            )
            onScheduled(programme.startMs)
        }
    }

    /**
     * Whether Record can be offered for this programme at all: still to come, or already been on and
     * within a catch-up channel's archive.
     */
    fun canRecord(channel: ChannelEntity, programme: EpgProgrammeEntity, now: Long): Boolean =
        programme.stopMs > now || canCatchup(channel, programme, now)

    fun stopRecording(recording: tv.own.owntv.core.database.entity.RecordingEntity) =
        recordings.stop(recording)

    fun cancelRecording(recording: tv.own.owntv.core.database.entity.RecordingEntity) =
        recordings.cancel(recording)

    /** The standing "record every showing" rule covering this programme, or null. */
    suspend fun seriesRuleFor(
        channel: ChannelEntity,
        programme: EpgProgrammeEntity,
    ): tv.own.owntv.core.database.entity.RecordingRuleEntity? {
        val pid = currentProfileId() ?: return null
        return recordings.ruleFor(pid, channel.id, programme.title)
    }

    /** Record every future showing of this title on this channel. */
    fun recordSeries(channel: ChannelEntity, programme: EpgProgrammeEntity) {
        viewModelScope.launch {
            val pid = currentProfileId() ?: return@launch
            gate.run(channel.categoryId) { recordings.addSeriesRule(pid, channel, programme.title) }
        }
    }

    /** Stop the standing rule, and drop the showings it had queued but not yet recorded. */
    fun stopSeries(rule: tv.own.owntv.core.database.entity.RecordingRuleEntity) {
        viewModelScope.launch { recordings.removeSeriesRule(rule) }
    }

    /** Reads one channel's programmes for a span of time. */
    private val guideReader =
        tv.own.owntv.core.live.GuideReader(epgDao, epgSourceStore, sourceDao, liveEpgReader, guideFilter)

    // This profile's customizations — shared by the shift and the manual EPG match.
    private val custom: StateFlow<SectionCustomizations> = settings.activeProfileId
        .flatMapLatest { pid -> if (pid < 0) flowOf(SectionCustomizations()) else customize.observe(pid, MediaType.LIVE) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SectionCustomizations())

    /** Global guide shift in minutes; a per-channel override in [custom] wins over it. */
    private val epgOffset: StateFlow<Int> = settings.epgOffsetMinutes
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    /**
     * Ask for the past days a catch-up [channel]'s guide feed lacks, from its provider's archive. Called
     * for a row that stays on screen, so the past is there by the time the user scrolls back to it; the
     * queue, its pacing and the "once every few hours per channel" rule are core's
     * ([tv.own.owntv.core.epg.ArchiveGuideFiller]).
     */
    fun requestArchiveGuide(channel: ChannelEntity) = archiveGuide.request(channel, custom.value)

    /** The id of a channel whose past days just arrived from its provider's archive. */
    val archiveGuideAdded: kotlinx.coroutines.flow.SharedFlow<Long> get() = archiveGuide.added

    override fun onCleared() {
        // Rows of a guide nobody is looking at any more are not asked for.
        archiveGuide.forgetPending()
    }

    // Bumped when the stored guide, a match or a shift changed, so visible rows know to ask again.
    private val _cacheRevision = MutableStateFlow(0)
    val cacheRevision: StateFlow<Int> = _cacheRevision.asStateFlow()

    /** One channel's programmes from [dayStart] for a day, whole — synopsis and details — for the
     *  Program details page. Not cached: the page reads one day at a time, on demand. */
    suspend fun dayProgrammes(channel: ChannelEntity, dayStart: Long, dayEnd: Long = dayStart + DAY_MS): List<EpgProgrammeEntity> =
        guideReader.row(channel, custom.value, epgOffset.value, dayStart, dayEnd, withText = true)

    /** The whole programme — synopsis and details — for the programme block (the guide's rows leave both out). */
    suspend fun programmeFull(programmeId: Long): EpgProgrammeEntity? =
        runCatching { epgDao.programmeById(programmeId) }.getOrNull()

    init {
        viewModelScope.onProfileSwitch(settings.activeProfileId) {
            _review.value = emptyList()
            _matchSummary.value = null
        }
        // The active-playlist filter (Settings "Default" / Browse picker) changed.
        settings.defaultSourceId
            .drop(1)
            .distinctUntilChanged()
            .onEach { guideChanged() }
            .launchIn(viewModelScope)
        // A playlist's "Use the provider's guide" was switched.
        guideFilter.changes.onEach { guideChanged() }.launchIn(viewModelScope)
        // The guide's own data changed underneath an open screen — a feed added, re-synced or deleted.
        // Room reports every write to the programme table, so this waits for the writes to stop
        // rather than refreshing per batch.
        epgSourceStore.sources
            .map { sources -> sources.map { it.id } }
            .distinctUntilChanged()
            .flatMapLatest { ids ->
                if (ids.isEmpty()) flowOf(0) else combine(ids.map { epgDao.countForSource(it) }) { it.sum() }
            }
            // A big feed writes for minutes, one batch every few seconds; the debounce alone
            // refreshed the guide every time a pause crossed it, all through the sync.
            // So nothing refreshes while a feed is still syncing — the change is picked up when it ends.
            .combine(epgActivity.active.map { it.isEmpty() }.distinctUntilChanged()) { count, idle -> count to idle }
            .filter { (_, idle) -> idle }
            .map { (count, _) -> count }
            .distinctUntilChanged()
            .debounce(GUIDE_DATA_SETTLE_MS)
            // The first value is the guide as it already stands — unless a sync was running when the
            // screen opened, in which case the first value is that sync's result and must be loaded.
            .drop(if (epgActivity.active.value.isEmpty()) 1 else 0)
            .onEach { guideChanged() }
            .launchIn(viewModelScope)
        // A channel's past days arrived from the provider's archive (asked for by requestArchiveGuide).
        // They are stored apart from every feed, so the count above does not move.
        archiveGuide.added
            .onEach { guideChanged() }
            .launchIn(viewModelScope)
    }

    /** Visible guide rows read again. */
    private fun guideChanged() {
        _cacheRevision.value++
    }

    /** True when a programme can be played from the archive: a catch-up channel, already started, and
     *  still inside the channel's archive window. The Guide gates its "Watch from start" button on this. */
    fun canCatchup(channel: ChannelEntity, programme: EpgProgrammeEntity, now: Long): Boolean {
        if (!channel.catchup || programme.startMs > now) return false
        val windowMs = channel.catchupDays.coerceAtLeast(1) * 24L * 60 * 60 * 1000
        return now - programme.startMs <= windowMs
    }

    // --- Programme reminders ----------------------------------------------------------

    /** This profile's reminders: the bell in a cell, and "Reminder set" on the programme's button. */
    val reminderRows: StateFlow<List<tv.own.owntv.core.database.entity.ReminderEntity>> =
        settings.activeProfileId
            .flatMapLatest { pid -> if (pid < 0) flowOf(emptyList()) else reminderManager.observe(pid) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** How early a reminder comes (Settings › Sources & guide › Reminder time) — the menu's "5 min before". */
    val reminderLeadMinutes: StateFlow<Int> = settings.reminderLeadMinutes
        .stateIn(viewModelScope, SharingStarted.Eagerly, tv.own.owntv.core.reminder.ReminderSchedule.DEFAULT_LEAD_MINUTES)

    fun reminderFor(channel: ChannelEntity, programme: EpgProgrammeEntity): tv.own.owntv.core.database.entity.ReminderEntity? =
        reminderRows.value.firstOrNull { it.channelId == channel.id && it.startMs == programme.startMs }

    /** Remind me — or, when this programme already has a reminder, take it away again. [onDone] hears which. */
    fun toggleReminder(channel: ChannelEntity, programme: EpgProgrammeEntity, onDone: (added: Boolean) -> Unit = {}) {
        viewModelScope.launch {
            reminderFor(channel, programme)?.let { reminderManager.dismiss(it.id); onDone(false); return@launch }
            val pid = currentProfileId() ?: return@launch
            val added = reminderManager.add(
                pid, channel.id, channel.name, channel.epgChannelId, programme.title,
                programme.startMs, programme.stopMs, reminderLeadMinutes.value,
            )
            if (added) onDone(true)
        }
    }

    /** The channel's current manual EPG match (or null if auto-matched). */
    fun currentEpgMatch(channel: ChannelEntity): String? = custom.value.epgMatchResolver.epgIdFor(channel)

    /** The channel's own guide shift in minutes, or null when it follows the global offset. */
    fun currentEpgShift(channel: ChannelEntity): Int? =
        tv.own.owntv.core.epg.EpgShift.overrideFor(custom.value, channel)

    /** The global guide shift — the per-channel dialog's "follow global" default. */
    fun globalEpgShift(): Int = epgOffset.value

    /** Shift this channel's guide by [minutes] (null → follow the global offset), then refresh. */
    fun setEpgShift(channel: ChannelEntity, minutes: Int?) {
        viewModelScope.launch {
            val pid = settings.activeProfileId.first()
            val key = CustomizeKeys.channel(channel)
            customize.setEpgShift(pid, MediaType.LIVE, key, minutes)
            // Rows re-read the shift from `custom` — wait for the DataStore edit to land there first,
            // or the refresh below can still render with the old offset.
            kotlinx.coroutines.withTimeoutOrNull(1_000) { custom.first { it.epgShifts[key]?.toIntOrNull() == minutes } }
            guideChanged()
        }
    }

    /** Set/clear a channel's manual EPG match (null clears → auto-match), then reload the guide. */
    fun setEpgMatch(channel: ChannelEntity, epgChannelId: String?) {
        viewModelScope.launch {
            val pid = settings.activeProfileId.first()
            if (!epgChannelId.isNullOrBlank()) {
                matchInBackground(pid, mapOf(CustomizeKeys.channel(channel) to epgChannelId))
            } else {
                customize.setEpgMatch(pid, MediaType.LIVE, CustomizeKeys.channel(channel), null)
                kotlinx.coroutines.withTimeoutOrNull(1_000) { custom.first { CustomizeKeys.channel(channel) !in it.epgMatches } }
                guideChanged()
            }
        }
    }

    /**
     * Save [matches] (channel key → guide id) in one write and fill their programmes — core's
     * [tv.own.owntv.core.epg.GuideMatches], which also queues a guide re-sync for what the cached guide
     * cannot give — then refresh the guide. In the BACKGROUND, so the match action/spinner returns at once.
     */
    private fun matchInBackground(profileId: Long, matches: Map<String, String>) {
        viewModelScope.launch {
            val ids = matches.values.map { it.trim().lowercase() }.filterTo(HashSet()) { it.isNotBlank() }
            if (ids.isEmpty()) return@launch
            val fetching = runCatching { guideMatches.match(profileId, matches) }.getOrDefault(false)
            kotlinx.coroutines.withTimeoutOrNull(1_000) { custom.first { it.epgMatches.keys.containsAll(matches.keys) } }
            guideChanged()
            // Single-channel match (manual pick / review Accept / single auto-match): if the feed has no
            // current-or-upcoming programmes for it, its guide row will be empty even though the match
            // succeeded — say so, instead of leaving the user staring at a blank row (the provider simply
            // hasn't published a current schedule for that channel). Not while a re-sync is on its way.
            if (ids.size == 1 && !fetching) {
                val upcoming = runCatching { epgDao.countUpcomingForChannel(ids.first(), System.currentTimeMillis(), guideFilter.hidden()) }.getOrDefault(1)
                if (upcoming == 0) {
                    _matchSummary.value = EpgMatchSummary.MatchedNoProgrammes
                }
            }
        }
    }


    // ---- Smart EPG matching: scan channels with no working guide and match them by name ----

    /** A proposed EPG match for a channel that didn't auto-resolve confidently enough to apply. */
    data class EpgMatchSuggestion(
        val channel: ChannelEntity,
        val epgChannelId: String,
        val epgName: String?,
        val score: Double,
    )

    private val _matching = MutableStateFlow(false)
    val matching: StateFlow<Boolean> = _matching.asStateFlow()

    /** Low-confidence suggestions awaiting the user's accept/skip (high-confidence ones auto-apply). */
    private val _review = MutableStateFlow<List<EpgMatchSuggestion>>(emptyList())
    val review: StateFlow<List<EpgMatchSuggestion>> = _review.asStateFlow()

    /**
     * The review window's "Include guide logos" tick. Starts ticked when some EPG source already has
     * "Use this guide's logos" on; while ticked, every match this run makes also turns that option on for
     * the EPG sources that carry a logo for it.
     */
    private val _includeGuideLogos = MutableStateFlow(false)
    val includeGuideLogos: StateFlow<Boolean> = _includeGuideLogos.asStateFlow()

    fun setIncludeGuideLogos(include: Boolean) {
        _includeGuideLogos.value = include
    }

    /** Guide ids the current run applied on its own, before the review window opened. */
    private var runApplied: List<String> = emptyList()

    private suspend fun includeLogosIfTicked(epgIds: List<String>) {
        if (_includeGuideLogos.value) tv.own.owntv.core.epg.EpgLogoStore.includeLogosFor(settings, epgDao, guideFilter, runApplied + epgIds)
    }

    private suspend fun openReview(suggestions: List<EpgMatchSuggestion>) {
        if (suggestions.isNotEmpty()) _includeGuideLogos.value = settings.epgUseLogos.first().isNotEmpty()
        _review.value = suggestions
    }

    /** One-line outcome of the last auto-match run, shown as a transient banner. */
    private val _matchSummary = MutableStateFlow<EpgMatchSummary?>(null)
    val matchSummary: StateFlow<EpgMatchSummary?> = _matchSummary.asStateFlow()

    /**
     * The outcome of a bulk run, once, as it finishes — for the shell to say when the Guide is not on
     * screen. A run outlives leaving the Guide, and its review waits in [review] for the Guide to come
     * back, but nothing said so: someone who pressed Auto-match and went to watch a channel never knew
     * there was a review waiting, or that the run had finished at all.
     */
    private val _matchFinished = MutableSharedFlow<EpgMatchSummary>(extraBufferCapacity = 1)
    val matchFinished: SharedFlow<EpgMatchSummary> = _matchFinished.asSharedFlow()

    private fun finishRun(summary: EpgMatchSummary) {
        _matchSummary.value = summary
        _matchFinished.tryEmit(summary)
    }

    /**
     * Scan every channel that has no working guide (no manual match and its tvg-id isn't in the EPG
     * feed), match it by name, auto-apply high-confidence hits and queue the rest for review.
     */
    fun autoMatchEpg() {
        if (_matching.value) return
        viewModelScope.launch {
            _matching.value = true
            try {
                val pid = settings.activeProfileId.first()
                // The playlist(s) the guide is showing (the top-right choice), not every playlist on the
                // profile: with a 400-channel playlist picked it scored a 55k lineup too.
                val playlistIds = if (pid < 0) emptyList() else activeSourceIds(settings, sourceDao, pid, MediaType.LIVE)
                if (playlistIds.isEmpty()) { _matchSummary.value = EpgMatchSummary.AddPlaylist; return@launch }
                val cust = customize.observe(pid, MediaType.LIVE).first()

                val outcome = autoMatcher.run(cust, playlistIds)
                if (!outcome.hadCandidates) { finishRun(EpgMatchSummary.NoData); return@launch }

                runApplied = outcome.applied.map { it.second }
                openReview(outcome.review.map {
                    EpgMatchSuggestion(it.channel, it.epgChannelId, it.displayName, it.score)
                })
                val applied = outcome.applied.size
                finishRun(when {
                    applied == 0 && outcome.review.isEmpty() -> EpgMatchSummary.AllMatched
                    // Everything found pointed at a guide channel with nothing scheduled. Saying
                    // "matched" here would be a success message for a row that stays blank.
                    applied == 0 && outcome.withheldForNoProgrammes == outcome.review.size ->
                        EpgMatchSummary.MatchedNoProgrammes
                    else -> EpgMatchSummary.AutoMatched(applied, outcome.review.size)
                })
                // The confident hits, saved in one write and filled off the spinner.
                if (applied > 0) matchInBackground(pid, outcome.applied.toMap())
            } finally {
                _matching.value = false
            }
        }
    }

    /**
     * Auto-match a SINGLE channel by name (Guide long-press → "Auto-match"). Surfaces the best candidate
     * in the same review dialog (one entry, so no accept/skip-all) for the user to accept or skip, rather
     * than applying silently — or reports none found.
     */
    fun autoMatchOne(channel: ChannelEntity) {
        if (_matching.value) return
        viewModelScope.launch {
            _matching.value = true
            try {
                val best = autoMatcher.one(channel)
                if (best == null) {
                    _matchSummary.value = EpgMatchSummary.NoMatch(channel.name)
                } else {
                    // Show it in the review dialog (accept/skip) instead of applying silently. acceptSuggestion
                    // persists the match + fills the guide; dismissSuggestion just drops it.
                    runApplied = emptyList()
                    openReview(listOf(EpgMatchSuggestion(channel, best.epgChannelId, best.displayName, best.score)))
                    // Say so up front when the winner's guide channel is empty, instead of letting the
                    // user accept it and find a blank row.
                    if (!best.hasProgrammes) _matchSummary.value = EpgMatchSummary.MatchedNoProgrammes
                }
            } finally {
                _matching.value = false
            }
        }
    }

    /** Accept a reviewed suggestion → persist the match and drop it from the review list. */
    fun acceptSuggestion(s: EpgMatchSuggestion) {
        viewModelScope.launch {
            val pid = settings.activeProfileId.first()
            _review.value = _review.value.filterNot { it.channel.id == s.channel.id }
            includeLogosIfTicked(listOf(s.epgChannelId))
            matchInBackground(pid, mapOf(CustomizeKeys.channel(s.channel) to s.epgChannelId))
        }
    }

    /** Skip a suggestion without matching it (just remove it from the review list). */
    fun dismissSuggestion(s: EpgMatchSuggestion) {
        _review.value = _review.value.filterNot { it.channel.id == s.channel.id }
    }

    /** Accept every remaining suggestion at once, then clear the review list and reload the guide. */
    fun acceptAllSuggestions() {
        val all = _review.value
        if (all.isEmpty()) return
        viewModelScope.launch {
            val pid = settings.activeProfileId.first()
            _review.value = emptyList()
            includeLogosIfTicked(all.map { it.epgChannelId })
            matchInBackground(pid, all.associate { CustomizeKeys.channel(it.channel) to it.epgChannelId })
        }
    }

    /** The one-line outcome beside Auto-match EPG goes after a while. */
    fun clearSummary() {
        _matchSummary.value = null
    }

    /** Close the review list / clear the summary banner. */
    fun clearReview() {
        // Closing the window still honours the tick for the matches the run applied on its own.
        if (_review.value.isNotEmpty() && runApplied.isNotEmpty()) viewModelScope.launch { includeLogosIfTicked(emptyList()) }
        _review.value = emptyList()
        _matchSummary.value = null
    }

    /** Guide channels for the manual "Match EPG" picker, ranked so ones resembling [channelName]
     *  come first. The candidate set is core's and is filtered by no source — see [GuideCandidates]. */
    suspend fun availableEpgChannels(channelName: String, query: String): List<GuideCandidate> {
        currentProfileId() ?: return emptyList()
        return guideCandidates.forPicker(channelName, query)
    }

    private suspend fun currentProfileId(): Long? {
        val preferred = settings.activeProfileId.first()
        return if (preferred >= 0) profileDao.resolveExistingProfileId(preferred) else null
    }

    companion object {
        private const val DAY_MS = 24L * 60 * 60 * 1000

        // Must be longer than the gap between two batch writes, or it coalesces nothing and the guide
        // reloads per batch. Measured on a real television: batches land 2.3-6.1 s apart.
        private const val GUIDE_DATA_SETTLE_MS = 10_000L
    }
}
