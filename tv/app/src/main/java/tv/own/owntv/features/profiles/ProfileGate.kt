package tv.own.owntv.features.profiles

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.categorylock.PinAttempt
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.home.GateTitle
import tv.own.owntv.features.profiles.gate.GateActions
import tv.own.owntv.features.profiles.gate.GateBackdrop
import tv.own.owntv.features.profiles.gate.GateNewIntro
import tv.own.owntv.features.profiles.gate.GateProfileList
import tv.own.owntv.features.profiles.gate.GateTitleDetails
import tv.own.owntv.features.profiles.gate.GateTitlesViewModel
import tv.own.owntv.features.profiles.gate.rememberGateShow
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

private const val SCENE_MS = 400

/** What is open over the start screen. */
@Stable
internal class GateSheets {
    var pinFor by mutableStateOf<ProfileEntity?>(null)
    var editPinFor by mutableStateOf<ProfileEntity?>(null)
    var editing by mutableStateOf<ProfileEntity?>(null)
    val open: Boolean get() = pinFor != null || editPinFor != null || editing != null

    /** Opens a profile without a PIN at once; one with a PIN asks for it first. */
    fun choose(profile: ProfileEntity, enter: (ProfileEntity) -> Unit) {
        if (profile.pinHash != null) pinFor = profile else enter(profile)
    }
}

/**
 * The "Who's watching?" start screen. Shown when more than one profile exists, or the only one has a
 * PIN. Picking a profile makes it active (after its PIN, if it has one); [onEnter] records the selected
 * profile id and proceeds into the shell.
 */
@Composable
fun ProfileGate(onEnter: (Long) -> Unit, onAddProfile: () -> Unit, modifier: Modifier = Modifier) {
    val vm: ProfilesViewModel = koinViewModel()
    val session: ProfileGateSessionViewModel = koinViewModel()
    val titlesVm: GateTitlesViewModel = koinViewModel()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val lastUsed by vm.activeProfileId.collectAsStateWithLifecycle()
    val titles by titlesVm.titles.collectAsStateWithLifecycle()
    val sheets = remember { GateSheets() }
    val scope = rememberCoroutineScope()
    val refocus = remember { FocusRequester() }
    LaunchedEffect(profiles.map { it.id to it.isKids }) { titlesVm.load() }

    var entering by remember { mutableStateOf(false) }
    fun enter(profile: ProfileEntity) {
        if (entering) return
        entering = true
        vm.switchTo(profile) { onEnter(profile.id) }
    }
    val actions = GateActions(
        onOpen = { sheets.choose(it, ::enter) },
        // Nobody is let in yet, so the profile used last asks for its PIN like the others.
        onEdit = { profile -> scope.launch { if (vm.changeNeedsPin(profile, activeId = -1L)) sheets.editPinFor = profile else sheets.editing = profile } },
        onAdd = onAddProfile,
    )
    // Back takes the wish for a title back before it leaves the screen.
    BackHandler(enabled = session.wantedTitle != null) { session.forgetWantedTitle() }
    // The profile used last is known before this screen comes up; it takes the focus.
    if (profiles.isNotEmpty() && lastUsed >= 0) {
        GateScene(
            profiles = profiles,
            lastUsedId = lastUsed,
            titles = titles,
            wanted = session.wantedTitle,
            sheetOpen = sheets.open,
            actions = actions,
            onWant = session::wantTitle,
            refocus = refocus,
            modifier = modifier,
        )
    }
    GateSheetsHost(sheets, vm::enterWithPin, vm::verifyProtected, ::enter) { profile ->
        ProfileEditPanel(vm, profile, onClosed = { sheets.editing = null })
    }
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(sheets.open) {
        if (sheets.open) wasOpen = true
        else if (wasOpen) { wasOpen = false; runCatching { refocus.requestFocus() } }
    }
}

/** The list at the start side over the changing picture, or over the word about a new profile. */
@Composable
internal fun GateScene(
    profiles: List<ProfileEntity>,
    lastUsedId: Long?,
    titles: List<GateTitle>,
    wanted: GateTitle?,
    sheetOpen: Boolean,
    actions: GateActions,
    onWant: (GateTitle) -> Unit,
    refocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    var newFocused by remember { mutableStateOf(false) }
    var moreFocused by remember { mutableStateOf(false) }
    val moreFocus = remember { FocusRequester() }
    val show = rememberGateShow(titles, hold = newFocused || moreFocused || sheetOpen || wanted != null)
    val title = show.title
    val fade = ownTvTween<Float>(SCENE_MS)
    Box(modifier.fillMaxSize().background(MonoThemeTokens.colors.background)) {
        GateBackdrop(show)
        AnimatedVisibility(newFocused, enter = fadeIn(fade), exit = fadeOut(fade)) { GateNewIntro() }
        GateProfileList(
            profiles = profiles,
            lastUsedId = lastUsedId,
            heading = stringResource(if (wanted != null) R.string.profiles_gate_pick_for_title else R.string.profiles_gate_title),
            actions = actions,
            onNewFocused = { newFocused = it },
            toEnd = moreFocus.takeIf { title != null },
            refocus = refocus,
            modifier = Modifier.align(Alignment.CenterStart),
        )
        if (title != null && !newFocused) {
            GateTitleDetails(
                title = title,
                buttonFocus = moreFocus,
                backFocus = refocus,
                onFocused = { moreFocused = it },
                onMore = {
                    onWant(title)
                    refocus.requestFocus()
                },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = spacing.tvSafeHorizontal, bottom = spacing.tvSafeVertical),
            )
        }
    }
}

@Composable
internal fun GateSheetsHost(
    sheets: GateSheets,
    verifyEnter: (ProfileEntity, String) -> PinAttempt,
    verifyEdit: suspend (ProfileEntity, String) -> PinAttempt,
    onEnter: (ProfileEntity) -> Unit,
    editor: @Composable (ProfileEntity) -> Unit,
) {
    sheets.pinFor?.let { profile ->
        ProtectedProfilePinDialog(
            profileName = profile.name,
            title = stringResource(R.string.settings_customize_enter_pin),
            body = stringResource(R.string.content_pin_unlocks, profile.name),
            wrongText = stringResource(R.string.profiles_wrong_pin),
            verify = { pin -> verifyEnter(profile, pin) },
            onUnlocked = { onEnter(profile) },
            onDismiss = { sheets.pinFor = null },
        )
    }
    sheets.editPinFor?.let { profile ->
        ProtectedProfilePinDialog(
            profileName = profile.name,
            body = stringResource(R.string.profiles_protected_edit),
            verify = { pin -> verifyEdit(profile, pin) },
            onUnlocked = { sheets.editPinFor = null; sheets.editing = profile },
            onDismiss = { sheets.editPinFor = null },
        )
    }
    sheets.editing?.let { profile -> editor(profile) }
}
