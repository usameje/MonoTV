package tv.own.owntv.features.sports

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.sports.MatchAlert
import tv.own.owntv.core.sports.MatchNotifications
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.ui.stage.StageTag
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/**
 * The line under the channel name while the info bar is open: "● LIVE **Frankfurt 2–1 Köln** · 63' · ESPN".
 * It asks for the score only while it is drawn, so a closed bar costs no request. Spoiler-free shows
 * the two teams without the score.
 */
@Composable
fun MatchScoreLine(playback: SportsPlayback, match: Match, spoilerFree: Boolean) {
    val m by remember(match.key) { playback.score(match) }.collectAsStateWithLifecycle(match)
    val context = LocalContext.current
    val sep = stringResource(R.string.content_epg_bits_separator)
    Row(
        Modifier.padding(top = 6.mpx),
        horizontalArrangement = Arrangement.spacedBy(10.mpx),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (m.isLive) LiveMark(stringResource(R.string.player_live), 15f)
        // Before kick-off: no score yet, and the day and time in the user's own words, not ESPN's US text.
        val pre = m.state == tv.own.owntv.core.sports.model.MatchState.PRE
        val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
        val today = stringResource(R.string.content_epg_today)
        Text(
            if (spoilerFree || pre) MatchNotifications.pair(context, m) else MatchNotifications.scoreLine(context, m),
            style = stageText(19, 700), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        val status = when {
            m.isLive -> clockText(m)
            pre -> (dayOf(m.startMs, locale) ?: today) + sep + timeText(m.startMs)
            else -> m.statusText
        }
        Text(
            listOfNotNull(status, ESPN).joinToString(sep, prefix = sep),
            style = stageText(19, 400), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The score provider's name as the credit shows it; a brand, not translated. */
private const val ESPN = "ESPN"

/**
 * The goal toast: "⚽ Goal for a team you follow — Liverpool 1–0 Brentford · Salah 38'", top right over the picture,
 * for eight seconds. Never for the match being watched. OK switches to that match (the player handles the key).
 */
@Composable
fun GoalToast(alert: MatchAlert, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val sep = stringResource(R.string.content_epg_bits_separator)
    val m = alert.match
    val who = listOfNotNull(alert.player, m.clock?.display?.takeIf { it.isNotBlank() }).joinToString(" ").ifBlank { null }
    Row(
        modifier
            .width(525.mpx)
            .background(Color(0xD906090B), RoundedCornerShape(21.mpx))
            .padding(horizontal = 24.mpx, vertical = 18.mpx),
        horizontalArrangement = Arrangement.spacedBy(18.mpx),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(GOAL_MARK, style = stageText(33, 400), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.sports_goal_toast), style = stageText(20, 800), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(MatchNotifications.scoreLine(context, m), who).joinToString(sep),
                style = stageText(18, 400), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        StageTag(stringResource(R.string.common_ok) + sep + stringResource(R.string.sports_switch))
    }
}

private const val GOAL_MARK = "⚽"
