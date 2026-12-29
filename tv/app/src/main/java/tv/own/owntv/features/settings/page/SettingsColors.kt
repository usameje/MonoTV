package tv.own.owntv.features.settings.page

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.features.settings.mono.MonoThemeIconPreview
import tv.own.owntv.features.settings.mono.monoThemeLabelRes
import tv.own.owntv.features.shell.mono.MonoTab
import tv.own.owntv.features.shell.mono.label
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.mono.TabBar
import tv.own.owntv.ui.components.mono.monoFocusBorder
import tv.own.owntv.ui.components.mono.monoHeadingStyle
import tv.own.owntv.ui.shared.components.PictureProgressBar
import tv.own.owntv.ui.shared.format.formatClock
import tv.own.owntv.ui.shared.settings.MonoThemePreviews
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.text.inPageDirection
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeId
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val NAMES_WIDTH = 340.dp
private val PREVIEW_WIDTH = 640.dp
private val ROW_ICON = 52.dp
private val SHOWN_ICON = 80.dp

/** The preview is drawn as if it had a screen this wide, and made small as a whole. */
private val PREVIEW_SCREEN = 1080.dp
private val HOME_TABS = MonoTab.entries - MonoTab.SPORTS

/**
 * The app's colours. The page itself wears those of the row with the focus, and shows a small home page in them; the
 * rest of the app keeps its own until OK. Back changes nothing.
 */
@Composable
internal fun SettingsColors(current: MonoThemeId, onChoose: (MonoThemeId) -> Unit, onClose: () -> Unit) {
    var shown by remember { mutableStateOf(current) }
    val first = remember { FocusRequester() }
    MonoTheme(MonoFormFactor.TV, shown) {
        MonoSidePanelHost(
            title = stringResource(R.string.settings_colors),
            onBack = onClose,
            initialFocus = first,
            settledWidth = NAMES_WIDTH,
            settledAsideWidth = PREVIEW_WIDTH,
            aside = { ColorsShown(shown) },
        ) {
            MonoThemePreviews.all.forEach { spec ->
                MonoSidePanelItem(
                    text = stringResource(monoThemeLabelRes(spec.id)),
                    checked = spec.id == current,
                    onClick = { onChoose(spec.id); onClose() },
                    modifier = Modifier
                        .then(if (spec.id == current) Modifier.focusRequester(first) else Modifier)
                        .onFocusChanged { if (it.isFocused) shown = spec.id },
                    leadingContent = { _, _ -> MonoThemeIconPreview(spec, size = ROW_ICON) },
                )
            }
        }
    }
}

@Composable
private fun ColorsShown(id: MonoThemeId) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xl)) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(MonoThemeTokens.shapes.large)
                .background(colors.background)
                .border(1.dp, colors.popupBorder, MonoThemeTokens.shapes.large)
                .clearAndSetSemantics { testTag = "colors_preview_${id.slug}" },
        ) {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density * (maxWidth / PREVIEW_SCREEN), 1f)) { SmallHome() }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.ml), verticalAlignment = Alignment.CenterVertically) {
            MonoThemeIconPreview(MonoThemePreviews.of(id), size = SHOWN_ICON)
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                MonoText(stringResource(monoThemeLabelRes(id)), style = MonoThemeTokens.typography.heading, color = colors.onBackground)
                MonoText(stringResource(R.string.settings_colors_help).inPageDirection(), style = MonoThemeTokens.typography.body, color = colors.onSurfaceMuted)
            }
        }
    }
}

/** A home page of the app's own parts: plain areas stand for the pictures and the words about a film. */
@Composable
private fun SmallHome() {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val context = LocalContext.current
    val time = remember(context) { formatClock(context, System.currentTimeMillis()) }
    Column(Modifier.fillMaxSize().padding(top = spacing.tvSafeVertical)) {
        TabBar(
            tabs = HOME_TABS.map { stringResource(it.label) },
            selected = 0, onSelect = {}, searchLabel = "", onSearch = {}, profileLabel = "", onProfile = {},
            clock = { time }, focusable = { false },
        )
        Column(Modifier.padding(start = spacing.tvSafeHorizontal, top = 44.dp), verticalArrangement = Arrangement.spacedBy(spacing.lg)) {
            WordsArea(300.dp, 30.dp, colors.onBackground)
            WordsArea(220.dp, 12.dp, colors.onSurfaceMuted)
            WordsArea(420.dp, 12.dp, colors.onSurfaceMuted)
            Row(
                Modifier.padding(top = spacing.sm).background(colors.buttonFill, MonoThemeTokens.shapes.medium).padding(horizontal = spacing.xl, vertical = spacing.md),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically,
            ) {
                OwnTVIcon(OwnTVIcon.PLAY, colors.onBackground, Modifier.size(20.dp))
                MonoText(stringResource(R.string.content_play), style = MonoThemeTokens.typography.button.control(), color = colors.onBackground, maxLines = 1)
            }
        }
        Spacer(Modifier.weight(1f))
        MonoText(
            stringResource(R.string.home_row_keep_watching), style = monoHeadingStyle(), color = colors.onBackground, maxLines = 1,
            modifier = Modifier.padding(start = spacing.tvSafeHorizontal, bottom = spacing.lg),
        )
        Row(Modifier.padding(start = spacing.tvSafeHorizontal, bottom = spacing.xxl), horizontalArrangement = Arrangement.spacedBy(spacing.rowGap)) {
            listOf(0.6f, 0.3f, 0.8f, 0.45f).forEachIndexed { index, progress -> SmallCard(progress, focused = index == 0) }
        }
    }
}

@Composable
private fun SmallCard(progress: Float, focused: Boolean) {
    val colors = MonoThemeTokens.colors
    val shape = MonoThemeTokens.shapes.medium
    Column(Modifier.width(CardSizes.landscapeWidth), verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.md)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(CardSizes.landscapeHeight)
                .monoFocusBorder(focused, shape, colors.accent)
                .clip(shape)
                .background(Brush.linearGradient(listOf(colors.surfaceVariant, colors.surface))),
        ) { PictureProgressBar(progress) }
        WordsArea(140.dp, 12.dp, if (focused) colors.onBackground else colors.onSurfaceMuted)
    }
}

/** Where words would be, in their colour. */
@Composable
private fun WordsArea(width: Dp, height: Dp, color: Color) =
    Box(Modifier.size(width, height).background(color.copy(alpha = color.alpha * 0.8f), MonoThemeTokens.shapes.small))
