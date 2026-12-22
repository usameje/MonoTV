package tv.own.owntv.ui.components.mono

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.ui.shared.components.MonoKeyHint
import tv.own.owntv.ui.shared.components.ratingLineHeight
import tv.own.owntv.ui.shared.theme.MonoSpacing
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** What OK and holding OK do where focus is, each in a word; null when the key does nothing there. */
data class MonoHint(@StringRes val ok: Int?, @StringRes val hold: Int? = null) {
    companion object {
        /** A channel. */
        val WATCH = MonoHint(R.string.content_key_watch, R.string.content_key_options)

        /** A channel while "OK previews first" is on and another one is in the preview. */
        val PREVIEW = MonoHint(R.string.settings_panel_width_preview, R.string.content_key_options)

        /** A programme of the guide that is over and in the archive. */
        val CATCH_UP = MonoHint(R.string.content_catchup, R.string.content_key_options)

        /** A programme of the guide still to come. */
        val REMIND = MonoHint(R.string.content_remind_me, R.string.content_key_options)

        /** A film or a series. */
        val DETAILS = MonoHint(R.string.content_menu_group_details, R.string.content_key_options)

        /** A Continue watching card. */
        val PLAY = MonoHint(R.string.content_action_play, R.string.content_key_options)

        /** A category that has a menu. */
        val OPEN = MonoHint(R.string.settings_key_open, R.string.content_key_options)
    }
}

/** The hint of the place that has focus. Only the bar reads it, so a focus step redraws nothing else. */
@Stable
class MonoHintState {
    var hint by mutableStateOf<MonoHint?>(null)
        private set
    private var owner: Any? = null

    fun show(by: Any, hint: MonoHint?) {
        owner = by
        this.hint = hint
    }

    /** [by] lost focus. When another place has already said its own hint, that one stays. */
    fun clear(by: Any) {
        if (owner !== by) return
        owner = null
        hint = null
    }
}

/** The page's hints; null where there is no bar. */
internal val LocalMonoHint = staticCompositionLocalOf<MonoHintState?> { null }

/** Shows [hint] in the page's bar while this has focus. Goes before what takes the focus. */
internal fun Modifier.keyHint(hint: MonoHint?): Modifier = this then KeyHintElement(hint)

private data class KeyHintElement(val hint: MonoHint?) : ModifierNodeElement<KeyHintNode>() {
    override fun create() = KeyHintNode(hint)

    override fun update(node: KeyHintNode) = node.change(hint)
}

private class KeyHintNode(private var hint: MonoHint?) : Modifier.Node(), FocusEventModifierNode, CompositionLocalConsumerModifierNode {
    /** Where the hint is on show; null without focus. */
    private var shownIn: MonoHintState? = null

    fun change(hint: MonoHint?) {
        this.hint = hint
        shownIn?.show(this, hint)
    }

    override fun onFocusEvent(focusState: FocusState) {
        if (focusState.hasFocus) shownIn = currentValueOf(LocalMonoHint)?.also { it.show(this, hint) } else hide()
    }

    override fun onDetach() = hide()

    private fun hide() {
        shownIn?.clear(this)
        shownIn = null
    }
}

/** The room a page keeps free at the bottom for the hint bar: the TV's safe edge, one [line] and a gap between the end of the list and the caps. */
internal fun hintRoom(line: Float): Float = MonoSpacing().run { tvSafeVertical.value + line + sm.value }

@Composable
internal fun rememberHintRoom(): Dp = hintRoom(ratingLineHeight().value).dp

/**
 * The app's one hint bar: what OK and holding OK do where focus is, at most two hints, for the page's lower end
 * corner. It takes no focus and has its own free strip ([hintRoom]), so it never covers or moves anything.
 */
@Composable
internal fun MonoHintBar(hint: MonoHint?, modifier: Modifier = Modifier) {
    if (hint == null) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xl)) {
        hint.ok?.let { MonoKeyHint(listOf(KEY_OK), stringResource(it)) }
        hint.hold?.let { MonoKeyHint(listOf(stringResource(R.string.content_key_hold_ok)), stringResource(it)) }
    }
}

/** The key's own name on the remote, the same in every language; "OK" on a dialog's button is translated. */
private const val KEY_OK = "OK"

/** The bar's place in a page that fills the screen; align it to the bottom end. */
@Composable
internal fun Modifier.hintBarPlace(): Modifier =
    padding(end = MonoThemeTokens.spacing.tvSafeHorizontal, bottom = MonoThemeTokens.spacing.tvSafeVertical)
