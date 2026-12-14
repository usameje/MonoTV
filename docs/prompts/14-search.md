# Task 14 🎨: Search

## Prerequisites
Task `09` done. Approved mockup `docs/design/14-search.png`. Read `docs/ui-refactor-guide.md`. Restyle the existing search screen in place, keeping its ViewModel.

## Tasks
1. On-screen keyboard tuned for the remote (letters, digits, space, delete, clear) with Arabic and English layouts; also accept input from a connected keyboard or the phone remote app.
2. Results update as you type (debounced 300ms) and are grouped in rows: **Channels · Movies · Series · Programmes on now**.
3. Keep the existing SQLite FTS search (`unicode61`, `nameKey`). Check that Arabic titles match with and without diacritics; if not, add normalisation in the query layer (this is the only `core/` change allowed here).
4. Keep the existing per-profile recent searches, shown before typing, with a clear option.

## Verification
- First results appear in under 300ms on the Fire TV with a large library.
- Arabic and English queries both work.
- Screenshots in `docs/design/after/14-*.png`.
- When the last step of this task is done, tell the owner Task `14` is ready to be marked `✅ منجز` in `ROADMAP.md`.
