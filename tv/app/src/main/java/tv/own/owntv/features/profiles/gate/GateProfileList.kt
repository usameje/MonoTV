package tv.own.owntv.features.profiles.gate

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** What the keys on the start screen's list do. */
internal class GateActions(
    val onOpen: (ProfileEntity) -> Unit,
    val onEdit: (ProfileEntity) -> Unit,
    val onAdd: () -> Unit,
)

/** Stands for "New" where a profile's id is expected. */
private const val NEW_ENTRY = -1L

/**
 * The profiles of the start screen, one below the other at the start side, "New" last. The focus starts
 * on the profile used last ([lastUsedId]), else on the first. [refocus] brings it back to the entry that
 * had it; [toEnd] is where the key towards the end side goes from a profile, null keeps it.
 */
@Composable
internal fun GateProfileList(
    profiles: List<ProfileEntity>,
    lastUsedId: Long?,
    heading: String,
    actions: GateActions,
    onNewFocused: (Boolean) -> Unit,
    toEnd: FocusRequester?,
    refocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    val listState = rememberLazyListState()
    var focusedId by remember { mutableLongStateOf(startProfile(profiles, lastUsedId)) }
    LaunchedEffect(Unit) {
        val at = profiles.indexOfFirst { it.id == focusedId }
        if (at > 0) listState.scrollToItem(at)
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.key == focusedId } }.first { it }
        // The item is measured now; its focus target is there with the next frame.
        withFrameNanos { }
        runCatching { refocus.requestFocus() }
    }
    fun Modifier.returnsHere(id: Long) = if (id == focusedId) focusRequester(refocus) else this
    Column(
        modifier.fillMaxHeight().padding(vertical = spacing.tvSafeVertical).padding(start = spacing.tvSafeHorizontal),
        verticalArrangement = Arrangement.Center,
    ) {
        MonoText(
            text = heading,
            style = MonoThemeTokens.typography.title,
            color = MonoThemeTokens.colors.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = GATE_NAME_START).width(GATE_NAME_WIDTH),
        )
        LazyColumn(state = listState, contentPadding = PaddingValues(vertical = 12.dp), modifier = Modifier.weight(1f, fill = false)) {
            itemsIndexed(profiles, key = { _, it -> it.id }, contentType = { _, _ -> "profile" }) { _, profile ->
                GateProfileRow(
                    profile = profile,
                    actions = actions,
                    onFocused = { focusedId = profile.id },
                    toEnd = toEnd,
                    bodyModifier = Modifier.returnsHere(profile.id),
                )
            }
            item(key = NEW_ENTRY, contentType = "new") {
                GateNewRow(
                    onClick = actions.onAdd,
                    onFocus = { focused ->
                        if (focused) focusedId = NEW_ENTRY
                        onNewFocused(focused)
                    },
                    modifier = Modifier.returnsHere(NEW_ENTRY),
                )
            }
        }
    }
}

/** The profile the focus starts on. */
internal fun startProfile(profiles: List<ProfileEntity>, lastUsedId: Long?): Long =
    (profiles.firstOrNull { it.id == lastUsedId } ?: profiles.firstOrNull())?.id ?: NEW_ENTRY
