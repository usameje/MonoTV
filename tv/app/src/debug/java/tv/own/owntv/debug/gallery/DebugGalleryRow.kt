package tv.own.owntv.debug.gallery

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import tv.own.owntv.features.settings.StageSettingRow
import tv.own.owntv.ui.components.OwnTVIcon

/** Developer › Component gallery. */
@Composable
fun DebugGalleryRow() {
    val context = LocalContext.current
    StageSettingRow(
        icon = OwnTVIcon.GEAR,
        title = "Component gallery",
        desc = "The new design's cards and rows with sample titles, in every theme.",
        value = null,
        onClick = { context.startActivity(Intent(context, GalleryActivity::class.java)) },
    )
}
