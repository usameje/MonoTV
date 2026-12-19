package tv.own.owntv.features.live

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.live.CatchupJumps
import tv.own.owntv.ui.components.TimeWheel
import tv.own.owntv.ui.components.mono.MonoPopupDialog
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.components.twoDigits
import tv.own.owntv.ui.format.rememberBestDateFormatter
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import java.util.TimeZone

/** Exact-time wheel picker for a catch-up channel inside a near-opaque [MonoPopupDialog]. */
@Composable
internal fun CatchupManualTimeDialog(
    windowSec: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val nowMs = remember { System.currentTimeMillis() }
    val zone = remember { TimeZone.getDefault() }
    val formatDay = rememberBestDateFormatter("EEEMMMd")
    var point by remember {
        mutableStateOf(
            CatchupJumps.clampToArchive(
                CatchupJumps.pointAt(CatchupJumps.instantFor(3600, nowMs), nowMs, zone),
                nowMs,
                zone,
                windowSec,
            ),
        )
    }
    val maxDaysAgo = remember(windowSec) { CatchupJumps.selectableDays(windowSec) - 1 }

    fun nudge(deltaDays: Int = 0, deltaHours: Int = 0, deltaMinutes: Int = 0) {
        val p = point
        val next = CatchupJumps.Point(
            daysAgo = (p.daysAgo + deltaDays).coerceIn(0, maxDaysAgo),
            hour = ((p.hour + deltaHours) + 24) % 24,
            minute = ((p.minute + deltaMinutes) + 60) % 60,
        )
        point = CatchupJumps.clampToArchive(next, nowMs, zone, windowSec)
    }

    val dayFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { dayFocus.requestFocus() } }
    MonoPopupDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.content_catchup_jump_exact),
        body = stringResource(R.string.content_catchup_jump_hint),
        width = 480.dp,
        buttons = {
            PillButton(stringResource(R.string.common_cancel), onClick = onDismiss)
            PillButton(
                text = stringResource(R.string.content_play),
                onClick = { onPick(CatchupJumps.offsetSecOf(point, nowMs, zone)) },
                primary = true,
            )
        },
    ) {
        val colors = MonoThemeTokens.colors
        Row(
            Modifier.fillMaxWidth().focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TimeWheel(
                value = formatDay(CatchupJumps.instantOf(point, nowMs, zone)).westernDigits(),
                onUp = { nudge(deltaDays = -1) },
                onDown = { nudge(deltaDays = +1) },
                modifier = Modifier.weight(1.6f).focusRequester(dayFocus),
            )
            TimeWheel(
                value = twoDigits(point.hour),
                onUp = { nudge(deltaHours = +1) },
                onDown = { nudge(deltaHours = -1) },
                modifier = Modifier.weight(1f),
            )
            MonoText(":", style = MonoThemeTokens.typography.title, color = colors.onSurfaceMuted)
            TimeWheel(
                value = twoDigits(point.minute),
                onUp = { nudge(deltaMinutes = +1) },
                onDown = { nudge(deltaMinutes = -1) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}
