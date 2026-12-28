package tv.own.owntv.features.search

import androidx.compose.ui.text.input.KeyboardType
import android.content.ActivityNotFoundException
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.features.pip.startAsHandOff
import tv.own.owntv.ui.components.LocalTvImeMetrics
import tv.own.owntv.ui.components.LocalTvImeWatcher
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.TvImeMetrics
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.singleLineInput
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val FIELD_MIN_HEIGHT = 44.dp
private val ICON_SIZE = 18.dp
private val EDIT_BORDER = 2.dp
private const val IME_BRING_INTO_VIEW_DELAY_MS = 120L
private const val IME_METRICS_DELAY_MS = 32L
private const val IME_GONE_MS = 250L

/**
 * Mono search input pill with optional conditional speech-recogniser microphone button.
 *
 * Accepts D-pad OK to open the system IME, as well as physical keyboard or phone-remote input.
 * Down from either control moves focus to [focusDown].
 */
@Composable
internal fun SearchFieldRow(
    query: String,
    onQueryChange: (String) -> Unit,
    fieldFocus: FocusRequester,
    focusDown: FocusRequester,
    focusToResults: FocusRequester,
    uiIsRtl: Boolean,
    modifier: Modifier = Modifier,
    placeholder: String = stringResource(R.string.search_field_hint),
    onSubmit: (() -> Unit)? = null,
    endsWithIme: Boolean = false,
    icon: OwnTVIcon = OwnTVIcon.SEARCH,
    typedInto: Boolean? = null,
) {
    val spacing = MonoThemeTokens.spacing
    val voiceAvailable = VoiceSearch.isAvailable(LocalContext.current)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoSearchField(
            query = query,
            onQueryChange = onQueryChange,
            placeholder = placeholder,
            pillFocus = fieldFocus,
            focusDown = focusDown,
            focusToResults = if (voiceAvailable) null else focusToResults,
            uiIsRtl = uiIsRtl,
            modifier = Modifier.weight(1f),
            onSubmit = onSubmit,
            endsWithIme = endsWithIme,
            icon = icon,
            typedInto = typedInto,
        )
        if (voiceAvailable) {
            VoiceSearchButton(
                onQuery = onQueryChange,
                modifier = Modifier.focusProperties {
                    down = focusDown
                    if (uiIsRtl) left = focusToResults else right = focusToResults
                },
            )
        }
    }
}

/**
 * The Search screen's input pill; also the field of `MonoTextInputPanel`. [onSubmit] runs on the system keyboard's
 * Search or Done key. With [endsWithIme] typing ends, and the pill takes the focus, once the system keyboard closes itself.
 */
