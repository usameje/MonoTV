package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.categorylock.PinEntry
import tv.own.owntv.player.keyToDigit
import tv.own.owntv.features.search.KeyboardKeyGlyph
import tv.own.owntv.features.search.KeyboardKeyIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.longPressMenuGuard
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val PanelWidth = 340.dp
private val KeyWidth = 72.dp
private val KeyHeight = 44.dp

/** The pad's rows. It reads 1-2-3 from left to right in every language, like the remote's own keys. */
private val DigitRows = listOf("123", "456", "789")
private const val FIRST_FOCUS = '5'

/**
 * The one place a PIN is typed: a compact centred panel with [title], a [line] saying what the PIN is for,
 * the digits as dots and a number pad that is ready at once. The remote's number keys type too.
 *
 * It only collects digits. [onSubmit] gets them from OK, or by itself with the sixth digit; what they open
 * is the caller's to check. The panel then stays, emptied, until the caller takes it away: a wrong PIN
 * shows as [error]. While [waitSeconds] is above 0 the pad does nothing and the same place counts down.
 * Back always calls [onDismiss].
 */
@Composable
internal fun MonoPinPanel(
    title: String,
    line: String,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
    error: String? = null,
    waitSeconds: Int = 0,
) {
    var entry by remember { mutableStateOf(PinEntry()) }
    val firstKey = remember { FocusRequester() }
    val waiting by rememberUpdatedState(waitSeconds > 0)
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { firstKey.requestFocus() }
    }
    val submit: () -> Unit = {
        entry.pin()?.takeUnless { waiting }?.let { pin ->
            // Emptied first: the next digits, or the same PIN once more, start from nothing.
            entry = PinEntry()
            runCatching { firstKey.requestFocus() }
            onSubmit(pin)
        }
    }
    val type: (Char) -> Unit = { digit ->
        if (!waiting) {
            entry = entry.plus(digit)
            if (entry.isFull) submit()
        }
    }
    val delete: () -> Unit = { if (!waiting) entry = entry.withoutLast() }
    OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true, stageScaled = false) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MonoThemeTokens.colors.scrim)
                .longPressMenuGuard()
                .onPreviewKeyEvent { typeKey(it, type, delete) }
                .trapAllFocusExit()
                .focusGroup(),
            contentAlignment = Alignment.Center,
        ) {
            PinPanelCard {
                PinPanelTexts(title, line)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { PinDots(entry.length) }
                PinStatusLine(error, waitSeconds)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    PinPad(entry, active = waitSeconds == 0, firstKey, type, delete, submit)
                }
            }
        }
    }
}

/** The remote's number and delete keys. Both halves of a press are taken, so none reaches the screen behind. */
private fun typeKey(event: KeyEvent, type: (Char) -> Unit, delete: () -> Unit): Boolean {
    val digit = keyToDigit(event.key)
    val deletes = event.key == Key.Backspace || event.key == Key.Delete || event.key == Key.Clear
    if (digit == null && !deletes) return false
    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
        if (digit != null) type(digit) else delete()
    }
    return true
}

@Composable
private fun PinPanelCard(content: @Composable () -> Unit) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Column(
        Modifier
            .padding(vertical = spacing.tvSafeVertical)
            .width(PanelWidth)
            .background(colors.popupSurface, MonoThemeTokens.shapes.large)
            .border(1.dp, colors.popupBorder, MonoThemeTokens.shapes.large)
            .verticalScroll(rememberScrollState())
            .padding(MonoSidePanelDefaults.EdgePadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MonoSidePanelDefaults.TitleGap),
    ) { content() }
}

@Composable
private fun PinPanelTexts(title: String, line: String) {
    MonoText(
        title,
        style = MonoThemeTokens.typography.heading,
        color = MonoThemeTokens.colors.onBackground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    MonoText(
        line,
        style = MonoThemeTokens.typography.meta,
        color = MonoThemeTokens.colors.onSurfaceMuted,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** One box for each possible digit, the last two fainter because a PIN may end before them. Never a digit itself. */
@Composable
private fun PinDots(filled: Int) {
    val colors = MonoThemeTokens.colors
    Row(
        Modifier.padding(top = MonoThemeTokens.spacing.xs).clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(PinEntry.MAX) { index ->
            val needed = index < PinEntry.MIN || index < filled
            Box(
                Modifier
                    .size(32.dp, 36.dp)
                    .alpha(if (needed) 1f else 0.5f)
                    .background(colors.surfaceVariant, MonoThemeTokens.shapes.small)
                    .border(1.dp, if (index == filled) colors.onBackground else colors.popupBorder, MonoThemeTokens.shapes.small),
                contentAlignment = Alignment.Center,
            ) {
                if (index < filled) Box(Modifier.size(10.dp).background(colors.onBackground, CircleShape))
            }
        }
    }
}

/** Always as tall as its longest text, so nothing moves when a message comes or goes. */
@Composable
private fun PinStatusLine(error: String?, waitSeconds: Int) {
    val text = if (waitSeconds > 0) {
        pluralStringResource(R.plurals.content_category_pin_wait, waitSeconds, waitSeconds).westernDigits()
    } else {
        error.orEmpty()
    }
    MonoText(
        text,
        style = MonoThemeTokens.typography.meta,
        color = MonoThemeTokens.colors.error,
        minLines = 2,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().semantics { if (waitSeconds == 0) liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun PinPad(
    entry: PinEntry,
    active: Boolean,
    firstKey: FocusRequester,
    type: (Char) -> Unit,
    delete: () -> Unit,
    submit: () -> Unit,
) {
    val style = MonoThemeTokens.typography.heading.control()
    val pinName = stringResource(R.string.profiles_pin)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DigitRows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { digit ->
                    PinKey(pinName, active, { type(digit) }, if (digit == FIRST_FOCUS) Modifier.focusRequester(firstKey) else Modifier) { ink ->
                        MonoText(digit.toString(), style = style, color = ink)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PinKey(stringResource(R.string.common_delete), active && entry.length > 0, delete) { ink ->
                KeyboardKeyGlyph(KeyboardKeyIcon.BACKSPACE, ink)
            }
            PinKey(pinName, active, { type('0') }) { ink -> MonoText("0", style = style, color = ink) }
            val ok = stringResource(R.string.common_ok)
            PinKey(ok, active && entry.canSubmit, submit) { ink ->
                MonoText(ok, style = MonoThemeTokens.typography.button.control(), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * A key of the pad. One that can do nothing now is dimmed but keeps its place in the focus order, so the
 * highlight never jumps or gets lost. [name] is all a screen reader says: for a digit, never which one.
 */
@Composable
private fun PinKey(
    name: String,
    active: Boolean,
    onPress: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (ink: Color) -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val press = { if (active) onPress() }
    Box(
        modifier
            .size(KeyWidth, KeyHeight)
            .background(if (focused) colors.focusFill else colors.buttonFill, MonoThemeTokens.shapes.medium)
            .clickable(interactionSource = interaction, indication = null, onClick = press)
            .clearAndSetSemantics {
                contentDescription = name
                if (!active) disabled()
                onClick { press(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.alpha(if (active) 1f else 0.45f)) { content(if (focused) colors.onFocus else colors.onBackground) }
    }
}
