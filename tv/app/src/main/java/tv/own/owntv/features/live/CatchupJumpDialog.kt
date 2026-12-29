package tv.own.owntv.features.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.live.CatchupJumps
import tv.own.owntv.core.live.CatchupProgrammeStart
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.format.formatBestDateTime
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import java.util.TimeZone

/** "Go back to…" rows for picking a wall-clock point in a channel's catch-up archive. */
@Composable
internal fun CatchupJumpRows(
    offsetsSec: List<Int>,
    firstFocus: FocusRequester,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onChooseExact: (() -> Unit)? = null,
    programmeStart: CatchupProgrammeStart? = null,
) {
    val nowMs = remember { System.currentTimeMillis() }
    val zone = remember { TimeZone.getDefault() }
    val timeOnly = rememberSystemTimeFormatter()
    val context = LocalContext.current
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(MonoSidePanelDefaults.RowGap)) {
        if (programmeStart != null) {
            item(key = "programme-start", contentType = "jump_start") {
                val label = if (programmeStart.title.isEmpty()) {
                    stringResource(R.string.content_catchup_jump_programme_start_untitled)
                } else {
                    stringResource(R.string.content_catchup_jump_programme_start, programmeStart.title)
                }
                MonoSidePanelItem(
                    text = label,
                    subtitle = stringResource(R.string.content_catchup_jump_programme_start_at, timeOnly(programmeStart.startMs).westernDigits()),
                    icon = OwnTVIcon.SKIP_PREVIOUS,
                    onClick = { onPick(programmeStart.offsetSec(System.currentTimeMillis())) },
                    modifier = Modifier.focusRequester(firstFocus),
                )
            }
        }
        items(offsetsSec, key = { it }, contentType = { "jump_offset" }) { offset ->
            val at = CatchupJumps.instantFor(offset, nowMs)
            val label = (if (CatchupJumps.crossesDay(offset, nowMs, zone)) formatBestDateTime(context, "EEE", at) else timeOnly(at)).westernDigits()
            MonoSidePanelItem(
                text = label,
                icon = OwnTVIcon.CATCHUP,
                onClick = { onPick(offset) },
                modifier = if (programmeStart == null && offset == offsetsSec.first()) Modifier.focusRequester(firstFocus) else Modifier,
            )
        }
        if (onChooseExact != null) {
            item(key = "exact", contentType = "jump_exact") {
                MonoSidePanelItem(
                    text = stringResource(R.string.content_catchup_jump_exact),
                    icon = OwnTVIcon.CLOCK,
                    onClick = onChooseExact,
                )
            }
        }
    }
}

/** The side panel of the player's "Go back to…" action. */
@Composable
internal fun CatchupJumpDialog(
    title: String,
    offsetsSec: List<Int>,
    windowSec: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
    programmeStart: CatchupProgrammeStart? = null,
) {
    val firstFocus = remember { FocusRequester() }
    var manual by remember { mutableStateOf(false) }
    if (manual) {
        CatchupManualTimeDialog(
            windowSec = windowSec,
            onPick = { manual = false; onPick(it) },
            onDismiss = { manual = false },
        )
    }
    MonoSidePanelHost(
        title = title,
        onBack = onDismiss,
        icon = OwnTVIcon.CATCHUP,
        line = stringResource(R.string.content_catchup_jump_prompt),
        initialFocus = firstFocus,
        scrollable = false,
    ) {
        CatchupJumpRows(
            offsetsSec = offsetsSec,
            firstFocus = firstFocus,
            onPick = onPick,
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            onChooseExact = { manual = true },
            programmeStart = programmeStart,
        )
    }
}
