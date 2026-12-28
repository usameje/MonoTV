package tv.own.owntv.features.library

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.core.ui.findActivity

/**
 * Asks for access to the device's files. Up to Android 10 that is Android's own question, and its page in the system
 * settings once Android does not ask any more; from Android 11 it is always that page. [onAnswer] follows the question;
 * coming back from the page is the caller's resume.
 */
@Composable
internal fun rememberStorageAccessRequest(onAnswer: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        val activity = context.findActivity()
        val read = Manifest.permission.READ_EXTERNAL_STORAGE
        // No answer at all means the question was interrupted. Refused without a reason to explain: Android won't ask again.
        val refusedForGood = answers[read] == false && activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(activity, read)
        if (refusedForGood) StorageAccess.openStoragePermissionSettings(context) else onAnswer()
    }
    return {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) StorageAccess.openStoragePermissionSettings(context)
        // One question for both: writing is what deleting a file needs.
        else question.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
    }
}
