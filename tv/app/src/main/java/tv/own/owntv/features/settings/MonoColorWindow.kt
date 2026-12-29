package tv.own.owntv.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import tv.own.owntv.ui.components.mono.LocalPanelRows
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.hsvToHex
import tv.own.owntv.ui.theme.parseAccentHex
import tv.own.owntv.ui.components.mono.MonoWindowButton
import tv.own.owntv.ui.components.mono.MonoWindowButtons
import tv.own.owntv.ui.components.mono.MonoPanelNote
import tv.own.owntv.ui.components.mono.MonoPopupDialog
import tv.own.owntv.ui.shared.components.MonoSidePanelSection
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.shared.text.MonoText
import androidx.compose.ui.unit.dp

/** One preset swatch of [MonoColorWindow]: its colour, its name, whether it is stored, and what picking it stores. */
class ColorChoice(val color: Color, val label: String, val chosen: Boolean = false, val pick: () -> Unit)

/**
 * The colour picker: presets, the colour in use ("Yours"), a hex code and the HSV field, with [preview] under
 * them. [onLive] receives the picked hex a beat after the picker moves; Cancel / Back call [onCancel]; "Use this
 * color" calls [onDone] with the picked hex, or null when a preset was the last choice (already stored).
 */
@Composable
internal fun MonoColorWindow(
    title: String,
    presets: List<ColorChoice>,
    start: Color,
    current: Color,
    onLive: (String) -> Unit,
    onCancel: () -> Unit,
    onDone: (String?) -> Unit,
    onDismiss: () -> Unit,
    preview: @Composable () -> Unit,
) {
    val seed = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(start.toArgb(), it) } }
    var hue by remember { mutableFloatStateOf(seed[0]) }
    var sat by remember { mutableFloatStateOf(seed[1]) }
    var value by remember { mutableFloatStateOf(seed[2]) }
    var moved by remember { mutableStateOf(false) }
    var fromPicker by remember { mutableStateOf(false) }
    val picked = hsvToHex(hue, sat, value)
    var hexInput by remember { mutableStateOf(picked.removePrefix("#")) }
    // The picker applies as it moves, a beat behind so a held key does not write every step.
    LaunchedEffect(hue, sat, value) {
        if (!moved) return@LaunchedEffect
        kotlinx.coroutines.delay(120)
        onLive(picked)
        if (fromPicker) hexInput = picked.removePrefix("#")
    }
    val cancel = { onCancel(); onDismiss() }
    val setColor = { c: Color ->
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(c.toArgb(), hsv)
        hue = hsv[0]; sat = hsv[1]; value = hsv[2]
    }

    MonoPopupDialog(onDismiss = cancel, title = title, width = WINDOW_WIDTH) {
        Row(Modifier.fillMaxWidth().padding(top = MonoThemeTokens.spacing.sm), horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.lg)) {
            Column(Modifier.weight(1f)) {
                ColorPresets(presets, current) { choice ->
                    moved = false
                    fromPicker = false
                    choice.pick()
                    setColor(choice.color)
                    hexInput = hsvToHex(hue, sat, value).removePrefix("#")
                }
                CompositionLocalProvider(LocalPanelRows provides true) {
                    StageFieldRow(
                        icon = OwnTVIcon.PENCIL,
                        label = stringResource(R.string.settings_hex_code),
                        value = hexInput,
                        onValueChange = { s ->
                            fromPicker = false
                            hexInput = s.removePrefix("#").take(6)
                            parseAccentHex(hexInput)?.let { c -> moved = true; setColor(c) }
                        },
                        placeholder = "4E952A",
                    )
                }
                MonoSidePanelSection(stringResource(R.string.settings_panel_width_preview))
                preview()
            }
            Column(Modifier.weight(1f)) {
                // The colours run left to right in every language, so the point and the keys must too.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    ColorField(
                        hue = hue, sat = sat, value = value,
                        onHue = { moved = true; fromPicker = true; hue = it },
                        onSat = { moved = true; fromPicker = true; sat = it },
                        onValue = { moved = true; fromPicker = true; value = it },
                    )
                }
                MonoPanelNote(stringResource(R.string.settings_accent_picker_hint))
            }
        }
        MonoWindowButtons(
            listOf(
                MonoWindowButton(stringResource(R.string.common_cancel), cancel),
                MonoWindowButton(stringResource(R.string.settings_use_color), { onDone(if (moved) picked else null); onDismiss() }),
            ),
        )
    }
}

private val WINDOW_WIDTH = 640.dp

/** Which preset gets focus when the colour window opens: the chosen one, or -1 for "Yours". */
internal fun startingPresetIndex(chosen: List<Boolean>): Int = chosen.indexOfFirst { it }

/** The preset colours, plus "Yours" when none matches; focus starts on whichever is chosen at opening. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ColorPresets(presets: List<ColorChoice>, current: Color, onPick: (ColorChoice) -> Unit) {
    val start = remember { startingPresetIndex(presets.map { it.chosen }) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
    MonoSidePanelSection(stringResource(R.string.settings_presets))
    androidx.compose.foundation.layout.FlowRow(
        Modifier.padding(start = MonoSidePanelDefaults.TextInset, bottom = MonoThemeTokens.spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
    ) {
        presets.forEachIndexed { i, choice ->
            Swatch(choice.color, choice.label, chosen = choice.chosen, onClick = { onPick(choice) }, modifier = if (i == start) Modifier.focusRequester(first) else Modifier)
        }
        if (presets.none { it.chosen }) {
            Swatch(current, stringResource(R.string.settings_accent_yours), chosen = true, onClick = {}, modifier = if (start < 0) Modifier.focusRequester(first) else Modifier)
        }
    }
}

/**
 * The keys of a box you enter with OK: OK toggles editing, Back leaves it, and while editing ◀ ▶ go to
 * [onX] and ▲ ▼ to [onY] (all consumed, so focus stays put). Outside editing every key passes on.
 */
