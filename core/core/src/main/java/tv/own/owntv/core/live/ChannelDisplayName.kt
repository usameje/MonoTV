package tv.own.owntv.core.live

import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName

/**
 * A channel's name as a screen shows it, the provider's [label] that stood in front of it ([LiveLabels]), and under which key its measured quality is found ([ChannelQuality.badge];
 * null = never measured). Only for showing: what is stored, searched and matched with a guide stays the provider's.
 */
data class ChannelDisplayName(val name: String, val qualityKey: String? = null, val label: String? = null) {

    companion object {
        /** [name] cleaned ([LiveNames]), without its label. */
        fun of(name: String, qualityKey: String? = null, labels: Set<String> = LiveLabels.words.value): ChannelDisplayName {
            val clean = LiveNames.read(name)
            val (label, bare) = LiveLabels.split(clean, labels) ?: return ChannelDisplayName(clean.name, qualityKey)
            return ChannelDisplayName(bare, qualityKey, label)
        }
    }
}

/**
 * How every screen of a profile names its channels: a name the user typed exactly as typed, any other cleaned and with
 * its label apart. A label in [unsaid] is taken off and not shown.
 */
class ChannelNames(
    private val renamed: Map<String, String> = emptyMap(),
    private val labels: Set<String> = emptySet(),
    private val unsaid: Set<String> = emptySet(),
) {
    fun of(channel: ChannelEntity): ChannelDisplayName {
        val quality = ChannelQuality.keyOf(channel)
        renamed[CustomizeKeys.channel(channel)]?.let { return ChannelDisplayName(it, quality) }
        val shown = ChannelDisplayName.of(channel.name, quality, labels)
        return if (shown.label in unsaid) shown.copy(label = null) else shown
    }

    /** The names inside the category [title]: a label it already says is not repeated on every channel. */
    fun inside(title: CategoryLabel?): ChannelNames {
        val said = labels.filterTo(HashSet()) { label -> listOfNotNull(title?.name, title?.detail).any { LiveLabels.says(it, label) } }
        return if (said == unsaid) this else ChannelNames(renamed, labels, said)
    }
}

/** [channel] under the name the user gave it, still knowing the provider's; itself when there is none. */
fun SectionCustomizations.renamed(channel: ChannelEntity): ChannelEntity =
    itemNames[CustomizeKeys.channel(channel)]?.let { channel.copy(name = it, providerName = channel.matchName) } ?: channel
