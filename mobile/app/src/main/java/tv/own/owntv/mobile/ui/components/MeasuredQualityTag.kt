package tv.own.owntv.mobile.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.koin.compose.koinInject
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.home.mono.VideoResolutionStore
import tv.own.owntv.core.live.ChannelQuality
import tv.own.owntv.mobile.ui.stage.StageTag

/** The real, measured quality of [channel] as a tag; nothing while it is not known, whatever its name says. */
@Composable
fun MeasuredQualityTag(channel: ChannelEntity) {
    val store = koinInject<VideoResolutionStore>()
    val key = ChannelQuality.keyOf(channel) ?: return
    val badges = remember(store, key) { store.all.map { ChannelQuality.badge(it[key]) }.distinctUntilChanged() }
    val known = remember(store, key) { ChannelQuality.badge(store.all.value[key]) }
    val badge by badges.collectAsStateWithLifecycle(known)
    badge?.let { StageTag(it) }
}