private fun boxKeys(
    e: androidx.compose.ui.input.key.KeyEvent,
    editing: Boolean,
    setEditing: (Boolean) -> Unit,
    onY: ((Int) -> Unit)? = null,
    onX: (Int) -> Unit,
): Boolean {
    val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
    // Back leaves on its release: the popup closes on Back's release, so that one must be consumed here.
    if (e.key == Key.Back) {
        if (!editing) return false
        if (e.type == KeyEventType.KeyUp) setEditing(false)
        return true
    }
    if (e.type != KeyEventType.KeyDown) return editing && (ok || e.key in Arrows)
    return when {
        ok -> { setEditing(!editing); true }
        !editing -> false
        e.key == Key.DirectionLeft -> { onX(-1); true }
        e.key == Key.DirectionRight -> { onX(1); true }
        e.key == Key.DirectionUp -> { onY?.invoke(-1); true }
        e.key == Key.DirectionDown -> { onY?.invoke(1); true }
        else -> false
    }
}

private val Arrows = setOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown)

/** A preset swatch with its name: a ring around the focused one, a check in the one in use. */
@Composable
private fun Swatch(color: Color, label: String, chosen: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier
                .size(38.dp)
                .border(2.dp, if (focused) colors.focusFill else Color.Transparent, CircleShape)
                .clickable(interaction, indication = null, onClick = onClick)
                .padding(4.dp)
                .background(color, CircleShape)
                .border(1.dp, colors.popupBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (chosen) OwnTVIcon(OwnTVIcon.CHECK, if (color.luminance() > 0.5f) Color.Black else Color.White, Modifier.size(16.dp))
        }
        MonoText(
            label, style = MonoThemeTokens.typography.meta, color = if (focused || chosen) colors.onBackground else colors.onSurfaceMuted,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/**
 * The saturation/brightness square and the hue bar, each its own focus stop: focus
 * rings it, OK goes in, then the square moves its point freely (◀ ▶ saturation, ▲ ▼ brightness) and the
 * bar its hue (◀ ▶); OK or Back comes out. Outside, the D-pad only moves focus, so nothing changes by
 * passing over them.
 */
@Composable
private fun ColorField(hue: Float, sat: Float, value: Float, onHue: (Float) -> Unit, onSat: (Float) -> Unit, onValue: (Float) -> Unit) {
    val hueColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f)))
    val shape = MonoThemeTokens.shapes.medium
    Column {
        EditBox(
            shape = shape,
            onX = { dx -> onSat((sat + dx * 0.04f).coerceIn(0f, 1f)) },
            onY = { dy -> onValue((value - dy * 0.04f).coerceIn(0f, 1f)) },
        ) {
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .height(165.dp)
                    .clip(shape)
                    .background(Brush.horizontalGradient(listOf(Color.White, hueColor)))
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black))),
            ) {
                val dot = 15.dp
                Box(
                    Modifier
                        .offset(x = (maxWidth - dot) * sat.coerceIn(0f, 1f), y = (maxHeight - dot) * (1f - value).coerceIn(0f, 1f))
                        .size(dot)
                        .drawBehind {
                            val r = size.minDimension / 2f
                            drawCircle(Color.Black.copy(alpha = 0.5f), radius = r + 1.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                            drawCircle(Color.White, radius = r - 0.75f.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f.dp.toPx()))
                        },
                )
            }
        }
        EditBox(
            shape = CircleShape,
            modifier = Modifier.padding(top = 11.dp),
            onX = { dx -> onHue(((hue + dx * 4f) % 360f + 360f) % 360f) },
        ) {
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .height(13.dp)
                    .background(
                        Brush.horizontalGradient((0..360 step 60).map { Color(android.graphics.Color.HSVToColor(floatArrayOf(it.toFloat(), 1f, 1f))) }),
                        CircleShape,
                    ),
            ) {
                Box(
                    Modifier
                        .offset(x = (maxWidth - 6.dp) * (hue / 360f).coerceIn(0f, 1f), y = (-2).dp)
                        .size(6.dp, 17.dp)
                        .background(Color.White, CircleShape),
                )
            }
        }
    }
}

/** One focus stop you enter with OK ([boxKeys]): a ring around it, in the accent while editing. */
@Composable
private fun EditBox(
    shape: Shape,
    onX: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onY: ((Int) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(focused) { if (!focused) editing = false }
    val colors = MonoThemeTokens.colors
    Box(
        modifier
            .border(2.dp, if (!focused) Color.Transparent else if (editing) colors.accent else colors.focusFill, shape)
            .onKeyEvent { e -> boxKeys(e, editing, { editing = it }, onY, onX) }
            .focusable(interactionSource = interaction)
            .padding(4.dp),
    ) { content() }
}
