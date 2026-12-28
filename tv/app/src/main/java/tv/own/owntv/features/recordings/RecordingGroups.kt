package tv.own.owntv.features.recordings

import tv.own.owntv.R
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.model.RecordingStatus

/**
 * Everything the recorder has done, is doing, or could not do, under its label.
 *
 * Five groups rather than the two downloads have, and the last is the one that matters: **Missed**.
 * A download that fails can be tried again tomorrow; a live programme that was not recorded is gone,
 * so "it did not happen, and here is why" is a result the user has to be told rather than an error
 * to retry. That is why every missed and failed row carries its reason in words.
 *
 * Cancelled recordings are not shown at all. The user cancelled it; a list that keeps reminding them
 * of something they deliberately called off is a list they stop reading.
 */
internal fun recordingGroups(recordings: List<RecordingEntity>): List<Pair<Int, List<RecordingEntity>>> = listOf(
    R.string.recording_group_now to recordings.filter { it.status == RecordingStatus.RECORDING },
    // Soonest first: a scheduled list is read forwards, unlike the finished ones.
    R.string.recording_group_scheduled to recordings.filter { it.status == RecordingStatus.SCHEDULED }.sortedBy { it.startMs },
    R.string.recording_group_completed to recordings.filter { it.status == RecordingStatus.COMPLETED },
    R.string.recording_group_failed to recordings.filter { it.status == RecordingStatus.FAILED },
    R.string.recording_group_missed to recordings.filter { it.status == RecordingStatus.MISSED },
).filter { it.second.isNotEmpty() }

/**
 * How many minutes were actually captured — from the clock where the recorder wrote one, and from
 * the programme's own length where it did not. Never zero: a recording that exists ran for some part
 * of a minute, and "0 minutes" would read as a failure that it is not.
 */
internal fun recordedMinutes(recording: RecordingEntity): Int {
    val started = recording.startedAt
    val ended = recording.endedAt
    val span = if (started != null && ended != null && ended > started) ended - started else recording.programmeStopMs - recording.programmeStartMs
    return (span / 60_000L).toInt().coerceAtLeast(1)
}
