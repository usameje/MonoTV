package tv.own.owntv.features.library

import android.Manifest
import android.app.Application
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tv.own.owntv.R
import tv.own.owntv.core.download.DownloadServer
import tv.own.owntv.core.download.DownloadServerProfileStore
import tv.own.owntv.core.files.FileSort
import tv.own.owntv.core.files.RemoteFiles
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** Files without the storage permission: it says so, its button asks, and the files stand there right after. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class StorageAccessTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val disk = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var asked = emptyList<String>()
    private var answer: Map<String, Boolean> = emptyMap()

    /** Android's question, answered with [answer]. */
    private val question = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            @Suppress("UNCHECKED_CAST")
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                asked = (input as Array<String>).toList()
                dispatchResult(requestCode, answer as O)
            }
        }
    }

    private fun place(locked: Boolean) = DevicePlace(disk.root, "This device", DevicePlaceKind.DRIVE, locked)

    private fun show(onAnswer: (FilesBrowser) -> Unit): FilesBrowser {
        val settings = SettingsRepository(app, LocaleStore.from(app))
        val remote = RemoteFiles(DownloadServer(OkHttpClient(), DownloadServerProfileStore(app)))
        val browser = FilesBrowser(settings, remote, FilesSpot(), CoroutineScope(Dispatchers.Main))
        browser.sort = FileSort.NAME to false
        browser.places = LibraryPlaces(listOf(place(locked = true)))
        lateinit var input: InputModeManager
        rule.setContent {
            input = LocalInputModeManager.current
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides question) {
                MonoTheme(MonoFormFactor.TV) {
                    LaunchedEffect(Unit) { browser.followSaved() }
                    LaunchedEffect(browser.request) { browser.request?.let { browser.load(it) } }
                    val allow = rememberStorageAccessRequest { onAnswer(browser) }
                    FolderPane(browser, LibraryPageHost(null, {}, {}, {}, {}), {}, allow, FocusDirection.Left, Modifier.fillMaxSize()) { file, _, focus ->
                        Box(focus.testTag(file.name).height(64.dp).clickable {})
                    }
                }
            }
        }
        rule.waitUntil(5_000) { browser.shown != null }
        rule.runOnIdle { input.requestInputMode(InputMode.Keyboard) }
        rule.runOnIdle { browser.retryButton.requestFocus() }
        return browser
    }

    private fun press() {
        rule.onNodeWithText(app.getString(R.string.library_files_allow), substring = true).performClick()
        rule.waitForIdle()
    }

    @Test
    fun `it says what is missing, asks, and the focus goes to the files that come`() {
        File(disk.root, "film.mkv").writeText("x")
        answer = mapOf(Manifest.permission.READ_EXTERNAL_STORAGE to true, Manifest.permission.WRITE_EXTERNAL_STORAGE to true)
        val browser = show { it.places = LibraryPlaces(listOf(place(locked = false))) }
        rule.onNodeWithText(app.getString(R.string.library_files_hidden), substring = true).assertExists()
        rule.onNodeWithText(app.getString(R.string.library_files_hidden_help), substring = true).assertExists()
        rule.onNodeWithTag("film.mkv").assertDoesNotExist()
        press()
        assertTrue(Manifest.permission.READ_EXTERNAL_STORAGE in asked)
        assertNull(shadowOf(app).nextStartedActivity)
        rule.waitUntil(5_000) { browser.shown?.locked == false }
        rule.waitForIdle()
        rule.onNodeWithTag("film.mkv").assertIsFocused()
    }

    @Test
    fun `when Android does not ask any more, its page opens`() {
        answer = mapOf(Manifest.permission.READ_EXTERNAL_STORAGE to false, Manifest.permission.WRITE_EXTERNAL_STORAGE to false)
        var answered = false
        show { answered = true }
        press()
        assertFalse(answered)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, shadowOf(rule.activity).nextStartedActivity?.action)
    }

    @Test
    fun `without the permission this device stays in the list, locked, and a USB drive does not`() {
        val roots = listOf(
            StorageAccess.StorageRoot(StorageAccess.RootKind.INTERNAL, File("/main")) to "This device",
            StorageAccess.StorageRoot(StorageAccess.RootKind.REMOVABLE, File("/usb")) to "USB",
            StorageAccess.StorageRoot(StorageAccess.RootKind.APP, File("/main/app")) to "App files",
        )
        assertEquals(listOf("This device" to true, "App files" to false), drivePlaces(roots, access = false).map { it.name to it.locked })
        assertEquals(listOf("This device", "USB", "App files"), drivePlaces(roots, access = true).filterNot { it.locked }.map { it.name })
    }
}
