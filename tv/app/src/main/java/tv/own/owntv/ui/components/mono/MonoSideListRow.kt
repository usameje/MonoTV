package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.own.owntv.R
import tv.own.owntv.features.live.mono.MonoCategoryName
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.MonoProgressBar
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** A row of [MonoSideList]: a logo and a name on the video, or, with the focus, a card that also says what is on. */
@Composable
internal fun MonoSideListRow(row: SideListRow, focused: Boolean, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val ink = if (focused) colors.onAccent else colors.onBackground
    val card = if (focused) {
        Modifier
            .padding(vertical = 6.dp)
            .monoFocusCard(colors, MonoThemeTokens.shapes.large, LocalLayoutDirection.current == LayoutDirection.Rtl)
    } else {
        Modifier
    }
    Row(
        modifier
            .fillMaxWidth()
            .then(card)
            .heightIn(min = if (focused) 64.dp else 44.dp)
            .padding(horizontal = ROW_INSET, vertical = if (focused) 10.dp else 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (row.channel) {
            ChannelLogoTile(
                logoUrl = row.logoUrl,
                modifier = if (focused) Modifier.size(68.dp, 48.dp) else Modifier.size(40.dp, 28.dp),
                fill = Color.Transparent,
                surface = if (focused) colors.accent else colors.background,
            ) {
                OwnTVIcon(OwnTVIcon.LIVE_TV, tint = ink, modifier = Modifier.size(if (focused) 28.dp else 18.dp))
            }
        } else if (row.icon != null) {
            OwnTVIcon(row.icon, tint = ink, modifier = Modifier.size(if (focused) 22.dp else 16.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MonoCategoryName(
                label = row.name,
                style = MonoThemeTokens.typography.cardTitle.copy(
                    fontSize = if (focused) 17.sp else 14.sp,
                    lineHeight = if (focused) 22.sp else 19.sp,
                    fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
                ),
                color = ink,
                onFocusFill = focused,
            )
            if (focused) SideListCardFacts(row, ink)
        }
        if (row.favourite) MonoFavouriteMark(onFocusFill = focused)
        if (row.locked) OwnTVIcon(OwnTVIcon.LOCK, tint = ink, modifier = Modifier.size(14.dp))
        if (row.playing) PlayingMark(ink)
    }
}

/** What the focused card adds under the name: the programme, how far it is, and what is left of it. */
@Composable
private fun SideListCardFacts(row: SideListRow, ink: Color) {
    val small = MonoThemeTokens.typography.meta.copy(fontSize = 12.sp, lineHeight = 16.sp)
    row.line?.takeIf { it.isNotBlank() }?.let {
        MonoText(text = it, style = small, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    row.progress?.let {
        MonoProgressBar(it, Modifier.fillMaxWidth().padding(vertical = 2.dp), height = 3.dp, onFocusFill = true, fill = ink)
    }
    row.timeLeft?.let { MonoText(text = it, style = small, color = ink, maxLines = 1) }
}

/** Three small bars like a sound level: this is the channel you hear. */
@Composable
private fun PlayingMark(color: Color) {
    val description = stringResource(R.string.shell_now_playing)
    Canvas(Modifier.size(14.dp, 12.dp).semantics { contentDescription = description }) {
        val bar = size.width / 5f
        PLAYING_BARS.forEachIndexed { i, part ->
            val height = size.height * part
            drawRoundRect(color, Offset(i * bar * 2f, size.height - height), Size(bar, height), CornerRadius(bar / 2f))
        }
    }
}

private val PLAYING_BARS = listOf(0.55f, 1f, 0.75f)
