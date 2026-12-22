package tv.own.owntv.ui.components.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.R

class MonoHintStateTest {
    private val hints = MonoHintState()
    private val card = Any()
    private val next = Any()

    @Test
    fun theHintFollowsTheFocus() {
        hints.show(card, MonoHint.WATCH)
        assertEquals(MonoHint.WATCH, hints.hint)
        hints.show(next, MonoHint.DETAILS)
        assertEquals(MonoHint.DETAILS, hints.hint)
        hints.clear(next)
        assertNull("a tab, pill or button says nothing", hints.hint)
    }

    @Test
    fun theCardLeftBehindDoesNotClearTheNextCardsHint() {
        hints.show(card, MonoHint.PLAY)
        hints.show(next, MonoHint.DETAILS)
        hints.clear(card)
        assertEquals(MonoHint.DETAILS, hints.hint)
    }

    @Test
    fun aPlaceWithoutAHintEmptiesTheBar() {
        hints.show(card, MonoHint.OPEN)
        hints.show(next, null)
        assertNull(hints.hint)
    }

    @Test
    fun everyPlaceNamesItsKeys() {
        assertEquals(MonoHint(R.string.content_key_watch, R.string.content_key_options), MonoHint.WATCH)
        assertEquals(MonoHint(R.string.content_menu_group_details, R.string.content_key_options), MonoHint.DETAILS)
        assertEquals(MonoHint(R.string.content_action_play, R.string.content_key_options), MonoHint.PLAY)
        assertEquals(MonoHint(R.string.settings_key_open, R.string.content_key_options), MonoHint.OPEN)
    }
}
