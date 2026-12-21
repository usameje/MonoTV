package tv.own.owntv.features.settings.mono

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.RenderVectorGroup
import androidx.compose.ui.graphics.vector.VectorConfig
import androidx.compose.ui.graphics.vector.VectorProperty
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.features.settings.panelEditor
import tv.own.owntv.features.shell.mono.LocalMonoThemeId
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.brand.MonoLogo
import tv.own.owntv.ui.shared.settings.MonoThemePreviewSpec
import tv.own.owntv.ui.shared.settings.MonoThemePreviews
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeId
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val PATH_ICON_M = "m"
private const val PATH_ICON_PLAY = "play"

@StringRes
internal fun monoThemeLabelRes(id: MonoThemeId): Int = when (id) {
    MonoThemeId.MIDNIGHT -> R.string.settings_mono_theme_midnight
    MonoThemeId.GRAPHITE -> R.string.settings_mono_theme_graphite
    MonoThemeId.VIOLET -> R.string.settings_mono_theme_violet
    MonoThemeId.EMERALD -> R.string.settings_mono_theme_emerald
    MonoThemeId.AMBER -> R.string.settings_mono_theme_amber
    MonoThemeId.ROSE -> R.string.settings_mono_theme_rose
}

private fun fillConfig(color: Color): VectorConfig = object : VectorConfig {
    override fun <T> getOrDefault(property: VectorProperty<T>, defaultValue: T): T {
        @Suppress("UNCHECKED_CAST")
        return if (property is VectorProperty.Fill) SolidColor(color) as T else defaultValue
    }
}

