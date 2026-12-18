package tv.own.owntv.features.details

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.features.shell.LocalShellTop
import tv.own.owntv.features.shell.mono.MonoShellTheme
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.components.RatingLabel
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.details.positiveRatingOrNull
import tv.own.owntv.ui.shared.details.positiveRatingOrNull
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Unified scrim alphas shared by Movie Details, Series Details, and MediaDetailsScreen. */
internal object DetailsScrim {
    const val TOP = 0.52f
    const val SIDE = 0.90f
    const val BOTTOM = 0.88f
    const val BOTTOM_DEEP = 0.97f
}

internal object DetailsMenuKeys {
    const val PLAY_TRAILER = "play_trailer"
    const val PLAY_EXTERNAL = "play_external"
    const val PLAY_START = "play_start"
    const val FAVOURITE = "favourite"
    const val MARK_WATCHED = "mark_watched"
    const val REMOVE_HISTORY = "remove_history"
    const val TMDB_DETAILS = "tmdb_details"
    const val REFETCH_TMDB = "refetch_tmdb"
    const val SET_TMDB_NAME = "set_tmdb_name"
    const val DELETE_SUBTITLES = "delete_subtitles"
}

/** Horizontal and top padding for full-bleed details inside MonoShell vs dock shell. */
@Composable
internal fun detailsContentPadding(): Pair<Dp, Dp> {
    val spacing = MonoThemeTokens.spacing
    return if (LocalShellTop.current != null) {
        spacing.tvSafeHorizontal to spacing.tvSafeVertical
    } else {
        64.dp to 44.dp
    }
}

/** Full-bleed static backdrop with RTL-aware gradient scrims and zero blur. */
@Composable
internal fun DetailsBackdrop(backdropUrl: Any?, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val context = LocalContext.current
    var failed by remember(backdropUrl) { mutableStateOf(false) }
    Box(modifier.fillMaxSize().background(colors.background)) {
        if (backdropUrl != null && !failed) {
            val request = remember(backdropUrl, context) {
                ImageRequest.Builder(context)
                    .data(backdropUrl)
                    .crossfade(false)
                    .precision(Precision.EXACT)
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize().detailsBackdropScrim(colors.background),
            )
        }
    }
}

private fun Modifier.detailsBackdropScrim(page: Color): Modifier = drawWithCache {
    val rtl = layoutDirection == LayoutDirection.Rtl
    val top = Brush.verticalGradient(
        0.0f to page.copy(alpha = DetailsScrim.TOP),
        0.24f to page.copy(alpha = 0f),
    )
    val side = Brush.horizontalGradient(
        0.0f to page.copy(alpha = DetailsScrim.SIDE),
        0.28f to page.copy(alpha = 0.60f),
        0.54f to page.copy(alpha = 0.20f),
        0.76f to page.copy(alpha = 0f),
        startX = if (rtl) size.width else 0f,
        endX = if (rtl) 0f else size.width,
    )
    val bottom = Brush.verticalGradient(
        0.26f to page.copy(alpha = 0f),
        0.42f to page.copy(alpha = 0.50f),
        0.56f to page.copy(alpha = DetailsScrim.BOTTOM),
        0.78f to page.copy(alpha = 0.95f),
        1.0f to page.copy(alpha = DetailsScrim.BOTTOM_DEEP),
    )
    onDrawWithContent {
        drawContent()
        drawRect(top)
        drawRect(side)
        drawRect(bottom)
    }
}

/** Displays TMDB title artwork with a soft feathered contrast glow, or cleaned [MonoText]. */
@Composable
internal fun DetailsHeaderTitle(
    title: String,
    logoUrl: String?,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    var logoFailed by remember(logoUrl) { mutableStateOf(false) }
    val showLogo = !logoUrl.isNullOrBlank() && !logoFailed
    if (showLogo) {
        Box(
            modifier = modifier.drawBehind {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = maxOf(size.width, size.height) * 0.58f
                if (radius > 0f) {
                    scale(scaleX = 1.45f, scaleY = 1.7f, pivot = center) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                0.0f to colors.onBackground.copy(alpha = 0.26f),
                                0.42f to colors.onBackground.copy(alpha = 0.14f),
                                0.74f to colors.onBackground.copy(alpha = 0.04f),
                                1.0f to Color.Transparent,
                                center = center,
                                radius = radius,
                            ),
                            radius = radius,
                            center = center,
                        )
                    }
                }
            },
            contentAlignment = Alignment.CenterStart,
        ) {
            AsyncImage(
                model = logoUrl,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                onError = { logoFailed = true },
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .heightIn(max = if (compact) 72.dp else 88.dp),
            )
        }
    } else {
        MonoText(
            text = title,
            style = if (compact) typography.title else typography.display,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Start,
            textDirection = TextDirection.Content,
            modifier = modifier,
        )
    }
}

