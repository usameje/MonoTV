package tv.own.owntv.features.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.core.live.ChannelNames

/** How the active profile's channels are named on screen; the shell provides it to everything it shows. */
val LocalChannelNames = staticCompositionLocalOf { ChannelNames() }

/** The names of the channels in the category [title], which need not repeat what it says. */
@Composable
internal fun channelNamesInside(title: CategoryLabel?): ChannelNames {
    val names = LocalChannelNames.current
    return remember(names, title) { names.inside(title) }
}

@Composable
internal fun ChannelNamesInside(title: CategoryLabel?, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalChannelNames provides channelNamesInside(title), content = content)
