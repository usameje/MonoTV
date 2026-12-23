package tv.own.owntv.core.epg

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.shareIn
import tv.own.owntv.core.database.entity.SourceEntity

/**
 * The guides left out because their playlist's "Use the provider's guide" is off
 * ([SourceEntity.useProviderGuide]).
 *
 * [hidden] holds the guide stores no read may show: `sourceId` in the guide tables. That is the playlist's own
 * id, the store of its archive schedule, and its feeds among the EPG sources, which are kept without a playlist
 * and so matched by address. A feed two playlists name is left out only when both are off, and a guide the user
 * added from elsewhere belongs to none, so it always stays. A playlist's own id is in the set exactly when it is
 * off, so [hidden] also tells whose provider may not be asked.
 *
 * Nothing is deleted: the rows stay stored, and turning the switch on shows them at once.
 */
class GuideSourceFilter(
    sources: Flow<List<SourceEntity>>,
    feeds: Flow<List<EpgSource>>,
    guideUrls: (SourceEntity) -> List<String>,
    scope: CoroutineScope,
) {
    private val stores: SharedFlow<Set<Long>> = combine(sources, feeds) { all, epg -> hiddenStores(all, epg, guideUrls) }
        .distinctUntilChanged()
        .shareIn(scope, SharingStarted.Lazily, replay = 1)

    /** The hidden guide stores, now and after each change. */
    val hidden: Flow<Set<Long>> get() = stores

    /** Each change after the first answer: what a page on screen reads its guide anew for. */
    val changes: Flow<Set<Long>> get() = stores.drop(1)

    /** The hidden guide stores right now; empty while every playlist uses its guide. */
    suspend fun hidden(): Set<Long> = stores.first()

    companion object {
        fun hiddenStores(sources: List<SourceEntity>, feeds: List<EpgSource>, guideUrls: (SourceEntity) -> List<String>): Set<Long> {
            val (on, off) = sources.partition { it.useProviderGuide }
            if (off.isEmpty()) return emptySet()
            val used = on.flatMapTo(HashSet()) { guideUrls(it).map(String::trim) }
            val left = off.flatMapTo(HashSet()) { guideUrls(it).map(String::trim) } - used
            return buildSet {
                off.forEach { add(it.id); add(ArchiveGuidePlan.storeId(it.id)) }
                feeds.forEach { if (it.url.trim() in left) add(it.id) }
            }
        }
    }
}
