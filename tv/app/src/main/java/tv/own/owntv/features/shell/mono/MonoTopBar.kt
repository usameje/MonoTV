package tv.own.owntv.features.shell.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.weather.WeatherInfo
import tv.own.owntv.ui.components.LocalInAppToast
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.ProfilePortrait
import tv.own.owntv.ui.components.mono.HeroPageState
import tv.own.owntv.ui.components.mono.TabBar
import tv.own.owntv.ui.components.mono.TabBarIcon
import tv.own.owntv.ui.components.mono.TabBarWeather
import tv.own.owntv.ui.components.mono.WeatherOutlineIcon
import tv.own.owntv.ui.shared.format.formatClock
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.features.shell.ContinueActions

/**
 * Everything [ForYouScreen] needs from [MonoShell], whose top bar lies over its [HeroPage].
 */
@Immutable
internal class MonoHomeHost(
    val heroState: HeroPageState,
    val barFade: MonoBarFade,
    val onFocusBar: () -> Unit,
    val activeProfileId: Long?,
    val activePlaylistId: Long,
    /** A Continue watching card's actions: OK, "More details" and "Remove from Continue watching". */
    val continueActions: ContinueActions,
)

@Composable
internal fun MonoTopBar(
    tabs: List<MonoTab>,
    selectedIndex: Int,
    selectedSection: MainSection,
    avatarId: Int,
    avatarPath: String,
    profileName: String,
    weatherInfo: WeatherInfo?,
    weatherFahrenheit: Boolean,
    selectedTab: FocusRequester,
    focusable: () -> Boolean,
    onSelectTab: (MonoTab) -> Unit,
    onSearch: () -> Unit,
    onProfile: () -> Unit,
    onDown: (fromIcon: Boolean) -> Unit,
    onBarFocusChanged: (Boolean) -> Unit,
    onBarHorizontalKey: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val toast = LocalInAppToast.current
    // A new time is read by the clock alone.
    val time = produceState(formatClock(context, System.currentTimeMillis()), context) {
        while (true) {
            delay(1_000)
            value = formatClock(context, System.currentTimeMillis())
        }
    }
    val weather = rememberUpdatedState(
        weatherInfo?.let { info ->
            val degrees = if (weatherFahrenheit) (info.temperatureC * 9 / 5 + 32).toInt() else info.temperatureC.toInt()
            val art: @Composable (Modifier) -> Unit = remember(info) {
                { WeatherOutlineIcon(info.symbolKey(), MonoThemeTokens.colors.onSurfaceMuted, it) }
            }
            TabBarWeather(
                icon = OwnTVIcon.SUN,
                temperature = stringResource(R.string.common_weather_degrees_city, degrees, "").trim().westernDigits(),
                temperatureAndCity = info.city.takeIf { it.isNotBlank() }?.let {
                    stringResource(R.string.common_weather_degrees_city, degrees, it).westernDigits()
                },
                art = art,
            )
        },
    )
    // The same list while the names are, so the bar is not recomposed for a new temperature.
    val names = tabs.map { stringResource(it.label) }
    val tabNames = remember(names) { names }
    val profileArt: @Composable (Modifier) -> Unit = remember(avatarId, avatarPath, profileName) {
        { artModifier -> ProfilePortrait(avatarId = avatarId, name = profileName, picturePath = avatarPath, modifier = artModifier) }
    }
    TabBar(
        tabs = tabNames,
        selected = selectedIndex,
        onSelect = { index ->
            val chosen = tabs.getOrNull(index)
            if (chosen != null && tabOpens(chosen, monoTabOf(selectedSection))) onSelectTab(chosen)
        },
        searchLabel = stringResource(R.string.common_nav_search),
        onSearch = onSearch,
        profileLabel = profileName.ifBlank { stringResource(R.string.profiles_default_name) },
        onProfile = onProfile,
        clock = { time.value },
        weather = { weather.value },
        selectedTab = selectedTab,
        focusable = focusable,
        landingIcon = if (selectedSection == MainSection.SEARCH) TabBarIcon.SEARCH else TabBarIcon.PROFILE,
        onDown = onDown,
        profileArt = profileArt,
        modifier = modifier
            .onFocusChanged { onBarFocusChanged(it.hasFocus) }
            .onSizeChanged { toast.tabBarHeightPx = it.height }
            // A key moving along the bar is the user being on it. Focus alone is not: it
            // also falls here by itself when the focused screen is replaced.
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown &&
                    (e.key == Key.DirectionLeft || e.key == Key.DirectionRight)
                ) {
                    onBarHorizontalKey()
                }
                false
            },
    )
}

/** The tab's name. */
internal val MonoTab.label: Int
    get() = when (this) {
        MonoTab.FOR_YOU -> R.string.common_nav_for_you
        MonoTab.LIVE -> R.string.common_nav_live
        MonoTab.MOVIES -> R.string.common_nav_movies
        MonoTab.SERIES -> R.string.common_nav_series
        MonoTab.SPORTS -> R.string.sports_title
        MonoTab.LIBRARY -> R.string.common_nav_library
    }
