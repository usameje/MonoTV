package tv.own.owntv.features.epg

import tv.own.owntv.ui.stage.StagePopup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.features.home.durationText
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.theme.mpx

/** "Starts in 58 min · 20:05 – 21:40 · 95 min · Sky Cinema Family" — or "Live now · …", or just the times once it has been on. */
@Composable
internal fun programmeEyebrow(p: EpgProgrammeEntity, channelName: String, now: Long): String {
    val formatTime = rememberSystemTimeFormatter()
    val range = stringResource(R.string.content_live_time_range_plain, formatTime(p.startMs), formatTime(p.stopMs))
    val lead = when {
        p.startMs > now -> stringResource(R.string.content_epg_starts_in, durationText(((p.startMs - now) + 59_999) / 60_000))
        p.stopMs > now -> stringResource(R.string.content_live_now)
        else -> null
    }
    val length = ((p.stopMs - p.startMs) / 60_000L).toInt().takeIf { it > 0 }?.let { durationText(it.toLong()) }
    return listOfNotNull(lead, range, length, channelName).joinToString(" · ")
}

/** A reminder's line: "Starts in 5 min · 20:05 – 21:40 · Sky Cinema Family" (the prompt, and Notify only's message). */
@Composable
internal fun reminderEyebrow(reminder: tv.own.owntv.core.database.entity.ReminderEntity): String = programmeEyebrow(
    EpgProgrammeEntity(sourceId = 0, epgChannelId = "", startMs = reminder.startMs, stopMs = reminder.stopMs, title = reminder.title),
    reminder.channelName,
    System.currentTimeMillis(),
)

/**
 * The reminder prompt (Programme reminders = Ask to switch): the programme about to start, with
 * Watch channel and Dismiss. It opens over whatever is on screen, the player included.
 */
@Composable
internal fun ReminderPrompt(
    reminder: tv.own.owntv.core.database.entity.ReminderEntity,
    onWatch: () -> Unit,
    onDismiss: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(reminder.id) { kotlinx.coroutines.delay(60); runCatching { focus.requestFocus() } }
    BackHandler { onDismiss() }
    val eyebrow = reminderEyebrow(reminder)
    StagePopup(
        onDismiss = onDismiss,
        title = reminder.title,
        eyebrow = eyebrow,
        eyebrowIcon = OwnTVIcon.BELL,
        width = 760.mpx,
        buttons = {
            StageButton(stringResource(R.string.common_dismiss), onClick = onDismiss)
            StageButton(stringResource(R.string.content_epg_watch_channel), onClick = onWatch, icon = OwnTVIcon.LIVE_TV, modifier = Modifier.focusRequester(focus))
        },
    )
}
