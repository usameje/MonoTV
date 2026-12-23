package tv.own.owntv.features.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.ui.format.vodRuntime

/** "42 min", "1 h 05 min": the app's one duration formatter ([vodRuntime]), in western digits. */
@Composable
fun durationText(minutes: Long): String = vodRuntime((minutes * 60).toInt())

/** "31 min left", "1 h 05 min left". */
@Composable
fun timeLeftText(minutes: Long): String = stringResource(R.string.home_time_left, durationText(minutes))
