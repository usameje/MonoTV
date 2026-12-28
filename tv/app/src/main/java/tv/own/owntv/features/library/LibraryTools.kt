package tv.own.owntv.features.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import tv.own.owntv.ui.components.OwnTVIcon

/** The one pill a Library page may add at the far end of the pills, and the words before it. */
internal class LibraryTool(val label: String, val icon: OwnTVIcon, val note: String?, val onClick: () -> Unit)

/** What the page on show put at the end of Library's pills. The pills read it, the page writes it. */
@Stable
internal class LibraryTools {
    var tool by mutableStateOf<LibraryTool?>(null)
        private set
    private var owner: Any? = null

    fun put(by: Any, tool: LibraryTool?) {
        owner = by
        this.tool = tool
    }

    /** [by] left the screen. What another page has already put there stays. */
    fun clear(by: Any) {
        if (owner !== by) return
        owner = null
        tool = null
    }
}

/** Shows the page's tool while the page is on screen; a null [label] shows none. */
@Composable
internal fun LibraryToolEffect(tools: LibraryTools, label: String?, icon: OwnTVIcon, note: String? = null, onClick: () -> Unit) {
    val click by rememberUpdatedState(onClick)
    val owner = remember { Any() }
    val tool = remember(label, icon, note) { label?.let { LibraryTool(it, icon, note) { click() } } }
    SideEffect { if (tools.tool !== tool) tools.put(owner, tool) }
    DisposableEffect(tools) { onDispose { tools.clear(owner) } }
}
