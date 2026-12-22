package tv.own.owntv.features.live

import androidx.compose.runtime.staticCompositionLocalOf
import tv.own.owntv.core.live.ChannelNames

/** How the active profile's channels are named on screen; the shell provides it to everything it shows. */
val LocalChannelNames = staticCompositionLocalOf { ChannelNames() }
