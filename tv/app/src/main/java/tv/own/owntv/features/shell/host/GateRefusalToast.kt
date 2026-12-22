package tv.own.owntv.features.shell.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalResources
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.categorylock.PlaybackAccess
import tv.own.owntv.core.categorylock.PlaybackGate
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.components.mono.MonoToast
import tv.own.owntv.ui.components.rememberInAppToast

/** Says why nothing opened when the [PlaybackGate] refused, over every screen and the player. */
@Composable
internal fun GateRefusalToast(gate: PlaybackGate = koinInject()) {
    val toast = rememberInAppToast()
    val resources = LocalResources.current
    LaunchedEffect(gate, resources) {
        gate.refusals.collect { reason ->
            val text = if (reason == PlaybackAccess.LOCKED) R.string.content_category_locked_placeholder else R.string.content_not_for_profile
            toast.show(resources.getString(text), kind = ToastKind.ERROR)
        }
    }
    MonoToast(toast)
}
