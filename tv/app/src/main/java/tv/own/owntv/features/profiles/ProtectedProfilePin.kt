package tv.own.owntv.features.profiles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.categorylock.PinAttempt
import tv.own.owntv.ui.components.mono.MonoPinPanel

/**
 * The PIN prompt for a protected profile that is not the one in use: either its profile PIN or its
 * Settings PIN opens it ([verify], core's ProfileProtection, which counts wrong entries on the
 * profile door). [body] says what the PIN is for. The start screen uses it too, with its own [title].
 */
@Composable
internal fun ProtectedProfilePinDialog(
    profileName: String,
    body: String,
    verify: suspend (String) -> PinAttempt,
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.settings_backup_profile_locked, profileName),
    wrongText: String = stringResource(R.string.settings_backup_pin_incorrect),
) {
    var wrong by remember { mutableStateOf(false) }
    var waitSeconds by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(waitSeconds > 0) {
        while (waitSeconds > 0) { delay(1_000); waitSeconds-- }
    }
    MonoPinPanel(
        title = title,
        line = body,
        error = if (wrong) wrongText else null,
        waitSeconds = waitSeconds,
        onSubmit = { entered ->
            scope.launch {
                when (val result = verify(entered)) {
                    PinAttempt.Accepted -> onUnlocked()
                    PinAttempt.Wrong -> wrong = true
                    is PinAttempt.Wait -> { wrong = false; waitSeconds = result.seconds }
                }
            }
        },
        onDismiss = onDismiss,
    )
}
