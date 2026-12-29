# TV settings: from 114 rows to 31

Approved by the owner on 2026-12-23. The count of 114 is from before the old interface was removed, so part of it is already gone (`docs/old-ui-removal.md`, section G). There is no separate task: each part goes in with the rewrite of its page.

**Rule for any setting:** it stays only if people really differ on it and the app cannot know the answer, or if it solves a device or provider problem the app cannot detect. Everything else gets a fixed, good value. A choice about one channel, film or playlist lives with that channel, film or playlist.

## The list

| # | Section | Row | Holds |
| :-: | :-- | :-- | :-- |
| 1 | Profile | Profiles | name, picture, PIN, kids mode, keep history, allow downloads |
| 2 | Profile | Settings lock | one PIN for settings and for changes made with Hold OK |
| 3 | Playlists and guide | Playlists | each playlist and its own page |
| 4 | Playlists and guide | Guide sources | add an address, correct the guide's time |
| 5 | Playlists and guide | Categories and hidden | new category, rename, order, hide, show again, what happens to the provider's new categories |
| 6 | Look | Theme | the six themes |
| 7 | Look | Display size | one control instead of three |
| 8 | Look | Clock | 12H or 24H (the weather is removed) |
| 9 | Watching | Next episode automatically | on / off |
| 10 | Watching | Skip intro and credits | off / button / automatic |
| 11 | Watching | Channel preview | off / muted / with sound |
| 12 | Watching | Pause and rewind live TV | off, or the length |
| 13 | Watching | Audio language | preferred language |
| 14 | Watching | Subtitle language | preferred language |
| 15 | Watching | Subtitle style | like the TV, or own: size, colour, place, background |
| 16 | Watching | Reminders | what happens, and how many minutes before |
| 17 | App | Language | app language, and language of film information |
| 18 | App | On start | what opens, and whether the app opens with the TV |
| 19 | App | Visible tabs | Sports, Downloads and others |
| 20 | App | Sports | the Sports page (its about 18 options get their own small study) |
| 21 | App | OpenSubtitles account | sign in |
| 22 | Fix problems | Motion is not smooth | match the screen's frame rate, one switch |
| 23 | Fix problems | HDR colours look pale | prefer SDR |
| 24 | Fix problems | Maximum quality | for slow internet |
| 25 | Fix problems | Surround sound | automatic / stereo / surround |
| 26 | Fix problems | Sound is late | audio delay per output device |
| 27 | Fix problems | External player | off / live / films / series |
| 28 | Fix problems | Proxy and DNS | for restricted networks |
| 29 | Fix problems | Clear saved player choices | one button instead of five |
| 30 | Fix problems | Error log | with detailed logging |
| 31 | Fix problems | Own TMDB key | optional |

The person icon in the bar opens this page directly; there is no page in front of it. The profile stands over the menu, and OK on it goes to the profiles.

Not counted in the 31, from the old More page: the playlist on show (Playlists and guide, only with more than one), Backup and Local sync (App, "Keep it safe"). While Settings is locked, the menu shows a row for the PIN and only the rows that never asked for it: switch profile, choose its picture, the playlist on show, About, error log.

Version and updates move to About, on the Profile page. Search in settings stays and also finds a row by its old or technical name. Until something is typed, it shows four short tips for the remote.

A short word about a row (Default, Off, Error) is a badge at the end of its row, not part of the line under it; a working service shows only a check. The proxy's fields and its test can be used while the proxy is off. In the error log OK opens an entry: first a plain sentence, then the technical lines, left to right in every language.

## Service check

Agreed on 2026-12-23, after the list of 31. It sits at the top of the "Fix problems" page and is not one of the 31 rows.

- **Checks:** internet, each playlist (server, account, expiry), TV guide, TMDB, trailers, subtitles, TheIntroDB, storage.
- **Green:** works. **Red:** a problem in plain words, with a button that fixes it. **Grey:** not set up. A word always stands beside the colour.
- "Other services" opens a page with every service that was checked: its result as a badge, the reason under a problem, and what to do beside it. OK there does the same repair as on "Fix problems".
- If the provider is at fault, it says so and shows no fix button.
- It runs only when the page is opened or on "Check", never in the background, and never opens a stream.

