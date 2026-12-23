package tv.own.owntv.core.ui

import android.content.Context
import android.widget.Toast

/**
 * A short message from code that has no screen (the player, a recording, an external player). It goes to
 * the app's own toast while [sink] takes it, else to the system one. Call it on the main thread.
 */
object UserNotice {
    fun interface Sink {
        /** Shows [message] and returns what takes it away again; null when no screen of the app can show it. */
        fun show(message: String): (() -> Unit)?
    }

    @Volatile
    var sink: Sink? = null

    /** Shows [message]; the returned call takes it away early. */
    fun show(context: Context, message: String): () -> Unit {
        sink?.show(message)?.let { return it }
        val toast = Toast.makeText(context, message, Toast.LENGTH_LONG)
        toast.show()
        return toast::cancel
    }
}
