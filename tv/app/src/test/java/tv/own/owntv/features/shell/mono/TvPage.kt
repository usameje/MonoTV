package tv.own.owntv.features.shell.mono

import tv.own.owntv.core.theme.UiZoom

/** The page of the new UI on a 1080p TV (960 x 540 dp at scale 1), in dp at UI [zoom]: about 1185 x 667 at 100. */
internal object TvPage {
    fun scale(zoom: Int): Float = UiZoom.factor(zoom) * MONO_TV_BASE_SCALE
    fun width(zoom: Int): Float = 960f / scale(zoom)
    fun height(zoom: Int): Float = 540f / scale(zoom)
}
