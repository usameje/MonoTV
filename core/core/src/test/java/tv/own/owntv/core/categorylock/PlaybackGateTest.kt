package tv.own.owntv.core.categorylock

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.customize.ItemCategory

/** Nothing happens before the answer, and a refusal changes nothing and is said once. */
class PlaybackGateTest {

    private class Rules : PlaybackGateRules {
        var profile = 1L
        val kids = mutableSetOf<Long>()
        val locked = mutableSetOf<Long>()
        val adult = mutableSetOf<Long>()
        val gone = mutableSetOf<Long>()
        var whileChecking: suspend () -> Unit = {}

        override suspend fun activeProfile() = profile
        override suspend fun categoryExists(categoryId: Long) = categoryId !in gone
        override suspend fun allowedFor(profileId: Long, item: ItemCategory): Boolean {
            whileChecking()
            return profileId !in kids || (item is ItemCategory.Found && item.id !in adult)
        }
        override suspend fun sealed(profileId: Long, item: ItemCategory) = when (item) {
            is ItemCategory.Found -> item.id in locked
            ItemCategory.Unresolved -> locked.isNotEmpty()
        }
    }

    private val rules = Rules()
    private val gate = PlaybackGate(rules)
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val refused = mutableListOf<PlaybackAccess>()
    private val log = mutableListOf<String>()

    init {
        scope.launch { gate.refusals.collect { refused += it } }
    }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun anOpenCategoryRunsTheBlockAndSaysNothing() = runBlocking {
        assertTrue(gate.run(10L) { log += "play" })
        assertTrue(gate.run(null as Long?) { log += "play" })
        assertEquals(listOf("play", "play"), log)
        assertEquals(emptyList<PlaybackAccess>(), refused)
    }

    @Test
    fun aLockedCategoryRunsNothingAndIsSaidOnce() = runBlocking {
        rules.locked += 10
        assertFalse(gate.run(10L) { log += "play" })
        assertEquals(emptyList<String>(), log)
        assertEquals(listOf(PlaybackAccess.LOCKED), refused)
    }

    @Test
    fun aKidsProfileIsNotToldAboutTheLock() = runBlocking {
        rules.kids += 1
        rules.adult += 10
        rules.locked += 10
        assertFalse(gate.run(10L) { log += "play" })
        assertEquals(listOf(PlaybackAccess.NOT_FOR_PROFILE), refused)
    }

    @Test
    fun askingQuietlySaysNothing() = runBlocking {
        rules.locked += 10
        assertFalse(gate.allows(10L))
        assertEquals(emptyList<PlaybackAccess>(), refused)
    }

    @Test
    fun anItemWhoseCategoryIsUnknownIsRefusedOnKidsAndWhileALockIsClosed() = runBlocking {
        assertTrue(gate.allows(ItemCategory.Unresolved))
        rules.locked += 99
        assertFalse(gate.allows(ItemCategory.Unresolved))
        rules.locked.clear()
        rules.kids += 1
        assertFalse(gate.allows(ItemCategory.Unresolved))
    }

    @Test
    fun aCategoryWhoseRowIsGoneCountsAsUnknown() = runBlocking {
        rules.gone += 10
        assertTrue(gate.allows(10L))
        rules.kids += 1
        assertFalse(gate.allows(10L))
    }

    @Test
    fun aProfileSwitchedMeanwhileIsRefused() = runBlocking {
        rules.whileChecking = { rules.profile = 2 }
        assertFalse(gate.run(10L) { log += "play" })
        assertEquals(emptyList<String>(), log)
    }

    @Test
    fun noProfileIsRefused() = runBlocking {
        rules.profile = -1
        assertFalse(gate.allows(10L))
    }

    @Test
    fun theLatestPickWinsHoweverLateTheAnswers() {
        val answer = CompletableDeferred<Unit>()
        rules.whileChecking = { answer.await() }
        val picks = GatedPicks(scope, gate)
        picks.pick(10) { log += "first" }
        picks.pick(20) { log += "second" }
        assertEquals(emptyList<String>(), log)
        answer.complete(Unit)
        assertEquals(listOf("second"), log)
    }

    @Test
    fun everyStepCountsAndStartsWhereTheOneBeforeItLanded() {
        val answer = CompletableDeferred<Unit>()
        rules.whileChecking = { answer.await() }
        val picks = GatedPicks(scope, gate)
        var at = 0
        repeat(3) { picks.step({ at + 1 }, { it.toLong() }) { at = it; log += "ch $it" } }
        assertEquals(0, at)
        answer.complete(Unit)
        assertEquals(listOf("ch 1", "ch 2", "ch 3"), log)
    }

    @Test
    fun aRefusedStepStaysWhereItWas() {
        rules.locked += 1
        val picks = GatedPicks(scope, gate)
        picks.step({ 1 }, { 1L }) { log += "ch $it" }
        assertEquals(emptyList<String>(), log)
        assertEquals(listOf(PlaybackAccess.LOCKED), refused)
    }

    @Test
    fun aPickDropsTheStepsStillWaiting() {
        val answer = CompletableDeferred<Unit>()
        rules.whileChecking = { answer.await() }
        val picks = GatedPicks(scope, gate)
        picks.step({ 1 }, { 1L }) { log += "step" }
        picks.step({ 2 }, { 2L }) { log += "step" }
        picks.pick(20) { log += "pick" }
        answer.complete(Unit)
        assertEquals(listOf("pick"), log)
    }

    @Test
    fun cancelDropsEverything() {
        val answer = CompletableDeferred<Unit>()
        rules.whileChecking = { answer.await() }
        val picks = GatedPicks(scope, gate)
        picks.step({ 1 }, { 1L }) { log += "step" }
        picks.pick(20) { log += "pick" }
        picks.cancel()
        answer.complete(Unit)
        assertEquals(emptyList<String>(), log)
    }

    @Test
    fun aProfileSwitchResetsOncePerRealChange() {
        val active = MutableStateFlow(-1L)
        scope.onProfileSwitch(active) { log += "reset" }
        active.value = 1
        assertEquals(emptyList<String>(), log)
        active.value = -1
        active.value = 1
        assertEquals(emptyList<String>(), log)
        active.value = 2
        assertEquals(listOf("reset"), log)
    }
}
