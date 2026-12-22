package tv.own.owntv.features.live.mono

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.home.timeLeftText
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.shared.components.MonoProgressBar
import tv.own.owntv.ui.shared.components.MonoTechBadge
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The hero's two buttons and the ways out of them. */
internal class LiveHeroButtons(
    val onWatch: (ChannelEntity) -> Unit,
    val onMenu: (ChannelEntity) -> Unit,
    val onGuide: () -> Unit,
    val onUp: () -> Unit,
    val onDown: () -> Unit,
    val onList: () -> Unit,
) {
    val watch = FocusRequester()
    val guide = FocusRequester()

    /** Focus to `Watch live`, or to `TV guide` while there is no channel. */
    fun request(): Boolean = ask(watch) || ask(guide)

    fun ask(button: FocusRequester): Boolean = runCatching { button.requestFocus() }.getOrDefault(false)
}

/**
 * The previewed channel over its picture: logo, name, quality, what is on now, else why there is no picture.
 * Each line keeps its room, so the buttons stay where they are whatever arrives.
 */
@Composable
internal fun LiveHero(hero: LiveHeroState, liveVm: LiveViewModel, now: State<Long>, offline: Boolean, buttons: LiveHeroButtons, modifier: Modifier = Modifier) {
    val spacing = MonoThemeTokens.spacing
    val channel = hero.channel
    val note = rememberPreviewNote(liveVm, channel, offline)
    Column(modifier) {
        Row(
            Modifier.heightIn(min = NAME_ROW),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) { if (channel != null) HeroName(channel) }
        Spacer(Modifier.height(spacing.sm))
        HeroNow(rememberHeroProgramme(channel, liveVm), now, note)
        Spacer(Modifier.height(spacing.lg))
        HeroButtons(channel, buttons)
    }
}

private val NAME_ROW = 44.dp

@Composable
private fun HeroName(channel: ChannelEntity) {
    val names = LocalChannelNames.current
    val shown = remember(channel, names) { names.of(channel) }
    Row(horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.md), verticalAlignment = Alignment.CenterVertically) {
        if (!channel.displayLogoUrl.isNullOrBlank()) {
            ChannelLogoTile(
                logoUrl = channel.displayLogoUrl,
                modifier = Modifier.size(72.dp, NAME_ROW),
                fill = Color.Transparent,
                surface = MonoThemeTokens.colors.background,
            ) {}
        }
        MonoText(
            text = shown.name.westernDigits(),
            style = MonoThemeTokens.typography.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        shown.quality?.let { MonoTechBadge(it) }
    }
}

/** The programme on air: the provider's own answer for this channel when there is one, else the stored guide's. */
@Composable
private fun rememberHeroProgramme(channel: ChannelEntity?, liveVm: LiveViewModel): XtEpgEntry? {
    val asked by liveVm.zapGuide.collectAsStateWithLifecycle()
    val stored by liveVm.nowProgrammes.collectAsStateWithLifecycle()
    val shown by liveVm.previewChannel.collectAsStateWithLifecycle()
    if (channel == null) return null
    return asked?.now?.takeIf { shown?.id == channel.id } ?: stored[channel.id]
}

/** One line of text and the bar. */
@Composable
private fun HeroNow(programme: XtEpgEntry?, now: State<Long>, note: PreviewNote?) {
    val colors = MonoThemeTokens.colors
    val body = MonoThemeTokens.typography.body
    val line = with(LocalDensity.current) { body.lineHeight.toDp() }
    val progress = programme?.let { nowProgress(it, now.value) }
    Column(verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = line),
            horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The title and the time are texts of their own: a title in another direction cannot reorder the time.
            if (programme != null && progress != null) {
                MonoText(programme.title.westernDigits(), Modifier.weight(1f, fill = false), body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val minutes = ((programme.stopMs - now.value).coerceAtLeast(0L) + 59_999L) / 60_000L
                MonoText("·", style = body, color = colors.onSurfaceMuted)
                MonoText(timeLeftText(minutes).westernDigits(), style = body, color = colors.onSurfaceMuted, maxLines = 1)
            }
        }
        Box(Modifier.height(4.dp)) { if (progress != null) MonoProgressBar(progress, Modifier.width(240.dp)) }
        Row(
            Modifier.fillMaxWidth().heightIn(min = line).semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (note != null) {
                OwnTVIcon(OwnTVIcon.INFO, colors.onSurfaceMuted, Modifier.size(15.dp))
                MonoText(stringResource(note.text), style = body, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun HeroButtons(channel: ChannelEntity?, buttons: LiveHeroButtons) {
    val layoutDirection = LocalLayoutDirection.current
    fun Modifier.keys(onStart: () -> Unit, onEnd: () -> Unit) = onPreviewKeyEvent { e ->
        val action = when (e.key) {
            Key.DirectionUp -> buttons.onUp
            Key.DirectionDown -> buttons.onDown
            Key.Menu -> ({ channel?.let(buttons.onMenu); Unit })
            else -> when (e.key.horizontalDirection(layoutDirection)) {
                HorizontalDirection.START -> onStart
                HorizontalDirection.END -> onEnd
                null -> return@onPreviewKeyEvent false
            }
        }
        if (e.type == KeyEventType.KeyDown) action()
        true
    }
    Row(horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.md)) {
        if (channel != null) {
            PillButton(
                text = stringResource(R.string.sports_watch_live),
                onClick = { buttons.onWatch(channel) },
                translucent = true,
                leadingIcon = { OwnTVIcon(OwnTVIcon.PLAY, it, Modifier.size(16.dp), filled = true) },
                modifier = Modifier.focusRequester(buttons.watch).keys(buttons.onList) { buttons.ask(buttons.guide) },
            )
        }
        PillButton(
            text = stringResource(R.string.content_epg_title),
            onClick = buttons.onGuide,
            translucent = true,
            leadingIcon = { OwnTVIcon(OwnTVIcon.EPG, it, Modifier.size(16.dp)) },
            modifier = Modifier.focusRequester(buttons.guide)
                .keys({ if (channel == null || !buttons.ask(buttons.watch)) buttons.onList() }) {},
        )
    }
}