@Composable
internal fun MonoSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    pillFocus: FocusRequester,
    focusDown: FocusRequester,
    focusToResults: FocusRequester?,
    uiIsRtl: Boolean,
    modifier: Modifier = Modifier,
    onSubmit: (() -> Unit)? = null,
    icon: OwnTVIcon = OwnTVIcon.SEARCH,
    keyboardType: KeyboardType = KeyboardType.Unspecified,
    endsWithIme: Boolean = false,
    /**
     * In a window: whether our keyboard types into this field. It shows as a lighter fill, as an outline means the
     * focus only. Null on a page.
     */
    typedInto: Boolean? = null,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shape = MonoThemeTokens.shapes.medium
    val interaction = remember { MutableInteractionSource() }
    val pillFocused by interaction.collectIsFocusedAsState()
    var editing by remember { mutableStateOf(false) }
    val textFieldFocus = remember { FocusRequester() }
    val bringIntoView = remember { BringIntoViewRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val editCd = stringResource(R.string.search_edit_field_cd)

    SearchFieldImeEffects(editing, textFieldFocus, bringIntoView)

    val fill = when {
        editing -> colors.surface
        pillFocused -> colors.focusFill
        typedInto == null -> colors.surfaceVariant
        else -> if (typedInto) colors.buttonFill else colors.keyFill
    }
    val contentColor = if (pillFocused && !editing) colors.onFocus else colors.onBackground
    val secondaryColor = if (pillFocused && !editing) colors.onFocusMuted else colors.onSurfaceMuted
    val finishEdit = { editing = false; keyboard?.hide(); runCatching { pillFocus.requestFocus() }; Unit }
    if (endsWithIme) EndWithImeEffect(editing, finishEdit)
    Row(
        modifier
            .heightIn(min = FIELD_MIN_HEIGHT)
            .background(fill, shape)
            .editingAccentBorder(editing, shape, colors.accent)
            .focusRequester(pillFocus)
            .focusProperties {
                down = focusDown
                if (focusToResults != null) {
                    if (uiIsRtl) left = focusToResults else right = focusToResults
                }
            }
            .semantics { contentDescription = editCd }
            .clickable(interaction, null) { editing = true }
            // No room of its own above and below: the text's line box brings it ([singleLineInput]).
            .padding(horizontal = spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(icon, secondaryColor, Modifier.size(ICON_SIZE))
        SearchBasicInput(
            query, onQueryChange, placeholder, contentColor, secondaryColor, editing,
            finishEdit, { editing = false }, textFieldFocus, bringIntoView, Modifier.weight(1f), onSubmit,
            KeyboardOptions(keyboardType = keyboardType, imeAction = if (icon == OwnTVIcon.SEARCH) ImeAction.Search else ImeAction.Done),
        )
    }
}

@Composable
private fun SearchFieldImeEffects(
    editing: Boolean,
    textFieldFocus: FocusRequester,
    bringIntoView: BringIntoViewRequester,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val imeWatcher = LocalTvImeWatcher.current
    val imeMetrics = LocalTvImeMetrics.current
    LaunchedEffect(editing) {
        if (editing) {
            imeWatcher?.onImeRequested()
            runCatching { textFieldFocus.requestFocus() }
            keyboard?.show()
            delay(IME_BRING_INTO_VIEW_DELAY_MS)
            runCatching { bringIntoView.bringIntoView() }
        } else {
            imeWatcher?.onImeDismissed()
        }
    }
    LaunchedEffect(editing, imeMetrics.keyboardTopPx, imeMetrics.visible) {
        if (editing && imeMetrics.visible) {
            delay(IME_METRICS_DELAY_MS)
            runCatching { bringIntoView.bringIntoView() }
        }
    }
}

@Composable
private fun EndWithImeEffect(editing: Boolean, onEnd: () -> Unit) {
    val source = LocalTvImeMetrics.current.source
    var seen by remember(editing) { mutableStateOf(false) }
    LaunchedEffect(editing, source) {
        if (!editing) return@LaunchedEffect
        if (imeOnScreen(source)) {
            seen = true
        } else if (seen) {
            // A keyboard that only changes its shape is back at once.
            delay(IME_GONE_MS)
            onEnd()
        }
    }
}

/** An estimate only says a keyboard was asked for, not that one is there. */
internal fun imeOnScreen(source: TvImeMetrics.Source): Boolean =
    source == TvImeMetrics.Source.IME_INSET || source == TvImeMetrics.Source.VISIBLE_FRAME

private fun Modifier.editingAccentBorder(
    editing: Boolean,
    shape: androidx.compose.ui.graphics.Shape,
    color: androidx.compose.ui.graphics.Color,
): Modifier = if (!editing) {
    this
} else {
    drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val stroke = Stroke(EDIT_BORDER.toPx())
        onDrawWithContent {
            drawContent()
            drawOutline(outline, color, style = stroke)
        }
    }
}

@Composable
private fun SearchBasicInput(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    textColor: androidx.compose.ui.graphics.Color,
    hintColor: androidx.compose.ui.graphics.Color,
    editing: Boolean,
    onFinishEdit: () -> Unit,
    onLoseFocus: () -> Unit,
    textFieldFocus: FocusRequester,
    bringIntoView: BringIntoViewRequester,
    modifier: Modifier = Modifier,
    onSubmit: (() -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    val colors = MonoThemeTokens.colors
    val inputStyle = MonoThemeTokens.typography.body.singleLineInput()
    val textStyle = inputStyle.copy(color = textColor, textDirection = TextDirection.Content)
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        if (query.isEmpty()) {
            MonoText(
                placeholder,
                style = inputStyle,
                color = hintColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .bringIntoViewRequester(bringIntoView)
                .focusRequester(textFieldFocus)
                .focusProperties { canFocus = editing }
                .onFocusChanged { if (editing && !it.isFocused) onLoseFocus() }
                .onPreviewKeyEvent { event ->
                    if (event.key == Key.Back) {
                        if (event.type == KeyEventType.KeyUp) onFinishEdit()
                        true
                    } else {
                        false
                    }
                },
            textStyle = textStyle,
            singleLine = true,
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = keyboardOptions,
            keyboardActions = KeyboardActions(onAny = { onFinishEdit(); onSubmit?.invoke() }),
        )
    }
}

@Composable
private fun VoiceSearchButton(onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var available by remember(context) { mutableStateOf(VoiceSearch.isAvailable(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        VoiceSearch.spokenQuery(result.resultCode, matches)?.let(onQuery)
    }
    if (!available) return
    val label = stringResource(R.string.search_voice)
    val prompt = stringResource(R.string.search_voice_prompt)
    val language = LocalConfiguration.current.locales[0].toLanguageTag()
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val colors = MonoThemeTokens.colors
    Box(
        modifier
            .size(FIELD_MIN_HEIGHT)
            .background(if (focused) colors.focusFill else colors.surfaceVariant, MonoThemeTokens.shapes.circle)
            .semantics { contentDescription = label }
            .clickable(interaction, null) {
                try {
                    startAsHandOff(VoiceSearch.intent(context, prompt, language)) { launcher.launch(it) }
                } catch (_: ActivityNotFoundException) {
                    available = false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        OwnTVIcon(
            OwnTVIcon.MIC,
            if (focused) colors.onFocus else colors.onBackground,
            Modifier.size(ICON_SIZE),
        )
    }
}
