package tv.own.owntv.features.shell.host

/** Number visibility for channel captions, including logo fallbacks shared by several pages. */
internal val LocalShowChannelNumbers = androidx.compose.runtime.compositionLocalOf { true }

/** Player presentation: hidden, fullscreen, or the music player: its bar or its full screen. */
internal enum class PlayerMode { NONE, FULLSCREEN, AUDIO, AUDIO_HUD }