/** Single metadata line (`genres · rating · runtime/seasons · year`), strictly hiding ratings `<= 0`. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailsMetadataRow(
    year: String?,
    runtime: String?,
    genres: List<String>,
    rating: Double?,
    ratingSource: RatingSource,
    badges: List<String> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val metaStyle = MonoThemeTokens.typography.meta
    val dot = stringResource(R.string.content_epg_bits_separator).trim()
    val validRating = positiveRatingOrNull(rating)
    val cleanGenres = genres.map { it.trim() }.filter { it.isNotEmpty() }.take(3)
    val trailingBits = listOfNotNull(runtime?.takeIf { it.isNotBlank() }, year?.takeIf { it.isNotBlank() })
    var emitted = false
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        cleanGenres.forEach { genre ->
            if (emitted) MetaDot(dot)
            MonoText(
                text = genre, style = metaStyle, color = colors.onSurfaceMuted,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Content,
            )
            emitted = true
        }
        if (validRating != null) {
            if (emitted) MetaDot(dot)
            RatingLabel(year = null, rating = validRating, source = ratingSource)
            emitted = true
        }
        trailingBits.forEach { part ->
            if (emitted) MetaDot(dot)
            MonoText(part.westernDigits(), style = metaStyle, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            emitted = true
        }
        badges.forEach { badge ->
            Box(Modifier.background(colors.surfaceVariant, MonoThemeTokens.shapes.small).padding(horizontal = spacing.sm, vertical = 2.dp)) {
                MonoText(badge.westernDigits(), style = metaStyle, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun MetaDot(dot: String) {
    MonoText(dot, style = MonoThemeTokens.typography.meta, color = MonoThemeTokens.colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** RTL-aware 4dp horizontal progress track. */
@Composable
internal fun DetailsProgressBar(progress: Float, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier
            .height(4.dp)
            .drawBehind {
                val radius = CornerRadius(size.height / 2f)
                drawRoundRect(colors.surfaceVariant, cornerRadius = radius)
                val done = size.width * progress.coerceIn(0f, 1f)
                drawRoundRect(
                    color = colors.accent,
                    topLeft = Offset(if (rtl) size.width - done else 0f, 0f),
                    size = Size(done, size.height),
                    cornerRadius = radius,
                )
            },
    )
}

/** Focusable pill action enforcing Step 1 `focusFill`/`onFocus` tokens with zero layout scaling. */
@Composable
internal fun DetailsActionButton(
    text: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: OwnTVIcon? = null,
    iconFilled: Boolean = false,
    trailingIcon: OwnTVIcon? = null,
    compactIcon: Boolean = false,
    primary: Boolean = false,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    val pillHeight = with(LocalDensity.current) { typography.button.lineHeight.toDp() } + spacing.sm * 2
    val fg = when {
        focused -> colors.onFocus
        primary -> colors.onAccent
        else -> colors.onBackground
    }
    val bg = when {
        focused -> colors.focusFill
        primary -> colors.accent
        else -> colors.surfaceVariant
    }
    val sizeModifier = if (text == null) {
        Modifier.size(if (compactIcon) 40.dp else pillHeight)
    } else {
        Modifier
            .heightIn(min = pillHeight)
            .padding(horizontal = if (icon != null || trailingIcon != null) spacing.lg else spacing.xl, vertical = spacing.sm)
    }
    Box(
        modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .background(bg, MonoThemeTokens.shapes.pill)
            .combinedClickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .then(sizeModifier),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) OwnTVIcon(icon = icon, tint = fg, modifier = Modifier.size(18.dp), filled = iconFilled)
            if (text != null) {
                MonoText(text.westernDigits(), style = typography.button, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (trailingIcon != null) OwnTVIcon(icon = trailingIcon, tint = fg, modifier = Modifier.size(16.dp))
        }
    }
}

/** Clamped overview text with a focusable "More" button whenever the text overflows. */
@Composable
internal fun DetailsSynopsis(
    plot: String,
    maxLines: Int,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    var hasOverflow by remember(plot, maxLines) { mutableStateOf(false) }
    Column(modifier.widthIn(max = 580.dp), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        MonoText(
            text = plot,
            style = MonoThemeTokens.typography.body,
            color = colors.onSurfaceMuted,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Start,
            textDirection = TextDirection.Content,
            onTextLayout = { hasOverflow = it.hasVisualOverflow },
        )
        if (hasOverflow) {
            DetailsActionButton(text = stringResource(R.string.details_read_more), onClick = onMore)
        }
    }
}

/** Scrollable full-overview dialog using Mono design tokens and D-pad Up/Down scrolling. */
@Composable
internal fun DetailsOverviewDialog(title: String, plot: String, onDismiss: () -> Unit) {
    val closeFocus = remember { FocusRequester() }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true, stageScaled = false) {
        MonoShellTheme {
            val colors = MonoThemeTokens.colors
            val spacing = MonoThemeTokens.spacing
            val typography = MonoThemeTokens.typography
            LaunchedEffect(Unit) {
                withFrameNanos { }
                runCatching { closeFocus.requestFocus() }
            }
            BackHandler { onDismiss() }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(colors.scrim)
                    .trapAllFocusExit()
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            Key.DirectionDown -> { scope.launch { scroll.animateScrollBy(180f) }; true }
                            Key.DirectionUp -> { scope.launch { scroll.animateScrollBy(-180f) }; true }
                            else -> false
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier
                        .widthIn(max = 640.dp)
                        .heightIn(max = 520.dp)
                        .background(colors.popupSurface, MonoThemeTokens.shapes.sheet)
                        .border(1.dp, colors.popupBorder, MonoThemeTokens.shapes.sheet)
                        .padding(spacing.xl),
                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    MonoText(title, style = typography.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Column(Modifier.weight(1f, fill = false).verticalScroll(scroll).focusable(false)) {
                        MonoText(plot, style = typography.body, color = colors.onSurfaceMuted)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        DetailsActionButton(
                            text = stringResource(R.string.details_close),
                            onClick = onDismiss,
                            primary = true,
                            modifier = Modifier.focusRequester(closeFocus),
                        )
                    }
                }
            }
        }
    }
}
