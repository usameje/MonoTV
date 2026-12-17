package tv.own.owntv.mobile.debug

import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext
import tv.own.owntv.core.catalog.CatalogSampleExport
import tv.own.owntv.core.database.OwnTVDatabase

/**
 * Debug builds only: this file lives in the debug source set, so a release build neither compiles it nor
 * lists it in its manifest. Writes norm-sample.txt (400 random raw names with their category names, and
 * counts of rows with a year / TMDB id / no year, read from this app's own database; no source address,
 * login or stream URL) into the app's external files folder, then finishes. See
 * docs/normalization-plan.md, section 7.
 */
class SampleExportActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            val message = runCatching {
                withContext(Dispatchers.IO) {
                    val db = GlobalContext.get().get<OwnTVDatabase>()
                    val dir = getExternalFilesDir(null) ?: filesDir
                    CatalogSampleExport.writeTo(dir, db.movieDao(), db.seriesDao()).absolutePath
                }
            }.getOrElse {
                Log.w(TAG, "sample export failed", it)
                "failed: ${it.message}"
            }
            Log.i(TAG, message)
            Toast.makeText(this@SampleExportActivity, message, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private companion object {
        const val TAG = "SampleExport"
    }
}
