# Task 09 🎨: Navigation Shell & "New interface" Switch

## Prerequisites
Task `08` done. Approved mockup `docs/design/09-navigation.png`. Read `docs/ui-refactor-guide.md`.

## Tasks
1. **Switch:** add `useNewUi` to settings (DataStore, default `false`) and a "New interface" toggle in the current Settings screen. Switching restarts into the chosen UI cleanly.
2. **Shell:** when on, the app opens `MonoShell` (package `tv.own.owntv.features.shell.mono`) instead of `OwnTVShell`:
   - Top bar: `MonoLogo` on the left; `TabBar` with **For you · Live · Movies · Series · Library**; on the right a search icon, the profile avatar and a settings icon (the Google TV layout).
   - Content area below the tabs hosts the **existing** screens with their existing ViewModels. They are restyled later, one per task.
   - **Library** gathers the personal sections: Favourites, Continue watching / history, Recordings, Downloads and Files (simple rows or a grid of entries until they are restyled).
   - **Live** also offers Sports and Multiview as entries at the top of the tab. Customize lives in Settings.
   - Nothing the side dock reaches today may become unreachable: list every dock destination and where it now lives in your plan.
   - Reuse `ShellViewModel` and the shell's pending-request / playback handling; do not copy them.
3. **Navigation rules** from the guide: Up from the top row of a tab focuses the tab bar (Search, avatar and settings are reached by moving right along the top bar); Back closes overlays, then goes to the previous tab, then to For you; Back on For you asks before exiting.
4. **Profiles:** opening the avatar shows the existing profile picker, restyled with the new components.
5. Remember the last tab per profile.

## Verification
- With the switch off, the current dock shell works exactly as before. With it on, every feature the dock offered is still reachable.
- With it on: every tab reachable with the remote, focus restored when coming back to a tab, Back behaves as specified.
- Screenshots in `docs/design/after/09-*.png`.
- When the last step of this task is done, tell the owner Task `09` is ready to be marked `✅ منجز` in `ROADMAP.md`.
