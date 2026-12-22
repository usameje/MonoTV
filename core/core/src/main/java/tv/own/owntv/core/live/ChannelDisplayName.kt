package tv.own.owntv.core.live

import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName

/**
 * A channel's name as a screen shows it, and its quality badge ("4K", "FHD", "HD"; null for SD or
 * unknown). Only for showing: what is stored, searched and matched with a guide stays the provider's.
 */
data class ChannelDisplayName(val name: String, val quality: String?) {

    companion object {
        /** [name] cleaned ([LiveNames]); the quality is read from [providerName], which a sync-time cleanup may have shortened. */
        fun of(name: String, providerName: String = name): ChannelDisplayName =
            ChannelDisplayName(LiveNames.read(name).name, qualityOf(providerName))

        fun qualityOf(providerName: String): String? = ChannelQuality.badge(LiveNames.read(providerName).qualityRank)
    }
}

/**
 * How every screen of a profile names its channels: a name the user typed exactly as typed, any other cleaned.
 * [categoryRanks] is what each provider category's name says about quality ([ChannelQuality]).
 */
class ChannelNames(private val renamed: Map<String, String> = emptyMap(), private val categoryRanks: Map<Long, Int> = emptyMap()) {

    fun of(channel: ChannelEntity): ChannelDisplayName = ChannelDisplayName(
        name = renamed[CustomizeKeys.channel(channel)] ?: LiveNames.read(channel.name).name,
        quality = ChannelQuality.badge(ChannelQuality.rank(channel, categoryRanks)),
    )
}

/** [channel] under the name the user gave it, still knowing the provider's; itself when there is none. */
fun SectionCustomizations.renamed(channel: ChannelEntity): ChannelEntity =
    itemNames[CustomizeKeys.channel(channel)]?.let { channel.copy(name = it, providerName = channel.matchName) } ?: channel
