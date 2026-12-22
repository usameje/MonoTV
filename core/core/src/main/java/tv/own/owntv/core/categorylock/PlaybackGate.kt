package tv.own.owntv.core.categorylock

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.ItemCategory
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.settings.SettingsRepository

/** What the gate reads, fresh at every question. */
interface PlaybackGateRules {
    suspend fun activeProfile(): Long

    /** Whether the category still has a row; without one nobody can say what it held. */
    suspend fun categoryExists(categoryId: Long): Boolean

    /** The kids-profile rule. [item] is [ItemCategory.Unresolved] when its category is not known. */
    suspend fun allowedFor(profileId: Long, item: ItemCategory): Boolean

    suspend fun sealed(profileId: Long, item: ItemCategory): Boolean
}

/**
 * The one question before anything plays, previews, records, downloads or opens a Details page: may the
 * active profile have it now? Ask through [run], before changing any state, and do everything inside its
 * block, opening the player included: a refusal then leaves the screen exactly as it was, and says so once
 * through [refusals].
 */
class PlaybackGate(private val rules: PlaybackGateRules) {

    private val _refusals = MutableSharedFlow<PlaybackAccess>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** One event for each refused [run]; the shell shows the message. */
    val refusals: SharedFlow<PlaybackAccess> = _refusals.asSharedFlow()

    /** The answer for the profile active now. A profile that changes while it is read is refused. */
    suspend fun check(item: ItemCategory): PlaybackAccess {
        val profile = rules.activeProfile()
        if (profile < 0) return PlaybackAccess.NOT_FOR_PROFILE
        val known = if (item is ItemCategory.Found && item.id != null && !rules.categoryExists(item.id)) ItemCategory.Unresolved else item
        val access = playbackAccess({ rules.allowedFor(profile, known) }, { rules.sealed(profile, known) })
        return if (rules.activeProfile() == profile) access else PlaybackAccess.NOT_FOR_PROFILE
    }

    /** [check] without a message, for a preview, a list or a second look right before a stream opens. */
    suspend fun allows(item: ItemCategory): Boolean = check(item) == PlaybackAccess.ALLOWED

    suspend fun allows(categoryId: Long?): Boolean = allows(ItemCategory.Found(categoryId))

    /** Runs [block] when [item] is allowed; otherwise says so and runs nothing. True when it ran. */
    suspend fun run(item: ItemCategory, block: suspend () -> Unit): Boolean {
        val access = check(item)
        if (access != PlaybackAccess.ALLOWED) {
            _refusals.tryEmit(access)
            return false
        }
        block()
        return true
    }

    suspend fun run(categoryId: Long?, block: suspend () -> Unit): Boolean = run(ItemCategory.Found(categoryId), block)
}

/** [PlaybackGateRules] over the profile, the locks and the categories as they are stored. */
class StoredPlaybackGateRules(
    private val settings: SettingsRepository,
    private val customize: CustomizationStore,
    private val profileDao: ProfileDao,
    private val categoryDao: CategoryDao,
) : PlaybackGateRules {
    override suspend fun activeProfile(): Long = settings.activeProfileIdNow()

    override suspend fun categoryExists(categoryId: Long): Boolean = categoryDao.getById(categoryId) != null

    override suspend fun allowedFor(profileId: Long, item: ItemCategory): Boolean = when (item) {
        is ItemCategory.Found -> AdultCategoryClassifier.allows(profileId, item.id, profileDao, categoryDao)
        ItemCategory.Unresolved -> profileDao.getById(profileId)?.isKids == false
    }

    override suspend fun sealed(profileId: Long, item: ItemCategory): Boolean = customize.sealsItem(profileId, item)
}

/**
 * The gate for a screen where one press follows another. [pick] is a choice: the latest wins, and it drops
 * whatever still waits for an answer. [step] is a CH+/- press: every step counts and they run in order,
 * each one looking for its target only when the step before it is done. Main thread only.
 */
class GatedPicks(private val scope: CoroutineScope, private val gate: PlaybackGate) {
    private var pending: Job? = null
    private var generation = 0

    /** The job ends when [action] has run or was refused. */
    fun pick(categoryId: Long?, action: () -> Unit): Job {
        val mine = ++generation
        pending?.cancel()
        return scope.launch { gate.run(categoryId) { if (mine == generation) action() } }.also { pending = it }
    }

    fun <T : Any> step(next: () -> T?, categoryOf: (T) -> Long?, action: (T) -> Unit) {
        val mine = generation
        val before = pending
        pending = scope.launch {
            before?.join()
            if (mine != generation) return@launch
            val target = next() ?: return@launch
            gate.run(categoryOf(target)) { if (mine == generation) action(target) }
        }
    }

    /** Drops every press still waiting. */
    fun cancel() {
        generation++
        pending?.cancel()
        pending = null
    }
}

/**
 * Calls [reset] each time the active profile really changes, never for the first one: what a screen
 * remembers of a profile (a selection, an open page, a search) must not show up in the next one.
 */
fun CoroutineScope.onProfileSwitch(activeProfileId: Flow<Long>, reset: () -> Unit): Job =
    launch { activeProfileId.filter { it >= 0 }.distinctUntilChanged().drop(1).collect { reset() } }
