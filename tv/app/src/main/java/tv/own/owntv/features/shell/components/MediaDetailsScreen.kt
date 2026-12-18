package tv.own.owntv.features.shell.components

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.metadata.CastMember
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.features.details.DetailsBackdrop
import tv.own.owntv.features.details.DetailsHeaderTitle
import tv.own.owntv.features.shell.mono.MonoShellTheme
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.details.actorInitials
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Read-only, already-merged data for the [MediaDetailsScreen] window. The caller applies the
 * provider/TMDB merge and builds image.tmdb.org URLs, so this window is source-agnostic and reused for
 * movie / series / episode.
 */
@Immutable
data class MediaDetailsUi(
    val title: String,
    val subtitle: String? = null,
    val backdropUrl: String? = null,
    val logoUrl: String? = null,
    val posterUrl: String? = null,
    val metaLine: String = "",
    val genres: List<String> = emptyList(),
    val plot: String? = null,
    val cast: List<CastMember> = emptyList(),
)

/**
 * Full-screen read-only TMDB/provider details window styled in Mono tokens: Up/Down scroll,
 * Back exits, and no inner focus targets so D-pad events never leak behind the popup.
 */
@Composable
fun MediaDetailsScreen(details: MediaDetailsUi, onExit: () -> Unit, modifier: Modifier = Modifier) {
    val scroll = rememberScrollState()
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val onKey: (KeyEvent) -> Boolean = onKey@{ event ->
        if (event.key == Key.Back) {
            if (event.type == KeyEventType.KeyUp) onExit()
            return@onKey true
        }
        if (event.type != KeyEventType.KeyDown) return@onKey false
        when (event.key) {
            Key.DirectionDown -> { scope.launch { scroll.animateScrollBy(220f) }; true }
            Key.DirectionUp -> { scope.launch { scroll.animateScrollBy(-220f) }; true }
            else -> false
        }
    }
    OwnTVPopup(onDismissRequest = onExit, stageLayout = true, stageScaled = false) {
        MonoShellTheme {
            val colors = MonoThemeTokens.colors
            val spacing = MonoThemeTokens.spacing
            val typography = MonoThemeTokens.typography
            LaunchedEffect(Unit) {
                delay(60)
                runCatching { focus.requestFocus() }
            }
            Box(modifier.fillMaxSize().background(colors.background).trapAllFocusExit()) {
                DetailsBackdrop(details.backdropUrl)
                Column(
                    Modifier
                        .fillMaxSize()
                        .focusRequester(focus)
                        .onKeyEvent(onKey)
                        .focusable()
                        .verticalScroll(scroll)
                        .padding(
                            horizontal = spacing.tvSafeHorizontal,
                            vertical = spacing.tvSafeVertical,
                        ),
                ) {
                    DetailsReadingHeader(details)
                    if (!details.plot.isNullOrBlank()) {
                        SectionHeading(stringResource(R.string.content_media_overview))
                        MonoText(
                            text = details.plot,
                            style = typography.body,
                            color = colors.onSurfaceMuted,
                            modifier = Modifier.widthIn(max = 680.dp),
                        )
                    }
                    if (details.cast.isNotEmpty()) {
                        SectionHeading(stringResource(R.string.content_media_cast))
                        ReadOnlyCastGrid(details.cast)
                    }
                    Spacer(Modifier.height(spacing.xl))
                    MonoText(
                        text = stringResource(R.string.content_media_press_back),
                        style = typography.meta,
                        color = colors.onSurfaceMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailsReadingHeader(details: MediaDetailsUi) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    var posterFailed by remember(details.posterUrl) { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.xl), verticalAlignment = Alignment.Bottom) {
        if (!details.posterUrl.isNullOrBlank() && !posterFailed) {
            AsyncImage(
                model = details.posterUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { posterFailed = true },
                modifier = Modifier
                    .width(140.dp)
                    .aspectRatio(2f / 3f)
                    .clip(MonoThemeTokens.shapes.card),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            if (!details.subtitle.isNullOrBlank()) {
                MonoText(
                    text = details.subtitle.westernDigits(),
                    style = typography.label,
                    color = colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            DetailsHeaderTitle(title = details.title, logoUrl = details.logoUrl)
            if (details.metaLine.isNotBlank()) {
                MonoText(
                    text = details.metaLine.westernDigits(),
                    style = typography.meta,
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (details.genres.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    details.genres.forEach { genre ->
                        Box(
                            Modifier
                                .background(colors.surfaceVariant, MonoThemeTokens.shapes.small)
                                .padding(horizontal = spacing.sm, vertical = 2.dp),
                        ) {
                            MonoText(genre, style = typography.meta, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeading(text: String) {
    val locale = LocalConfiguration.current.locales[0]
    val spacing = MonoThemeTokens.spacing
    MonoText(
        text = text.uppercase(locale),
        style = MonoThemeTokens.typography.heading,
        color = MonoThemeTokens.colors.onSurfaceMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = spacing.xl, bottom = spacing.sm),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadOnlyCastGrid(cast: List<CastMember>) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        cast.forEach { member ->
            Column(Modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val photo = MetadataImages.profile(member.profilePath)
                var photoFailed by remember(photo) { mutableStateOf(false) }
                Box(
                    Modifier
                        .width(84.dp)
                        .aspectRatio(1f)
                        .clip(MonoThemeTokens.shapes.pill)
                        .background(colors.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    if (photo != null && !photoFailed) {
                        AsyncImage(
                            model = photo,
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
                Spacer(Modifier.height(spacing.xs))
                MonoText(
                    text = member.name,
                    style = typography.cardTitle,
                    color = colors.onSurfaceMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
