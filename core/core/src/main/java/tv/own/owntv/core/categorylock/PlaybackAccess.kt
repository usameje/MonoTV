package tv.own.owntv.core.categorylock

import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ProfileDao

/** Whether something may play for a profile now, and if not, why. */
enum class PlaybackAccess {
    ALLOWED,

    /** Its category is behind the PIN and this session has not opened it. */
    LOCKED,

    /** Its category is not for this (kids) profile, or there is no such profile. */
    NOT_FOR_PROFILE,
}

/** The rule itself: the profile is asked first, so a kids profile never learns that a lock exists. */
suspend fun playbackAccess(allowedForProfile: suspend () -> Boolean, sealed: suspend () -> Boolean): PlaybackAccess = when {
    !allowedForProfile() -> PlaybackAccess.NOT_FOR_PROFILE
    sealed() -> PlaybackAccess.LOCKED
    else -> PlaybackAccess.ALLOWED
}

/**
 * Whether [profileId] may play from [categoryId] now, read fresh: a list on screen may be older than the
 * last lock. Ask before changing any state or starting a stream.
 */
suspend fun CustomizationStore.playbackAccess(
    profileId: Long,
    categoryId: Long?,
    profileDao: ProfileDao,
    categoryDao: CategoryDao,
): PlaybackAccess = playbackAccess(
    allowedForProfile = { AdultCategoryClassifier.allows(profileId, categoryId, profileDao, categoryDao) },
    sealed = { sealsCategory(profileId, categoryId) },
)

/** The first of [candidates] that is not in a sealed category: what a screen may show or preview after a relock. */
fun <T : Any> firstUnsealed(candidates: List<T?>, sealedCategoryIds: Set<Long>, categoryOf: (T) -> Long?): T? =
    candidates.firstOrNull { it != null && categoryOf(it)?.let(sealedCategoryIds::contains) != true }