## What happens to the rest

- **Removed:** accent colour, focus highlight, glass and background picture, ambient glow, custom font, remote shortcuts, player button mapping, browsing and list options, Home screen options, long-press menu options, catch-up player, "OK previews first", own TheIntroDB key.
- **Fixed value:** guide kept 7 days, TMDB first with the provider filling gaps, picture fills the screen without cropping, volume 100%, channel numbers shown, seek 10 seconds for films and 30 for live, mini-player and picture-in-picture on, recording starts 1 minute early and ends 3 late.
- **Automatic:** animations (lighter on weak devices or when the system turns them off), IMDb refresh, buffers, timeouts and reconnects, number of Multiview tiles, update check.
- **Moved:** catch-up time correction and "this playlist stutters" (replaces latency, pre-buffer and give-up options) to the playlist's page; night mode and volume levelling to the player's audio panel.
- **Removed after a 4K and a DTS film had played on the TV:** engine choice (general and per playlist), hardware decoding, software above 1080p, tunnelled playback, FFmpeg audio, passthrough. The TV always uses the defaults, whatever is stored; the choice made in the player for one film or channel stays.

## Hold-OK panels

At most five rows on the first page and at most five under "More options", which disappears when it is not needed.

| Panel | First page | More options |
| :-- | :-- | :-- |
| Channel | watch, favourite, programme details, record | go back in time, move, rename, fix guide, hide |
| Film | details, favourite, watched, trailer | download, move, fix information, hide |
| Series | details, favourite, trailer | download all episodes, move, fix information, hide |
| Episode | from the start, watched, mark up to here, details, download | — |
| Category | move, hide, lock | — |

After hiding something, a short message says where to show it again.

## Traps

- **A stored value of a removed row must be ignored on TV**, also after a backup is restored or a local sync. Otherwise the user is stuck with a value they cannot change. `RemovedOldInterfaceSettingsTest` shows the pattern.
- Mobile reads the same keys. Remove the row on TV only; the key stays in `core/`.
- Before removing: check that Display size alone makes text large enough, and that the focus frame is clear in all six themes.

## Inner pages (28 December 2026)
Every page opened from Settings uses one frame, `SettingsInnerPage` in `features/settings/page/SettingsInner.kt`: the menu stays, the rows stand in group cards with the value under the name, the explanation is at the end side and the hints at the bottom. Back returns to the row the page was opened from.

- A row with several actions opens them on their own page on OK. A move keeps the page open.
- A row with a few values opens a list in the same way, no copies of a switch.
- About is an entry of the side menu. The developer page and the component gallery are removed.
- Slow audio and subtitle language lists: the names are made once, in core.
- Questions such as "Delete?" stay in the app's shared window in the middle, as everywhere else.
- **What opens from Settings is a full page, like the language list** (Usame, 29 December 2026): plain theme background, title and rows at the start side, icon and explanation at the end side (`LocalSettledPanel`). A plain choice applies at once and has no Cancel (Back closes it). The next step takes the page's place, Back goes one step back and the focus returns to its row. Panels outside Settings keep their own look.
- **One rhythm:** `MonoListRhythm` holds the distances of all these lists. A row is as high with the focus as without it. The menu, the title and the explanation start on one height, on the settings page and on every page that opens from it.
- The colours page wears the colours of the focused row and shows a small home page in them; only OK keeps them.
- A centred `MonoWindow` is only for a short question (the focus on the safe answer), a running progress and a QR code. The colour picker and the bulk rename are wide centred windows. A long form is a page.
- A long list (languages, channels, time zones) is `SettingsLongList`, like the channel list of the player, with search as its first row.
- A main button is never out of reach: with something missing it says what, and OK goes to that field.
- A badge stands at the end of its row. Facts in the explanation column stand one under the other: icon, name, value.
