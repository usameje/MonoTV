package tv.own.owntv.features.details.shared

import tv.own.owntv.ui.components.restoreAfterDialogClose
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.ui.components.mono.HERO_LOGO_WIDTH_FRACTION
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.components.mono.HeroBodyText
import tv.own.owntv.ui.shared.components.TechBadge
import tv.own.owntv.ui.shared.details.DetailsAudio
import tv.own.owntv.ui.shared.details.DetailsSection
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** What the "More" overlay shows; the movie and the series page each build their own. */
internal class DetailsMoreContent(
    val title: String,
    val logoUrl: String?,
    val badges: List<TechBadge>,
    val overview: String?,
    val genres: List<String>,
    val sections: List<DetailsSection>,
    val factsLine: @Composable () -> Unit,
)

private const val SCROLL_STEP_PX = 180f

/**
 * The full-screen "More" page, the one full-screen overlay the spec allows besides the player: drawn in
 * the page's own window over its backdrop (the page dims it; no second picture), never a side panel.
 * Start column: title, facts, badges, the full overview, genres and OK. End column: one section per field
 * we really have. OK is the only focus target: Up/Down scroll the columns, Left/Right do nothing, OK and
 * Back close it (the page returns focus to "More").
 */
@Composable
internal fun DetailsMoreOverlay(content: DetailsMoreContent, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val spacing = MonoThemeTokens.spacing
    val ok = remember { FocusRequester() }
    val endScroll = rememberScrollState()
    val startScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    BackHandler { onClose() }
    // It may open from a side panel, whose window holds focus for a few frames more.
    LaunchedEffect(Unit) { restoreAfterDialogClose(ok) }
    fun scroll(by: Float) = scope.launch {
        launch { endScroll.animateScrollBy(by) }
        startScroll.animateScrollBy(by)
    }
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .trapAllFocusExit()
            .onPreviewKeyEvent { e ->
                when (e.key) {
                    Key.DirectionDown -> { if (e.type == KeyEventType.KeyDown) scroll(SCROLL_STEP_PX); true }
                    Key.DirectionUp -> { if (e.type == KeyEventType.KeyDown) scroll(-SCROLL_STEP_PX); true }
                    Key.DirectionLeft, Key.DirectionRight -> true
                    else -> false
                }
            }
            .padding(horizontal = spacing.tvSafeHorizontal, vertical = spacing.tvSafeVertical),
    ) {
        val logoWidth = maxWidth * HERO_LOGO_WIDTH_FRACTION
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(spacing.xxl)) {
            Column(Modifier.weight(0.46f).fillMaxHeight()) {
                DetailsTitleSlot(content.title, content.logoUrl, logoWidth, Modifier.fillMaxWidth())
                Column(
                    Modifier.weight(1f).verticalScroll(startScroll),
                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    Spacer(Modifier.height(spacing.xs))
                    content.factsLine()
                    // One badge tall even empty, as on the hero: an age rating arriving late moves nothing.
                    Box(Modifier.heightIn(min = tv.own.owntv.ui.shared.components.ratingLineHeight())) { DetailsTechBadges(content.badges) }
                    content.overview?.let { Body(it) }
                    if (content.genres.isNotEmpty()) {
                        Section(stringResource(R.string.details_section_genres), content.genres.joinToString(listSeparator()))
                    }
                }
                Spacer(Modifier.height(spacing.lg))
                PillButton(
                    text = stringResource(R.string.common_ok),
                    onClick = onClose,
                    modifier = Modifier.focusRequester(ok),
                    translucent = true,
                )
            }
            MoreSections(content.sections, endScroll, Modifier.weight(0.54f).fillMaxHeight())
        }
    }
}

@Composable
private fun MoreSections(sections: List<DetailsSection>, scroll: ScrollState, modifier: Modifier) {
    val spacing = MonoThemeTokens.spacing
    Column(
        modifier.verticalScroll(scroll).padding(top = spacing.xl, bottom = spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.lg),
    ) {
        sections.forEach { section ->
            val (heading, text) = sectionText(section)
            Section(heading, text)
        }
    }
}

@Composable
private fun sectionText(section: DetailsSection): Pair<String, String> {
    val sep = listSeparator()
    val locale = appLocale()
    return when (section) {
        is DetailsSection.Audio -> stringResource(R.string.details_section_audio) to audioText(section.audio)
        is DetailsSection.Subtitles ->
            stringResource(R.string.details_section_subtitles) to section.languages.joinToString(sep) { languageLabel(it, locale) }
        is DetailsSection.Starring -> stringResource(R.string.details_section_starring) to section.names.joinToString(sep)
        is DetailsSection.SupportingCast -> stringResource(R.string.details_section_supporting) to section.names.joinToString(sep)
        is DetailsSection.OriginalTitle -> stringResource(R.string.details_section_original_title) to section.title
        is DetailsSection.ReleaseDate -> stringResource(R.string.details_section_release_date) to releaseDate(section.isoDate)
        is DetailsSection.Provider ->
            stringResource(R.string.details_section_provider) to section.parts.joinToString(stringResource(R.string.content_epg_bits_separator))
    }
}

@Composable
private fun audioText(audio: DetailsAudio): String {
    val locale = appLocale()
    val language = audio.language?.let { languageLabel(it, locale) }
    return when {
        language == null -> stringResource(R.string.details_audio_dubbed_only)
        audio.dubbed -> stringResource(R.string.details_audio_dubbed, language)
        else -> stringResource(R.string.details_audio_original, language)
    }
}

/** An ISO language code in the app's language ("ar" reads "Arabic" or "العربية"); a name stays as it is. */
private fun languageLabel(code: String, locale: Locale): String {
    if (code.length !in 2..3 || !code.all { it.isLetter() }) return code
    return Locale.forLanguageTag(code.lowercase(Locale.ROOT)).getDisplayLanguage(locale)
        .takeIf { it.isNotBlank() && !it.equals(code, ignoreCase = true) }
        ?.replaceFirstChar { it.titlecase(locale) }
        ?: code
}

@Composable
private fun appLocale(): Locale = LocalConfiguration.current.locales[0] ?: Locale.ROOT

@Composable
private fun releaseDate(iso: String): String {
    val locale = appLocale()
    return runCatching {
        LocalDate.parse(iso).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))
    }.getOrDefault(iso).westernDigits()
}

@Composable
private fun listSeparator(): String = stringResource(R.string.details_list_separator)

@Composable
private fun Section(heading: String, text: String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        MonoText(
            heading,
            style = MonoThemeTokens.typography.label.copy(fontWeight = FontWeight.Bold),
            color = MonoThemeTokens.colors.onBackground,
            maxLines = 1,
        )
        Body(text)
    }
}

@Composable
private fun Body(text: String) {
    HeroBodyText(text)
}
