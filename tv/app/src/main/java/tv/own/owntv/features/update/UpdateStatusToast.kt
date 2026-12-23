package tv.own.owntv.features.update

import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.StagePopupLook
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import androidx.tv.material3.Text
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.R
import tv.own.owntv.ui.stage.stageGlass
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.stageText
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.core.update.UpdateManager
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.keepsToastBelow

/**
 * The automatic startup update check. "You're up to date" and a failure are said in the app's toast; the
 * check itself is quiet. When an update exists, a card in the same corner asks What's new / Later, and
 * takes the D-pad focus.
 */
@Composable
fun UpdateStatusToast(onDone: () -> Unit, onViewChangelog: () -> Unit, modifier: Modifier = Modifier) {
    val manager: UpdateManager = koinInject()
    val state by manager.state.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }

    val toast = rememberInAppToast()
    val latest = stringResource(R.string.update_latest, manager.currentVersion)
    val failure = (state as? UpdateManager.State.Failed)?.let { updateFailureText(it.failure).westernDigits() }

    // An outcome with nothing to decide is a toast; an available update keeps the card up.
    LaunchedEffect(state) {
        when (state) {
            UpdateManager.State.UpToDate -> { toast.show(latest, kind = ToastKind.SUCCESS); onDone() }
            is UpdateManager.State.Failed -> { toast.show(failure.orEmpty(), kind = ToastKind.ERROR); onDone() }
            is UpdateManager.State.Available -> runCatching { focus.requestFocus() }
            UpdateManager.State.Idle -> onDone()
            else -> Unit
        }
    }

    if (state !is UpdateManager.State.Available && state !is UpdateManager.State.Downloading) return
    StagePopupLook { Column(
        modifier = modifier
            .padding(top = 40.mpx, end = 40.mpx)
            .keepsToastBelow()
            .widthIn(min = 460.mpx, max = 680.mpx)
            .stageGlass(26.mpx, overContent = true)
            .padding(horizontal = 26.mpx, vertical = 20.mpx)
            .focusGroup(),
    ) {
        when (val s = state) {
            is UpdateManager.State.Available -> {
                BackHandler { onDone() } // Back = Later
                Text(stringResource(R.string.update_available), style = MonoThemeTokens.typography.heading, color = StageColors.Text)
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.update_ready, s.info.version, manager.currentVersion),
                    style = MonoThemeTokens.typography.meta, color = StageColors.Muted,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    // "What's New" opens the full changelog dialog (same view the manual check uses);
                    // both update paths show the changelog before downloading.
                    tv.own.owntv.ui.stage.StageButton(stringResource(R.string.update_whats_new), onClick = onViewChangelog, height = 52.mpx, textSize = 18, tinted = true, modifier = Modifier.focusRequester(focus))
                    tv.own.owntv.ui.stage.StageButton(stringResource(R.string.update_later), onClick = onDone, height = 52.mpx, textSize = 18)
                }
            }
            is UpdateManager.State.Downloading -> Row(verticalAlignment = Alignment.CenterVertically) {
                OwnTVSpinner(sizeDp = 18)
                Spacer(Modifier.width(14.mpx))
                Text(stringResource(R.string.update_downloading, s.percent), style = stageText(17, 500), color = StageColors.Muted)
            }
            else -> Unit
        }
    } }
}
