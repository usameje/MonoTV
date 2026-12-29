package tv.own.owntv.features.settings.lock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.settings.requiresPin
import tv.own.owntv.features.profiles.PinLockedScreen
import tv.own.owntv.features.profiles.PinPrompt

/** Whether Settings still waits for its PIN, and the way to enter it. */
@Immutable
internal data class SettingsGate(val locked: Boolean = false, val ask: () -> Unit = {})

/**
 * Settings and the profile's Settings PIN. [content] learns from its [SettingsGate] whether the PIN is still missing, and
 * then shows nothing that needs it. With [pinFirst], when something asked for one page of Settings, the PIN comes before
 * [content]; Back from it calls [onDismiss] without opening Settings, and [lockedModifier] places the screen behind it.
 */
@Composable
internal fun SettingsPinGate(
    pinFirst: Boolean,
    onDismiss: () -> Unit,
    lockedModifier: Modifier = Modifier,
    content: @Composable (SettingsGate) -> Unit,
) {
    val vm = koinViewModel<SettingsPinViewModel>()
    val lock by vm.lock.collectAsState()
    if (!lock.loaded) return
    // Decided when the visit starts, per profile: leaving Settings or switching profile locks it
    // again, and turning the lock on from inside Settings does not throw the user out.
    var unlocked by remember(lock.profileId) { mutableStateOf(!lock.requiresPin(unlocked = false)) }
    var asking by remember(lock.profileId) { mutableStateOf(false) }
    val pin = lock.pin
    val locked = pin != null && lock.requiresPin(unlocked)
    if (pin != null && locked && pinFirst) {
        PinLockedScreen(
            title = stringResource(MainSection.SETTINGS.labelRes),
            pin = pin,
            door = tv.own.owntv.core.categorylock.PinDoor.SETTINGS,
            onUnlock = { unlocked = true },
            onDismiss = onDismiss,
            modifier = lockedModifier,
        )
        return
    }
    content(SettingsGate(locked) { asking = true })
    if (pin != null && locked && asking) {
        PinPrompt(
            pin = pin,
            door = tv.own.owntv.core.categorylock.PinDoor.SETTINGS,
            line = stringResource(R.string.content_pin_unlocks, stringResource(MainSection.SETTINGS.labelRes)),
            onUnlock = { unlocked = true; asking = false },
            onDismiss = { asking = false },
        )
    }
}
