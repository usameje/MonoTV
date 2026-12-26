package tv.own.owntv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Compact technical stream readout styled with the active Mono theme's translucent overlay surface
 * and hairline border. Polled on [PlayerHeartbeat.beat].
 */
@Composable
fun StreamInfoOverlay(player: PlaybackEngine, modifier: Modifier = Modifier) {
    var rows by remember { mutableStateOf(emptyList<StreamInfoRow>()) }
    val backendLabel by player.backendLabel.collectAsStateWithLifecycle()
    LaunchedEffect(player) {
        PlayerHeartbeat.beat.collect { rows = player.streamInfo() }
    }
    if (rows.isEmpty()) return
    val res = LocalResources.current
    val palette = PlayerHudTheme.palette
    val shape = MonoThemeTokens.shapes.large

    Column(
        modifier = modifier
            .widthIn(min = 300.dp, max = 420.dp)
            .clip(shape)
            .background(palette.panelSurface)
            .border(1.dp, palette.panelBorder, shape)
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MonoText(
                text = stringResource(R.string.player_stream_info).uppercase(),
                style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.SemiBold),
                color = palette.ink,
                maxLines = 1,
                textDirection = TextDirection.Content,
            )
            backendLabel?.takeIf { it.isNotBlank() }?.let { engine ->
                MonoText(
                    text = engine.uppercase(),
                    style = MonoThemeTokens.typography.meta,
                    color = palette.inkMuted,
                    maxLines = 1,
                    textDirection = TextDirection.Ltr,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                MonoText(
                    text = stringResource(row.label.titleRes),
                    style = MonoThemeTokens.typography.meta,
                    color = palette.inkMuted,
                    modifier = Modifier.weight(0.32f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
                MonoText(
                    text = row.value.displayText(res).westernDigits(),
                    style = MonoThemeTokens.typography.meta.copy(fontFamily = FontFamily.Monospace),
                    color = palette.ink,
                    modifier = Modifier.weight(0.68f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Ltr,
                )
            }
        }
    }
}
