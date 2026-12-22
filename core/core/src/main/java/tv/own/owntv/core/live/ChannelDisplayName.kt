package tv.own.owntv.core.live

import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName

/**
 * A channel's name as a screen shows it, and under which key its measured quality is found ([ChannelQuality.badge];
 * null = never measured). Only for showing: what is stored, searched and matched with a guide stays the provider's.
 */
data class ChannelDisplayName(val name: String, val qualityKey: String? = null) {

    companion object {
        /** [name] cleaned ([LiveNames]). */
        fun of(name: String, qualityKey: String? = null): ChannelDisplayName = ChannelDisplayName(LiveNames.read(name).name, qualityKey)
    }
}

/** How every screen of a profile names its channels: a name the user typed exactly as typed, any other cleaned. */
class ChannelNames(private val renamed: Map<String, String> = emptyMap()) {

    fun of(channel: ChannelEntity): ChannelDisplayName = ChannelDisplayName(
        name = renamed[CustomizeKeys.channel(channel)] ?: LiveNames.read(channel.name).name,
        qualityKey = ChannelQuality.keyOf(channel),
    )
}

/** [channel] under the name the user gave it, still knowing the provider's; itself when there is none. */
fun SectionCustomizations.renamed(channel: ChannelEntity): ChannelEntity =
    itemNames[CustomizeKeys.channel(channel)]?.let { channel.copy(name = it, providerName = channel.matchName) } ?: channel