/** Live vector preview of the `m▸` app icon rendered with [spec]'s colors. */
@Composable
internal fun MonoThemeIconPreview(
    spec: MonoThemePreviewSpec,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val vector = ImageVector.vectorResource(R.drawable.monotv_mark_foreground)
    val configs = remember(spec.darkOnBackground, spec.darkAccent) {
        mapOf(
            PATH_ICON_M to fillConfig(spec.darkOnBackground),
            PATH_ICON_PLAY to fillConfig(spec.darkAccent),
        )
    }
    val painter = rememberVectorPainter(
        defaultWidth = vector.defaultWidth,
        defaultHeight = vector.defaultHeight,
        viewportWidth = vector.viewportWidth,
        viewportHeight = vector.viewportHeight,
        name = vector.name,
        tintColor = vector.tintColor,
        tintBlendMode = vector.tintBlendMode,
        autoMirror = false,
    ) { _, _ ->
        RenderVectorGroup(group = vector.root, configs = configs)
    }
    Box(
        modifier
            .size(size)
            .clip(MonoThemeTokens.shapes.medium)
            .background(spec.darkBackground)
            .border(1.dp, MonoThemeTokens.colors.surfaceVariant, MonoThemeTokens.shapes.medium),
    ) {
        Image(
            painter = painter,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** Live 16:9 Fire TV banner preview rendered with [spec]'s background and `mono▸tv` wordmark. */
@Composable
internal fun MonoThemeBannerPreview(
    spec: MonoThemePreviewSpec,
    logoWidth: Dp,
    modifier: Modifier = Modifier,
) {
    val shapes = MonoThemeTokens.shapes
    Box(
        modifier
            .aspectRatio(16f / 9f)
            .clip(shapes.medium)
            .background(spec.darkBackground)
            .border(1.dp, MonoThemeTokens.colors.surfaceVariant, shapes.medium),
        contentAlignment = Alignment.Center,
    ) {
        MonoLogo(width = logoWidth, letters = spec.darkOnBackground, play = spec.darkAccent)
    }
}

/** Compact live preview card shown in the Appearance right-hand context panel. */
@Composable
internal fun MonoAppearanceLivePreview(activeTheme: MonoThemeId = LocalMonoThemeId.current) {
    val spec = MonoThemePreviews.of(activeTheme)
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    MonoSettingPanelHeading(stringResource(R.string.settings_mono_theme))
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.surfaceVariant.copy(alpha = 0.45f), MonoThemeTokens.shapes.medium)
            .padding(spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            MonoText(
                text = stringResource(monoThemeLabelRes(activeTheme)),
                style = MonoThemeTokens.typography.heading,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            MonoThemePaletteDots(spec)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.md), verticalAlignment = Alignment.Bottom) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                MonoThemeIconPreview(spec, size = 56.dp)
                MonoText(stringResource(R.string.settings_mono_theme_preview_icon), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                MonoThemeBannerPreview(spec, logoWidth = 96.dp, modifier = Modifier.fillMaxWidth())
                MonoText(stringResource(R.string.settings_mono_theme_preview_banner), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    MonoPanelDivider()
}

@Composable
internal fun MonoThemePaletteDots(spec: MonoThemePreviewSpec, onFocusSurface: Boolean = false) {
    val colors = MonoThemeTokens.colors
    val ring = if (onFocusSurface) colors.onFocus.copy(alpha = 0.45f) else colors.onSurfaceMuted.copy(alpha = 0.4f)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(spec.darkBackground, spec.darkSurface, spec.darkSurfaceVariant, spec.darkAccent).forEach { swatch ->
            Box(Modifier.size(10.dp).background(swatch, CircleShape).border(0.5.dp, ring, CircleShape))
        }
    }
}

/** Hosts the Mono theme picker inside the right-hand Settings panel editor. */
@Composable
internal fun MonoThemePickerHost(
    selected: MonoThemeId = LocalMonoThemeId.current,
    onSelect: (MonoThemeId) -> Unit,
    onClose: () -> Unit,
): Boolean = panelEditor(onClose) {
    MonoThemePickerPanel(
        selected = selected,
        onSelect = { chosen -> onSelect(chosen); onClose() },
        onDismiss = onClose,
    )
}

@Composable
internal fun ColumnScope.MonoThemePickerPanel(
    selected: MonoThemeId = LocalMonoThemeId.current,
    onSelect: (MonoThemeId) -> Unit,
    onDismiss: () -> Unit,
) {
    val items = MonoThemePreviews.all
    val selIndex = items.indexOfFirst { it.id == selected }.coerceAtLeast(0)
    val first = remember { FocusRequester() }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (selIndex - 1).coerceAtLeast(0))
    LaunchedEffect(Unit) { delay(60); runCatching { first.requestFocus() } }
    MonoSettingPanelHeading(stringResource(R.string.settings_panel_choices))
    LazyColumn(
        state = listState,
        modifier = Modifier
            .weight(1f, fill = false)
            .trapAllFocusExit()
            .focusGroup()
            .onPreviewKeyEvent { e ->
                if (e.key == Key.DirectionLeft && e.type == KeyEventType.KeyDown) { onDismiss(); true } else false
            },
        verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs),
    ) {
        itemsIndexed(items, key = { _, spec -> spec.id.slug }, contentType = { _, _ -> "mono_theme_option" }) { i, spec ->
            MonoThemeOptionRow(
                spec = spec,
                selected = spec.id == selected,
                modifier = if (i == selIndex) Modifier.focusRequester(first) else Modifier,
                onClick = { onSelect(spec.id) },
            )
        }
    }
    MonoKeyHints(
        listOf(
            "▲ ▼" to stringResource(R.string.content_key_select),
            stringResource(R.string.common_ok) to stringResource(R.string.settings_key_change),
            stringResource(R.string.common_back) to stringResource(R.string.common_cancel),
        ),
        Modifier.padding(top = MonoThemeTokens.spacing.md),
    )
}

@Composable
private fun MonoThemeOptionRow(
    spec: MonoThemePreviewSpec,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg = when {
        focused -> colors.focusFill
        selected -> colors.surfaceVariant
        else -> Color.Transparent
    }
    val fg = if (focused) colors.onFocus else colors.onBackground
    Row(
        modifier
            .fillMaxWidth()
            .background(bg, shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoRadio(selected, onFocusSurface = focused)
        MonoThemeIconPreview(spec, size = 36.dp)
        MonoThemeBannerPreview(spec, logoWidth = 44.dp, modifier = Modifier.width(72.dp))
        MonoText(
            text = stringResource(monoThemeLabelRes(spec.id)),
            style = MonoThemeTokens.typography.label,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            MonoTag(stringResource(R.string.settings_mono_theme_active), accentTint = true, focused = focused)
        }
    }
}
