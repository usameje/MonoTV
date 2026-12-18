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
import tv.own.owntv.core.metadata.CastMember
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.features.shell.LocalShellTop
import tv.own.owntv.features.shell.mono.MonoShellTheme
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.mono.ContentRow
import tv.own.owntv.ui.components.mono.FocusableCard
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.components.RatingLabel
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.details.actorInitials
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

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
    val side = Brush.horizontalGradient(
        0.0f to page.copy(alpha = 0.96f),
        0.34f to page.copy(alpha = 0.88f),
        0.54f to page.copy(alpha = 0.58f),
        0.74f to page.copy(alpha = 0.26f),
        1.0f to page.copy(alpha = 0f),
        startX = if (rtl) size.width else 0f,
        endX = if (rtl) 0f else size.width,
    )
    val bottom = Brush.verticalGradient(
        0.38f to page.copy(alpha = 0f),
        0.58f to page.copy(alpha = 0.45f),
        0.78f to page.copy(alpha = 0.84f),
        1.0f to page.copy(alpha = 0.97f),
    )
    onDrawWithContent {
        drawContent()
        drawRect(side)
        drawRect(bottom)
    }
}

/** Displays TMDB title artwork when available, falling back cleanly to [MonoText]. */
@Composable
internal fun DetailsHeaderTitle(
    title: String,
    logoUrl: String?,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val typography = MonoThemeTokens.typography
    var logoFailed by remember(logoUrl) { mutableStateOf(false) }
    val showLogo = !logoUrl.isNullOrBlank() && !logoFailed
    if (showLogo) {
        AsyncImage(
            model = logoUrl,
            contentDescription = title,
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            onError = { logoFailed = true },
            modifier = modifier
                .fillMaxWidth(0.55f)
                .heightIn(max = if (compact) 64.dp else 88.dp),
        )
    } else {
        MonoText(
            text = title,
            style = if (compact) typography.title else typography.display,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
    }
}

/** Metadata row with monochrome rating label, runtime/genres, and subtle capability/season chips. */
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
    val hasRatingOrYear = year != null || rating != null
    val textBits = buildList {
        runtime?.takeIf { it.isNotBlank() }?.let(::add)
        genres.take(3).forEach(::add)
    }
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (hasRatingOrYear) {
            RatingLabel(year = year, rating = rating, source = ratingSource)
        }
        textBits.forEachIndexed { index, part ->
            if (hasRatingOrYear || index > 0) {
                MonoText(dot, style = metaStyle, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            MonoText(part.westernDigits(), style = metaStyle, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        badges.forEach { badge ->
            Box(
                Modifier
                    .background(colors.surfaceVariant, MonoThemeTokens.shapes.small)
                    .padding(horizontal = spacing.sm, vertical = 2.dp),
            ) {
                MonoText(badge.westernDigits(), style = metaStyle, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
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

/** Focusable pill action matching PillButton colors without layout scaling or focus borders. */
@Composable
internal fun DetailsActionButton(
    text: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: OwnTVIcon? = null,
    iconFilled: Boolean = false,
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
        Modifier.size(pillHeight)
    } else {
        Modifier
            .heightIn(min = pillHeight)
            .padding(horizontal = if (icon != null) spacing.lg else spacing.xl, vertical = spacing.sm)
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

/** Focusable horizontal cast row using shared [ContentRow] and [FocusableCard]. */
@Composable
internal fun DetailsCastRow(cast: List<CastMember>, modifier: Modifier = Modifier) {
    val distinctCast = remember(cast) { cast.distinctBy { it.name to it.profilePath } }
    if (distinctCast.isEmpty()) return
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    val typography = MonoThemeTokens.typography
    ContentRow(
        title = stringResource(R.string.content_media_cast),
        items = distinctCast,
        key = { member -> "${member.name}_${member.profilePath.orEmpty()}" },
        modifier = modifier,
    ) { member ->
        val photoUrl = MetadataImages.profile(member.profilePath)
        var photoFailed by remember(photoUrl) { mutableStateOf(false) }
        FocusableCard(
            onClick = {},
            width = 112.dp,
            artworkHeight = 112.dp,
            caption = { focused ->
                Spacer(Modifier.height(spacing.sm))
                MonoText(
                    text = member.name,
                    style = typography.cardTitle,
                    color = if (focused) colors.onBackground else colors.onSurfaceMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
        ) {
            Box(Modifier.fillMaxSize().clip(shapes.card).background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
                if (photoUrl != null && !photoFailed) {
                    AsyncImage(
                        model = photoUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        onError = { photoFailed = true },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    MonoText(
                        text = actorInitials(member.name),
                        style = typography.heading,
                        color = colors.onSurfaceMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
