package tv.own.owntv.core.download

import java.io.File
import java.lang.reflect.Proxy
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import tv.own.owntv.core.database.dao.ProgressDao
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.metadata.TestContext
import tv.own.owntv.core.metadata.emptySharedPreferences
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository

/** A stored "Resume playback: Never" counts on mobile, which has the setting, and not on TV, which has not. */
class DownloadPlaybackTest {
    private lateinit var dir: File
    private lateinit var settings: SettingsRepository

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("download-playback").toFile()
        settings = SettingsRepository(TestContext(dir), LocaleStore(emptySharedPreferences(), null))
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private val progress = Proxy.newProxyInstance(
        ProgressDao::class.java.classLoader, arrayOf(ProgressDao::class.java),
    ) { _, method, _ ->
        if (method.name == "get") {
            PlaybackProgressEntity(
                profileId = 1, mediaType = MediaType.MOVIE, itemId = 7,
                positionMs = 600_000, durationMs = 6_000_000, updatedAt = 1,
            )
        } else {
            null
        }
    } as ProgressDao

    private suspend fun start(useResumeSetting: Boolean) =
        DownloadPlayback(progress, settings).startPosition(1, MediaType.MOVIE, 7, useResumeSetting)

    @Test
    fun aStoredNeverHasNoEffectOnTv() = runTest {
        settings.setResumeMode(SettingsRepository.ResumeMode.NEVER)

        assertEquals(600_000L, start(useResumeSetting = false))
    }

    @Test
    fun aStoredNeverStartsAtTheTopOnMobile() = runTest {
        settings.setResumeMode(SettingsRepository.ResumeMode.NEVER)

        assertEquals(0L, start(useResumeSetting = true))
    }

    @Test
    fun askAndAlwaysResumeOnBoth() = runTest {
        for (mode in listOf(SettingsRepository.ResumeMode.ASK, SettingsRepository.ResumeMode.AUTO)) {
            settings.setResumeMode(mode)
            assertEquals(600_000L, start(useResumeSetting = true))
            assertEquals(600_000L, start(useResumeSetting = false))
        }
    }
}
