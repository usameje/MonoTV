# Live page rewrite, channel-first: plan

Branch `feature/live-rewrite`, from `6cc8016`. **Approved on 2026-12-22 with the owner's changes, which are worked in below.** **Merged into main (PR #9) and tested by the owner on the TV, 2026-12-23.** Built: stages 1 to 4, 6 part 1, 7 and 8. Not built: what is left of stage 5 and stage 6 part 2 (section 9, "What is left"). All names in the examples are invented. Findings come from reading the code; nothing was run or measured for this plan. Sizes are estimates.

Words used here: **list** = one category, Favourites, Recently watched or All channels, **content** = Home, the card grid or search results under the pills, **heading** = a separator entry shown as a section title.

---

## 1. What stays, is rewritten, is deleted

### Stays (used, not rewritten)

| What | Note |
| :-- | :-- |
| `LiveViewModel` (2,564 lines) | Tuning, preview, catch-up, zap list, paging queries. Only small edits: ask the gate, reset on a profile switch, skip headings. It must end no longer than it is today |
| `EpgViewModel` (1,262) | Row reading, reminders, recordings, EPG match. Not grown |
| Core: `LiveEpgReader`, `GuideReader`, `ProviderTags`, `ChannelNameCleanup`, `ChannelFacets`, `ChannelVersions`, `LiveQueries` | Reused. `ChannelVersions` is not needed by the page itself |
| `LiveCategoryMemory`, `HiddenSelectionReconciler`, `LiveZapList` | As they are |
| `MonoSidePanelHost`, `MonoTextInputPanel`, `MonoToast`, `FocusableCard`, `ContentRow`, `MonoProgressBar`, `MonoTechBadge`, `EmptyState`, `restoreFocusWhenPlaced`, `gridFit` | The page is built from these |
| `MonoLivePrimitives` | Settings and More use parts of it. Live stops using it |
| `features/multiview/*` | Only the gate check and the reset are added |
| Old UI (`LiveScreen`, `LiveStage`, `EpgScreen`, `GuideStage`, …) | Not touched; deleted by Task 16 |

### Rewritten or new

| Area | Files (new unless marked) | Lines |
| :-- | :-- | --: |
| Core rules, pure and tested | `ChannelHeadings`, `ChannelDisplayName`, `CategoryLabels`, `GuidePlausibility`, `PlaybackGate` | ~600 |
| Page state (tv) | `LivePageKey`, `LivePageViewModel`, `LiveGridItems`, `LiveNowInfo`, `LiveHomeRows`, `LiveSearch`, `LiveFocusMemory`, `LiveGridSteps`, `LivePreviewPolicy` | ~1,100 |
| Page UI (tv) | `MonoLiveScreen` (rewritten), `LiveHero`, `LivePillRow`, `LivePills`, `LiveHomeContent`, `LiveChannelGrid`, `LiveChannelCard`, `LiveStates` | ~1,500 |
| Panels | `LiveChannelPanel`, `LiveMorePanels`, `LiveCategoryPanel`, `LiveGuidePanels` (match, review, offset, day, sort) | ~1,000 |
| Guide (built, stage 6 part 1) | `LiveGuidePane`, `LiveGuideEffects`, `LiveGuideMetrics`, `LiveCategoryList`, `NoGuideRow`, `Timetable…` (`ViewModel`, `Loader`, `Time`, `Cells`, `Steps`, `Focus`, `RowView`, `Strip`, `Ruler`); core: `LiveRowDao`, `LiveGuideGroups` | ~2,000 |
| Day sheet | `LiveDaySheet` | ~350 |

Every file stays at or under 600 lines and every function at or under 60. The grid maths in `MonoLiveHost.kt` (window, cursor step, px per minute) and its tests move to the timetable unchanged.

`ChannelCard` (72 lines, used by For you) always reserves the programme line and the bar, so a card without a guide looks unfinished. It gets a second, guide-free layout; For you keeps today's look.

### Deleted at the end of this task (last stage only)

The current `features/live/mono/` files that the new ones replace: 10 files, 3,140 lines (`MonoLiveScreen` 587, `MonoLiveStripCanvas` 430, `MonoLiveEpgGrid` 399, `MonoLiveDialogs` 379, `MonoLiveMenus` 366, `MonoLiveCategoryRail` 328, `MonoLiveEpgRow` 309, `MonoLiveHost` 138, `MonoLivePreviewHero` 112, `MonoLiveDayActions` 92). `monoCategoryLabel` is also used by the player's `CategoryBrowserOverlay`, so it is replaced there first.

---

## 2. Screen structure

**Changed by the owner on 2026-12-22 (decisions 18–20):** no list at the start side, no hero buttons. One fixed layout; nothing moves with focus, only the tabs fade. The preview is one surface behind it, so it never restarts.

At 100% zoom (since 2026-12-23 the size 90% was before) the page is about 1185 x 667 dp: the cards use the whole width, 6 per row (`gridFit`, 112 dp tall). The pills begin at 35% of the height in both views, and two whole rows of cards show under them (`LivePageMeasures.kt`).

### A category (LTR; mirrored in Arabic)

```
┌──────────────────────────────────────────────────────────────┐
│ mono▸tv   For you  [Live]  Movies  Series  Sports  Library  🔍 │
│                                                              │
│  (logo) North News  [HD]                 ← live preview,     │
│  Evening Report · 25 min left               full-bleed       │
│  ▓▓▓▓▓▓░░░░                                                  │
│ [⌂ Home] [☰ Sports 84 ⌄] [♥ Fav.] [↺ Recent]    [Guide] [🔍] │
│ ── North Sports ──────────────────────────────────────────── │
│ ┏━━━━━━━┓ ┌───────┐ ┌───────┐ ┌───────┐ ┌───────┐ ┌───────┐ │
│ ┃ (logo)┃ │ (logo)│ │ (logo)│ │ North │ │ (logo)│ │ (logo)│ │
│ ┃ North1┃ │North 2│ │North 3│ │   4   │ │North 5│ │North 6│ │
│ ┗━━━━━━━┛ └───────┘ └───────┘ └───────┘ └───────┘ └───────┘ │
│ ┌───────┐ ┌───────┐ ┌───────┐ …                              │
└──────────────────────────────────────────────────────────────┘
```

The category pill opens the category picker, the same side panel as in Movies and Series. **Home is the first pill**, before the category pill, with its rows in the cards' place. It belongs to neither view: hero, preview, pills and hint bar stay the same objects, and the guide's saved view does not change. **The guide (stage 6) keeps this hero and this pill row** at the same place; only the part under the pills changes.

**A search** stands in the cards' place too, in both views: the matching categories as one row of chips, then the channel cards.

A card without a guide centres its logo and name in the whole card. A card without a logo shows its name as the picture. All cards have the same outer size, so nothing jumps when "now" info arrives.

### The guide, the second view of the page (stage 6, part 1; owner, 2026-12-22)

```
┌──────────────────────────────────────────────────────────────┐
│ (logo) North 2  [HD]                     ← the same hero      │
│ Match of the week · 20:30 – 22:15 · 40 min left              │
│ one line about it                                            │
│ [☰ Sports 84] [♥ Favourites] [↺ Recently w.] [Channels] [🔍] │
│ ┌ All      900 ┐            20:00   (20:24)         21:00    │
│ │ News      40 │ (logo) North 1 HD │ Evening Report │ Cup    │
│ │ Sports    84 │ (logo) North 2 HD ┃ Match of the week     ┃ │
│ │ Kids      31 │ (logo) South 1    │ Old film               │ │
│ └──────────────┘ Without a guide (31)  [North 3] [South 2] → │
└──────────────────────────────────────────────────────────────┘
        ┃ = the one focus outline     (20:24) = the now-marker
```

- **One frame, two views.** The hero, the pills and the hint bar are the same objects in both, so a switch moves none of them. The switch pill reads `TV guide` over the cards and `Channels` in the guide.
- **The category list** (280 dp, first built as 236; the channel column is as wide, the programmes have the rest) is the picker's own list (`MonoCategoryRows`), its rows on the lines of the channel rows, always open, down to the TV's safe edge. The timetable beside it has a fixed width.
- **Every row has the same height** (44 dp, more only with a larger font). What is about the focused programme stands in the hero.
- **A gap** in a channel's guide is a quiet empty cell without a sentence.
- **A row whose guide comes from its provider** shows quiet empty cells first and fills when the answer is there.
- **Channels without a guide** (nobody to ask, or the provider answered with nothing) are cards in one row after the last channel; the row fades softly at its ends. If no channel has a guide, a line and `Add EPG` (or `Match guide`, when some guide is stored) stand over that row, and there is no timetable.
- **The view is remembered** per profile in the settings store (`live_page_view`), channels at first. "Go to channel", "start on TV Guide" and "Go to day" count for that visit alone and are not saved.

In Arabic the list is at the right and time runs right to left; each range is a text of its own.

- **Now-marker:** a small time pill in the ruler that covers no other time, and a thin line drawn **behind** the cells, so it shows only in the gaps between rows and never crosses text. The passed part of the running cell is slightly tinted.
- **Mixed direction:** a title and its time range are separate texts, so a Latin title cannot reorder the time.

---

## 3. Exact rules

All rules are pure functions in `core/`, so mobile can use them later. Only TV calls them in this task.

### 3.1 Headings (separator entries) — `ChannelHeadings`

Input: the provider's own name (`matchName`), never the cleaned one; a country prefix (`DE|`) in front is ignored. Spaces between repeated symbols are ignored (`- - - -` counts as four).

An entry is a heading only when **one** of these holds:

1. **Framed:** starts with 3 or more of one symbol and ends with 3 or more of the same symbol. Symbols: `# = * - _ ~ + • ● ■ ◆ ★ ► ◄ ─ ━ ═ ▬` (not `|`, which providers use for country tags); an arrow may close with its mirror. The text between has at least one letter or digit and is at most 40 characters.
2. **Strong start:** starts with 5 or more of `# = ─ ━ ═ ▬`, followed by text.
3. **Pure line:** 5 or more symbols and nothing else. Shown as a plain divider without text.

**It stays a channel anyway when any of these is true:** it has a guide id; it has catch-up; the user renamed it, matched it to a guide, made it a favourite or put it in a custom category; or two different symbols are mixed in a frame.

| Provider name | Result |
| :-- | :-- |
| `##### NORTH SPORTS #####` | heading "NORTH SPORTS" |
| `=== Kids ===` | heading "Kids" |
| `★ ★ ★ Cinema ★ ★ ★` | heading "Cinema" |
| `###### DOCUMENTARY` | heading "DOCUMENTARY" (rule 2) |
| `━━━━━━━━` | divider |
| `#1 Hits` | channel |
| `News -- Live` | channel |
| `## North 1 ##` | channel (frame too short) |
| `North 1 ####` | channel (only at the end) |
| `##### North 1 #####` with a guide id | channel |

**The category decides too.** Some providers decorate real names (`*** North 1 ***`), so a match alone is not enough:

- **Half or more:** when at least half of a category's entries have the shape of a heading, all of them are channels. Every entry with the shape counts here, also one that stays a channel for another reason.
- **Minimum size:** in a category with fewer than **8** entries only a strong frame counts: 4 or more `#`, `=` or line symbols on **both** sides (owner, 2026-12-22). Anything weaker stays a channel there; losing one real channel would hurt.
- **The category's own name:** a heading that says the same as its category is not shown in that category, and is still no channel.

| Category | Result |
| :-- | :-- |
| 40 entries, 5 with the shape | 5 headings |
| 12 entries, all `*** North 1 ***`, `*** North 2 ***`, … | 12 channels |
| 10 entries, 5 with the shape | 10 channels (half) |
| 9 entries, 4 with the shape | 4 headings |
| 7 entries, 1 of them `=== Kids ===` | 7 channels (too small for a weak frame) |
| 7 entries, 1 of them `##### NORTH #####` | 1 heading |

- Headings show in the provider's order only. In A–Z, search, Home rows, Favourites and Recently watched they are left out, because there they separate nothing.
- **Counts and CH+/-:** one query reads only names that start with a symbol (a wide SQL filter); the Kotlin rule then decides. The result is a small id set in memory. It is read again after a sync, a rename, a guide match, a favourite, a move to or out of a custom category, and a profile switch. Category counts subtract it; every zap list, the number tune, the in-player lists and the Multiview picker skip it. No database change.
- **If a real channel is ever caught:** renaming it in Settings → Customize makes it a channel again. *To confirm in stage 2 that Customize lists such entries.*
- The Sports matcher has a looser rule of its own (`WatchMatcher.isSeparator`). It is not changed here.

### 3.2 Names of channels, categories and headings — `LiveNames`

One cleaning for all three, only for showing. A name the **user** typed is shown exactly as typed, never cleaned. For any other name:

1. **Pictographs** (emoji, arrows, triangles, line symbols) come off. One exception: a **round** one (ball, circle) directly between two letters is the letter O, in their case and alphabet: `SP⚽RTS` is `SPORTS`.
2. **Raised letters** of every Unicode kind come off as tags, together with the plain letters that belong to the same tag: `F` + raised `HD` is `FHD`. A letter that makes no known tag belongs to the name: `North F1`, `Sport F`.
3. **In front:** country prefixes (`DE|`, `[UK]`, `UK:` with a real code) and quality or codec tags before a separator, in any order. Without a separator only tags that never begin a name come off (`8K`, `SD`, `FHD`, `UHD`, `HEVC`, `1080P` and similar); `4K Nature` stays a name.
4. **At the end:** quality and codec tags. `RAW` is also a word, so there it counts only after another tag or in brackets.
5. Separators left at both edges (`/ | : - ·`) and double spaces come off.
6. If nothing with a letter or digit is left: the brand (`8K`), else the tag itself, else the provider's name.

**"8K" is a brand, not a quality.** Real 8K channels practically do not exist, and providers write it in front of everything. As a tag it comes off and gives no badge and no detail. Only a picture really measured as 8K gives an "8K" badge (3.6). Inside a name it stays as text.

**The quality word** comes from the other tags: `4K`/`UHD`/`2160P`/`3840P` = 4K, `FHD`/`1080P` = FHD, `HD`/`720P` = HD, `SD` = SD; `RAW` and `HEVC` say nothing. **It never gives a badge** (owner, 2026-12-23: a name says HD or 4K although the video is not); badges come from the measured picture alone (3.6). It only helps to order the player's Sources list while a channel is not measured. Tags at the end win over any other. There a channel without a quality of its own takes its provider category's (`Sports HD`, `North 3840P`), because many providers write it only there. An `SD` of its own is an answer: the category is not asked. `ChannelQuality` holds both rules, for TV and mobile. The Sports quality filter still reads the channel's own name (`ChannelFacets`). Films and series have their own parser and are not changed.

**Letters the font cannot draw** (`PlainLetters`): small capitals, phonetic, boxed, circled and full-width letters become plain ones, `ᴹᴼⱽᶦᴱˢ` is `MOVIES`. Other scripts and the accents of real languages stay. A test reads the font file, so the table and the font cannot drift apart.

| Provider name | Shown | Quality word (Sources order only, never a badge) |
| :-- | :-- | :-- |
| `8K: ⚽ North Sports 1` | North Sports 1 | none, or its category's |
| `8K: North 1 HD` | North 1 | HD |
| `8K North 3840P` | North | 4K |
| `4K: North 1 HD` | North 1 | HD |
| `DE\| North Cinema ᴴᴰ` | North Cinema | HD |
| `North Fᴴᴰ` | North | FHD |
| `North SP⚽RTS ʰᵉᵛᶜ` | North SPORTS | none |
| `[UK] South News FHD HEVC` | South News | FHD |
| `4K Nature Channel` | 4K Nature Channel | 4K |
| `North 8K Sports` | North 8K Sports | none |
| `Channel 720` | Channel 720 | none |
| `VIP: North 1` | VIP: North 1 (a label, not a country) | none |
| `🎬🎬` | 🎬🎬 (nothing else left) | none |
| renamed by the user to `⭐ Dad's HD` | ⭐ Dad's HD | from the provider's name |

A heading keeps its shape test on the provider's name (3.1); only its title is cleaned. Nothing is written. The stored name, search key, guide matching and Customize stay as they are. Results are cached by name.

**Two channels of one list with the same shown name** (owner, 2026-12-23): the provider's own quality word stands after the name as small, muted plain text (`North 1 · HD`), in the cards, the timetable and the row without a guide, until they are measured and their badges differ (`EqualNames`). It is worked out once per list from its ids and names, one light query away from the main thread; a list of more than 8,000 channels is left as it is. A name the user typed gets no word.

### 3.3 Labels of categories — `CategoryLabels`

**Changed by the owner on 2026-12-23.** What the provider writes in front of a category and `LiveNames` takes off (`AR`, `US`, `VIP`, `4K`; never the brand `8K`) **always** shows as the label badge beside the name, not only when two names are equal. It keeps the provider's order. A name the user typed stays exactly as typed and never has a badge. Only categories: channel names and headings have none.

Names are cleaned as in 3.2 and compared ignoring case and repeated spaces. If two or more are equal, each badge also gets **what differs**, without saying anything twice. A tag they all have is left out. The first step that makes all of them different wins:

1. what stood in front; 2. that and the other tags; 3. that and the playlist's name, when more than one is active; 4. all together; 5. a number in the provider's order for those still equal: `(1)`, `(2)`.

| Provider names | Shown |
| :-- | :-- |
| `DE\| Sports`, `UK\| Kids` | Sports [DE], Kids [UK] |
| `\|VIP\| Films` | Films [VIP] |
| `VIP: Films` | VIP: Films (a label with a colon stays in the name, 3.2) |
| `Sports`, `Sports ᴴᴰ` | Sports, Sports [HD] |
| `Kids ᴴᴰ` alone | Kids (a tag at the end is only for equal names) |
| `AR 8K HD`, `AR 8K HEVC`, `AR 8K RAW` | 8K [AR HD], 8K [AR HEVC], 8K [AR RAW] |
| `Films HD HEVC`, `Films HD` | Films [HEVC], Films |
| `DE\| Sports` in two playlists | Sports [DE · Home list], Sports [DE · Travel list] |
| `Kids`, `Kids` in one playlist | Kids [(1)], Kids [(2)] |

The badge stands in the picker, the category pill, the guide's list, the category menu, the player's lists, and the same in Movies and Series, whose names have their own cleaning (`vodCategoryLabels`). A sentence that names a category says the label as text.

They are never merged. **Layout:** the name starts at the start side of the interface (right in Arabic) whatever language it is in; the detail stands directly after it. Where room is short the name is cut, not the detail (only a playlist's name longer than about half the row is). The list, the timetable title and the player's lists show the same name and detail.

### 3.4 Plausible guide — `GuidePlausibility`

"Now" info is shown only when **all** of these hold:

1. the programme is on air now, and its end is after its start;
2. it lasts at least 1 minute and **at most 8 hours**;
3. its title is not blank, not only symbols, and not a filler (`No information`, `No EPG`, `To be announced`, `TBA`, `N/A`);
4. its title is not simply the channel's own name;
5. no other programme with a different title covers the same moment on that channel, after the guide priority is applied. An overlap of up to 10 minutes is accepted and the later one wins.

| Programme | Result |
| :-- | :-- |
| "Evening Report", 20:00–20:45 | shown, `25 min left` |
| "Cup day live", 6 h 30 | shown, `4 h 05 min left` |
| "Night loop", 19 h 42 | hidden |
| "North News" on the channel North News | hidden |
| "No information", 1 h | hidden |

- In the timetable, a programme failing 2 or 3 is a gap; a channel with no good programme left counts as "without a guide", unless its provider can be asked for a short guide (Xtream, Stalker) and has not just answered "nothing" (owner, second round of the guide). Decided from ids, guide keys and the answers already there (`LiveGuideGrouping`), when the list is opened; a channel does not change sides while the user walks. Deciding asks no provider.
- **Record now** takes its end time from the running programme. With an implausible one it uses the existing no-guide length instead of recording for 19 hours (approved).
- **Durations:** 60 minutes and more use the existing strings `home_duration_hours_minutes`, `home_duration_hours` and `home_time_left`, already translated into all 27 other languages (British English falls back to English).
- **Age:** `ageTierOf` in the timetable, the day sheet and the programme details. Unknown codes show no badge.

### 3.5 "Use the provider's guide"

- **Off means:** the feeds that belong to this playlist are left out of every guide read, its channels are never asked through the provider's short guide, and its feeds are not refreshed. Channels of this playlist can still show a guide the user added from somewhere else.
- **Which feeds belong to it:** guide feeds are stored without a playlist, so they are matched by address with `EpgRepository.guideUrls(source)`. A feed two playlists share is left out only when both are off.
- **Where it is read:** one `GuideSourceFilter` in core, used by `LiveEpgReader`, `GuideReader`, the guide title search, Sports, guide logos, EPG matching and auto-refresh. Changing it clears the now/next caches. Stored rows are kept, so turning it back on works at once.
- **Where it is stored:** see section 9. It needs a DB migration (approved, stage 7).

### 3.6 The real picture quality of a channel (built)

Asked for and decided by the owner on 2026-12-22, built on 2026-12-23 instead of in stage 7. A channel that has really played, in the preview, full screen or in a Multiview tile, shows the best quality this TV can really play of it, in its badge and in the order of the Sources list.

**The badge shows only what was measured** (owner, 2026-12-23)

- The channel's name and its category's name never give a badge. Not measured yet: no badge and no placeholder. Measured SD: no badge. The same on cards, hero, timetable, "Without a guide", the failure message, the player and the Sports match page, on TV and mobile. The label badges of categories (US, VIP and so on) are not quality and stay.
- When a measurement is stored, the badge fades in over 180 ms on that channel only. Its room is kept free from the start, so nothing moves. Resting on a channel is enough: the preview counts.
- In the Sources list the provider's own words may stay as plain text; the measured quality is the badge.

**Which quality counts for the order of the Sources list**, where a guess is better than nothing

| Order | Source | Note |
| :-: | :-- | :-- |
| 1 | the stored real size | also when it is lower than the name says |
| 2 | the channel's own tag | as today |
| 3 | its provider category's tag | as today |

`ChannelQuality.rank` stays the one place for the order and gets the stored size as a first argument; `ChannelQuality.badge` reads the same stored size, so a badge and the order of measured channels never disagree. The size becomes a rank with `VideoResolutionRules.rank`, which films already use (1920 x 800 is still FHD). That ladder reaches 8K: a measured 8K picture shows "8K" and comes first in Sources; the name alone never gives it.

**What is measured: the best quality of the stream that this TV can play, not what is on screen**

| Stream | Measured from |
| :-- | :-- |
| Several qualities (HLS, DASH) | the largest entry in the stream's own list of video tracks that this TV can play. A stream with 4K and 1080p on a TV that plays only 1080p counts as FHD. The list is there as soon as the stream opens, and no limit shortens it: not the preview's, not Multiview's, not the quality setting's |
| One quality (most IPTV channels) | the decoded picture size. With one track there is nothing a limit could choose |

- Today's `VideoQuality.heightsOf` cannot be used as it is: it returns nothing for a single quality and gives heights without widths. Its rule for what this TV can play is the right one and is kept, so the badge and the Quality menu agree. A small function beside it reads width and height of every playable video track, for ExoPlayer and for mpv.
- The size of an adaptive stream is never taken from the picture on screen, so its low first step is never stored.
- **No probing:** only the engine that is playing anyway is read. No channel is opened, and no extra request is sent, to learn its quality. Catch-up and recordings do not count.

**Where it is stored**

In the table `video_resolution`, which exists since version 63 and holds the real size of films and episodes, with the new content type `LIVE`.

- It needs **no new column and no new table**, so the approved migration 63 to 64 stays as it is (only `sources.useProviderGuide`). No row is touched by it.
- It stands beside the channels, not in them: a refresh rewrites channel rows and would wipe a column there. It is removed together with its playlist, as for films.
- Not chosen: a column in `channels` (wiped by a refresh) and a table of its own (same columns, same key, one more thing to delete and to test).
- It is not in the backup file, like the sizes of films: it comes back by watching.
- `VideoContentKey` accepts films and episodes only and must learn `LIVE`. The existing recorder then has to leave live items to the new rule below, because it stores the decoded size.

**How the channel is identified**

Playlist id + `LIVE` + the provider's own channel id (`remoteId`), the key the app already uses for engine pins. The database id is not used.

| Playlist | `remoteId` | After a refresh |
| :-- | :-- | :-- |
| Xtream, Stalker | the panel's id | stays, also when the channel is renamed or moved |
| M3U | name + group, `#2`, `#3` for doubles | stays while name and group stay. Renamed by the provider: a new channel without a measurement: no badge, and the tags order Sources until it plays. Doubles can swap when the provider changes their order |
| A row without an id | none | not stored: never a badge; the tags order Sources |

**Not writing on every zap**

1. While a channel plays, its best size is kept in memory only.
2. It is written once the channel has played for **10 seconds** without a change of size. Zapping past writes nothing. A size **smaller** than the stored one needs **30 seconds**: some providers send a "channel offline" picture as a normal stream.
3. At most one write per visit, and only when width or height differ from what is stored. The same size again writes nothing, not even a new date.
4. A newer measurement replaces the older one, also when it is smaller: then after the 30 seconds of rule 2. (Films wait 60 seconds, because they are measured from the picture on screen.)

**What reads it**

- The store keeps all rows in one map in memory. Cards look up their own channel only, so a new measurement redraws one card and not the grid.
- `ChannelVersions` keeps its answers per channel. The measurement must become part of what makes such an answer old, or the Sources list keeps the old order.
- The phone shares the core, so its Sources list uses the real sizes too. It gets no new design for this.

**A provider's filler clip is not a channel** (owner, 2026-12-22)

Some providers answer a channel they do not have with a file of fixed length, the same for all of them; the player recognises it once two channels got it (`SharedClips`). Its size must never become a channel's real quality:

- Nothing is stored from an answer with a fixed length, recognised or not: the first channel to get the clip still plays it as if it were real.
- A size stored before stays as it is; the clip neither replaces nor removes it.
- Not counted either while the "not sending this channel" line is shown: nothing plays then.

**Tests:** a clip that is not recognised yet, a recognised one, and a stored size that survives both; priority with and without a size; a real SD picture under an "HD" name; offered 1080p while the preview or a Multiview tile shows 360p; a stream with 4K on a TV that plays up to 1080p; a measured 8K picture and an "8K" name without one; a single quality; ExoPlayer and mpv lists; 9 and 10 seconds; the same size twice; smaller after larger at 29 and 30 seconds; a refresh with new database ids; a renamed M3U channel; a deleted playlist; order and badge from one value; Sources after a new measurement; a name or category that says 4K gives no badge; the badge comes with the measurement, on that channel only, and moves nothing.

**As built (2026-12-23)**

- `LiveQualityRecorder` (core) follows every engine through one small value, `LivePicture`. ExoPlayer and mpv say what they can play (`VideoQuality.bestSize`), the recorder decides when it counts. `VideoResolutionRecorder` (films, episodes) leaves live items alone and is otherwise unchanged. No schema change.
- "Can play" is the Quality menu's rule. It also accepts a picture that is larger than what the decoder promises, so a stream with 4K counts as FHD only on a TV whose decoder really refuses the 4K track.
- Copies of a live channel in the timeshift buffer are not measured, only the channel itself.
- The old Live and guide screens of the TV, which the new page replaced, still read the name; they go in Task 16.

---

## 4. Focus and keys

One mark only: the 2 dp accent outline, with the card's small lift. No white block on cards or timetable cells. Buttons, pills, tabs and side-panel rows keep the app-wide solid focus.

"Start" and "End" are mirrored in Arabic.

| Where | OK | Up / Down | Start / End | Hold OK or Menu | CH+ / CH- | Back |
| :-- | :-- | :-- | :-- | :-- | :-- | :-- |
| Tabs | open tab | Down: the category pill; on Home and in a search their own pill; in the guide that of Favourites or Recently watched on show, else Home | other tabs | – | – | For you, then exit question |
| Pills | `Home`: its rows, on the card used last; category: the picker; Favourites, Recently watched: that list; `TV guide`; `Search` | Up: tabs; Down: the card used last here, else the first; in a search its categories first | the next pill | on the category pill: category panel (hide, lock, reorder, restore, sort, playlist) | – | tabs; in a search first its end: the list or Home it was started from, on the same card |
| Category picker | open; a locked one asks the PIN | the next row; nothing opens or loads | – | category panel | – | close, back to its pill |
| Home card | play; `See all`: that list | the card used last in the next row; Up on row 1: the nearest pill | card; Start on the first: Home pill | channel panel, in Recently watched with `Remove from recently watched` | next / previous row | Home pill |
| Search: category chip | open; a locked one asks the PIN | Up: the nearest pill; Down: the channel used last here, else the first | chip; Start on the first: Search pill | – | – | Search pill |
| Search: channel card | play | next row; Up on row 1: the nearest chip, without any the nearest pill | card; Start on the first: Search pill | channel panel | page of rows | Search pill |
| Grid card | play | next row, over headings; Up on row 1: the nearest pill | card; Start on the first: category pill | channel panel | page of rows | category pill |
| Guide: category list | open; a locked one asks the PIN | the next row; Up on the first: the nearest pill | End: the row used last | category panel | – | tabs |
| Guide: timetable cell | now or a gap: play; past with archive: catch-up; future: panel (remind, record) | channel; Up on the first: the nearest pill | programme; Start on now or earlier: the category list | channel and programme panel | page of rows | another time: now; then the chosen category in the list, for Favourites and Recently watched their pill |
| Guide: "without a guide" row | play | Up: last channel | card; Start on the first: the category list | channel panel | page of rows | as from a timetable cell |
| Side panel | row | rows | – | – | – | close, or the parent panel |

- **In the guide** there is no category pill: the list is always open, its chosen row lit. Down from the pills at the start side goes to the list too, from `Channels` and `Search` to the timetable. Back never switches the view; only the pill does.
- Walking through the picker or the list changes nothing: page, hero and preview stay as they are until OK.
- If the user turned on the existing "Preview on OK" setting (off by default), the first OK previews and the second plays.
- Up/Down in the grid is computed by `LiveGridSteps`, not by the focus search, so a heading or a short last row never swallows a press.

### States

| State | What shows | Where focus goes | Keys |
| :-- | :-- | :-- | :-- |
| Loading | pills at once, card skeletons in the real size | stays on the pill; Down waits and enters when the first card is placed | Back works |
| Empty category | short text, no button | stays on the pill | Down does nothing |
| Home without a row | short text and `Categories` | `Categories` (opens the picker) | Back: Home pill |
| Search without results | text and `Search again` | `Search again` | Back: Search pill |
| Search with categories only | the chips, and a text without a button | the first chip | Back: Search pill |
| Locked | lock, category name, `Enter PIN`; no count, no picture from before | `Enter PIN`; after the PIN the first card | Back: category pill; in the guide the category's row |
| Offline | banner as today; cards from the database; the preview area shows the channel's logo and one short line saying why | unchanged | OK tries to play, the player shows its error |
| Preview cannot play | the channel's logo and, in the hero, one short line saying why (never a URL or a playlist name) | unchanged | focusing the channel again tries again; OK tries to play as always |
| No playlist | `Add a playlist` | that button | OK: settings; Back: tabs |
| Preview off, or connection in use | logo on the page colour, one line saying why | unchanged | unchanged |
| Guide off or missing | page complete; the timetable shows `Add EPG` or `Match guide` | the first channel's card; Up: that button | Back: the category's row in the list |

### Where Live opens

The first time Live opens after an app start it shows **Home** when the saved view is the channels, and the guide when the saved view is the guide. Later in the same session it returns to where the user was (`LivePlaces`). "Remember last category" is **off** by default; when it is explicitly on, the saved category opens instead. "Go to channel" and the start-up channel always win.

A list chosen from Home, or `See all`, opens in the view used last. On Home the switch pill opens the last list in the other view.

The setting is stored only when the user changes it, so an explicit "on" can be told apart from the old default. One exception: a restored backup may have written the value; this is checked in stage 3.

### Start and Back in detail (the guide)

Decisions only, in `TimetableSteps`, `LiveSteps` and `categoryMove`, all with tests.

- **Start** on the current or an earlier programme goes to the category list; from a later one it steps back to the current one first. The programme under the cursor decides, not the distance to the clock, so it also works when a programme ended while the user waited. Until the user moves it, the time cursor runs with the clock.
- **Back:** another time → now; timetable → the chosen category in the list → tabs; Favourites and Recently watched → their pill → tabs.
- **Focus into the list** scrolls the category on show to the middle first, then asks.
- **Focus into the cards or the timetable** waits while they are read. An empty category leaves it where it was: on the pill, or in the guide's list.

### Focus memory

`LiveFocusMemory` keeps, per profile and per list, the channel id and its position; for Home (`LiveHomeMemory`) also the row, and `See all` as a card of its own. It survives the player, panels, Back and tab changes. Restoring is event-driven, as on the hub: the pager starts at the stored position, and the card takes focus when placed. If the channel is gone, the nearest card gets focus. After zapping in the player, focus returns to the channel last watched when it is in the same list, else to the card that was left.

---

## 5. PlaybackGate

One class in `core/categorylock`, built on the existing `playbackAccess` rule (kids profile first, then the lock).

- `check(target)` answers *allowed*, *locked* or *not for this profile*. The target is a category, or an item whose category is unknown; unknown is refused on a kids profile and while a lock is closed, as downloads already do.
- `run(target) { … }` is what callers use: it asks **before any state changes**, checks that the profile is still the same, and only then runs the block. Opening the player is part of the block, so a refusal can no longer leave an empty or old player on screen.
- A refusal sends one event; the shell shows one `MonoToast`.
- Second line: the few functions that really start an engine ask again, so a new caller that forgets is still refused. A small test scans the source and fails when an engine is started outside the listed files.

This file is public, so it lists what will be covered, not which paths are weaker today.

| Entry point | Gate asked with |
| :-- | :-- |
| **Live:** OK on a card, timetable, day sheet | the channel's category |
| CH+/-, number tune, previous channel, player lists, category browser, Sources, history list | same, before the channel on screen changes |
| Preview (Live, Search, Sports, old Guide) | same, inside `GuardedPreview` |
| Catch-up: from start, go back to, rewind, next programme | same |
| External player: channel, catch-up | same |
| Multiview: add, each tile, tile to full screen | same, per tile |
| Record now, scheduled by hand, from the guide | same |
| Start-up channel, launcher links, reminders, Sports, goal alert | same |
| For you, Library lists, Continue pill | same, for channel, film or episode |
| **Films:** play, resume, from start, external, download | the film's category |
| **Series:** play, resume, next episode, queue, external, download one or all | the show's category |
| Opening a Details page, Related titles | the title's category |
| Downloads, recordings | the source item's category, or unknown |
| Files, Jellyfin | the category when the file is a known download or recording, otherwise not lockable |

**Profile switch.** Each view model that remembers something of a profile clears it itself, through one shared helper (`onProfileSwitch`) that fires once per real change: Multiview choice and grid, preview and pane, zap list, previous channel, pending zap, catch-up target, opened films and series with their back stacks, Live selection, search text and focus memory. Anything still playing is stopped.

The mobile app's copies of the check stay; it can move to the gate in its own task.

---

**A category lock lasts one visit (TV).** What the PIN opened stays open only while the user is inside the category (`CategoryVisit`):

- Inside: the category itself, its options and dialogs, a Details page opened from it, and the player started from it, CH+/- in the same list included. Coming back from the player does not ask again.
- Leaving: another category, tab or section, the hub of Movies or Series, opening another category with the PIN, or tuning to a channel that is not in the category. Moving focus over the list without choosing is not leaving.
- After leaving, everything is as before the PIN. Its rows and its preview go at once: each choice of a category has a list of its own (`KeyedPages`), and a closed category has none.
- Home, the hubs, Library, More, Downloads and Recordings never show what the PIN opened.
- Leaving the app and a profile change work as before. The Settings PIN for long-press changes is a separate one and keeps its own time.
- Mobile keeps a category open until the app is left or the profile changes. The same rule there needs `CategoryVisit` fed by its navigation, `perVisit = true` for its `CategoryLockFlow`, and lists that belong to one choice.

---

## 6. Gaps 1–11

| # | Gap | Solution |
| :-: | :-- | :-- |
| 1 | Reorder, move to a category, remove from a custom one | Channel panel → More options → *Channel*. Uses the existing `enterMoveMode`, `moveToCategory`, `removeFromCustomCategory`. **Done.** Reorder uses the window Movies and Series have (`MoveOrderOverlay`) instead of moving the card inside the grid; OK saves, Back cancels. The target is chosen in their `MoveToCategoryDialog`, with `New category` and "keep in origin". The windows get their new look in a later task |
| 2 | Categories: reorder and restore | **Done.** Category panel, with the steps and the confirmation of Movies and Series; a sealed one asks the PIN first. Restore shows only when there is something to restore |
| 3 | One channel in an external player | **Done.** More options → *Channel*, `playExternal`, through the gate |
| 4 | Remove from history | In Recently watched (Home row and list): `Remove from recently watched` |
| 5 | Auto-match EPG with review | **After v0.2.0.** Timetable button `Match guide` (all), channel panel → *Guide* (one). Review is a side panel: accept, skip, accept all. Logic in `EpgViewModel` exists |
| 6 | Older catch-up | **After v0.2.0.** Day sheet offers every day of the channel's archive (`oldestDay`), and asks the provider's archive guide once |
| 7 | "Catch-up player" setting | **After v0.2.0.** One `CatchupLauncher` reads it: in app, external, or ask in a small panel. Used by timetable, day sheet and channel panel |
| 8 | "Go to channel" and start-up focus | `reveal` gives list and position; the pager starts there and the card takes focus when placed. Start on TV Guide opens the timetable on that channel |
| 9 | Locked category shows "no channels" | The locked state in section 4 |
| 10 | No `Add EPG` button | In the empty timetable only. The card page never asks for a guide |
| 11 | Multiview ignores its settings | **Done.** `Add to Multiview` shows only when Multiview is on, respects the tile limit, and a `MonoToast` says `2 of 4` or that it is full |

**Also:** the day sheet offers `Cancel recording` for a scheduled one and `Stop recording` for a running one, with a toast. Today it only offers Record.

**Channel panel:** Watch · Add/Remove favourite · Record/Stop · More options (Add to Multiview is on the second page). More options opens a second panel with the groups *Programme* (details, remind, from start, go back to, schedule), *Channel* (external player, rename, hide, reorder, move, remove) and *Guide* (match, auto-match, time offset). Sort and playlist move to the category panel, since they concern the list and not one channel.

**Home rows:** Favourites, Recently watched, then up to 4 categories with at least 2 channels watched in the last 30 days, most first. Each row has up to 20 cards and `See all`; empty rows and locked categories are not shown, also while the PIN has a category open, and no row holds a channel of one. Each row reads only its own first 20 channels with the list's own query (`LiveHomeRows`, core). **Recently added is left out:** channels have no added date in the database.

**Search** covers all channels the profile may see, plus categories. Categories come first as a row of chips, then channel cards. It also finds channels by the user's own rename, which today's search does not. Locked categories can be found, their channels cannot, also while the PIN has one open. It searches when `Search` is pressed. The Search pill shows the words; a chosen list ends the search, and so does Back from the pill. CH+ and CH- in the player go through the results.

---

## 7. Performance

| Risk | Approach |
| :-- | :-- |
| 20,000+ channels | Existing Room paging; at most 400 rows in memory; stable keys and content types for card and heading |
| Guide per card | None. `LiveNowInfo` collects the visible cards, waits 150 ms, then makes **one** batch read (`nowProgrammesFor`), and again on the minute. Nothing from the network, except the focused channel after its rest |
| Name cleaning | Off the main thread while mapping a page; cached |
| Headings | One filtered query per sync, kept as an id set |
| Hundreds of categories | One query for the list, one for all counts; labels computed once per change |
| Timetable | One batch read for the visible rows (`GuideReader.slice`) once scrolling rests, only for rows not read yet. The providers' short guides last (`TimetableLoader.followShort`): only for rows on screen whose stored guide has ended or never was, 500 ms after that read, one request at a time, given up when the rows move, each answer kept 5 minutes. A failed request is no answer "nothing". Nothing is read while the cards are on show |
| Timetable: the "without a guide" row | Can hold thousands of channels: a lazy row over the id list, reading channels in pages as they scroll in |
| Timetable: who has a guide | Per list its ids and guide keys, then one light query for every 400 keys |
| Start-up | Today the old guide is preloaded 1.2 s after start, for up to thousands of channels. The new page does not need it, so it is skipped with the new UI |
| Logos | Decoded at the drawn size (96 x 52 dp), no crossfade while scrolling |
| Focus moves | Only the two cards involved redraw; preview, hero and list do not |

**How it is measured: once, at the very end** (owner, decision 17)

- **No performance measurements until all page rewrites are finished.** Then there is one round for everything, with the comparison build that is not debuggable in it (section 8, "The one measuring round"). Until then no stage sends keys to the TV, takes times or makes that build.
- The new pages keep writing the `OwnTVPerf` lines the baseline used, so that round can compare. The speed rules in the table above count for every stage; they are checked in the code and with unit tests.
- *The baseline* of the old page is done (section 10); that round repeats its steps.
- *On the TV, in that round:* the steps of section 10; I only read `dumpsys gfxinfo` and the `OwnTVPerf` log lines over adb. New log lines hold ids, counts and times, never names.
- *Unit tests:* 20,000 invented names through the name and heading rules; a fake DAO that counts queries while scrolling.

| Target | Value |
| :-- | :-- |
| Slow frames while scrolling the grid | under 5% |
| Category chosen → first cards, stored data | under 300 ms |
| Guide queries per scroll stop | 1 |
| Memory after scrolling 2,000 channels | no steady growth |

These are targets, not measurements.

---

## 8. Stages

Each stage builds, installs and leaves a usable app. Per stage: the related unit tests and `assembleDebug`; for core or ui-shared changes the full checks of core, ui-shared and both apps. One Gradle task at a time, `--no-parallel`, full output. Then one install, without opening the app, and I wait for your test.

| # | Content | Unit tests | You test on the TV |
| :-: | :-- | :-- | :-- |
| 1 | **PlaybackGate**, lock holes 4–7, reset on profile switch | gate rules, unknown items, profile changed midway, one refusal event, nothing changed after a refusal, source scan, reset list | lock a category, try every way to play from the table in section 5; switch profiles with Multiview chosen and a Details page open |
| 2 | **Rules in core**: headings, names, category labels, plausible guide, hours + minutes, age tiers. Used by the *current* page at once | every example in section 3 and more, 20,000 names | names, badges, category names, no `1182 min left`, CH+/- skips headings, renames as typed |
| 3 | **New page** (read "Stage 3: carried over from the baseline" below first): hero, list, card grid, headings, all states, focus memory, gaps 8 and 9. `TV guide` opens the current grid for now; the current menu still works | grid steps with headings and short rows, focus memory, preview policy, a failed preview (line shown, tried again on focus, no URL or playlist name in it), label and count logic, query count | walk a big category, player and back, tabs and back, PIN, Arabic and English, no playlist guide. No timing runs |
| 4 | **Home and search**: Home is the first pill, before the category pill | row building, watched categories, locked and empty rows, search with renames | Home rows, `See all` and back, search both kinds |
| 5 | **Panels**: channel and category, gaps 1–4 and 11, Multiview toast | which actions show when, reorder steps, tile limit | hold OK everywhere, reorder, move, restore, external player |
| 6 | **Part 1 (built): the new guide page**, sections 2 and 4. **Part 2:** the day sheet, gaps 5–7 and 10 (auto-match with review, older catch-up, player choice), cancel recording, age badges | cell placement in both directions, cursor steps (existing tests), day range, recording action by state, player choice | timetable in Arabic, now-marker, old catch-up, match and review, cancel a recording |
| 7 | **"Use the provider's guide"**. The real picture quality of a channel (3.6) was built before it, on 2026-12-23 | feed ownership, shared feeds, every reader; migration test with the test APK and `am instrument` | switch off and on, one of two playlists |
| 8 | **Clean-up**: delete the replaced files, unused strings, spec, `old-ui-removal.md`, ROADMAP note. No measurement here: it follows once, after all page rewrites | everything once, plus lint and the release build | a full round of the page, by hand |

New texts are written in English and all 27 translated languages. Several strings of the new UI from earlier tasks exist in English and Arabic only; that is not fixed here.

For the player rewrite: a channel that plays through mpv does not recognise the provider's filler clip yet (`SharedClips`, ExoPlayer only). It shows the clip, mostly a black picture, instead of "The provider is not sending this channel right now".

ROADMAP note in stage 8: an "On now" row under the live player, as Prime has, for the player rewrite.

### Stage 3: carried over from the baseline (owner, 2026-12-22)

Numbers, method and script are in section 10.

**Before building the new page**

1. **The first opening of Live freezes for about 2.8 seconds.** Find the cause first, and do not carry it over. It came in all three runs right after an app start; an opening of Live that had been open before still had a frame of about 1.1 seconds.
2. *Moved to the one measuring round below* (owner, decision 17): the comparison with a build that is not debuggable.

**In the new page**

3. **Focus fault:** choosing the same category again far down the list must put focus on its first channel. Today the list scrolls to the top, but focus probably stays in the category list, because the first rows are no longer loaded when focus asks for them. Reproduce it first (All channels, scroll far down, Back, OK), then fix it, with a unit test: the first rows are not loaded, they load, focus is on the first channel.

4. **A preview that cannot play says so** (owner, 2026-12-22). Today it silently shows only the logo. The hero then says why in one short line, never with a URL or a playlist name, and focusing the channel again tries again. The line is a new text, in English and all translated languages like the others.

### The one measuring round (after all page rewrites, owner, 2026-12-22)

One round for all pages, not one per stage. Moved here from stage 3; numbers, method and scripts are in section 10 and in `docs/vod-performance.md`.

1. **Compare once with a build that is not debuggable**, to see how much of the slowness is only the debug build.
   - It must update MonoTV Debug in place and keep the owner's data: the same package id (`dev.usameje.monotv.debug`), the same debug signing, a version code that is not lower, installed with `install -r`. Never uninstall, never clear data.
   - **If it could wipe the data, do not install it and tell the owner.** If the TV refuses the update, stop there; do not work around it.
   - It is one local measuring build and stays on the owner's TV; it is never published. **It may use `-Powntv.devTools=true`** (owner, 2026-12-22), so the app writes its own times and the scripts can confirm their steps. This is the only exception: no other build that is not debuggable gets the switch.
   - **Movies and Series belong in this comparison too** (owner, 2026-12-22). After their speed fixes many frames are still slow, and it is not known how much of that is only the debug build. Compare these, medians of three runs of the debug build at `2527811` (`docs/vod-performance.md`):

     | Step | Number | Movies | Series |
     | :-- | :-- | --: | --: |
     | First opening | slow frames | 96% | 96% |
     | | p99 | 1,900 ms | 2,000 ms |
     | Hub, hold Down then Up | slow frames | 93% | 92% |
     | | p50 / p99 | 150 / 600 ms | 200 / 650 ms |
     | | frames in about 22 s | 134 | 117 |

     Measured with `tools/timing/vod_timing.py`, the same steps and runs.
2. **Holding a key** gives about 19 frames a second in the grid today, in the debug build. Compare the new page with the same script, `tools/timing/live_timing.py`, and the same kind of build. The script knows the log lines of today's page (`live_focus_step`, `live_category`, `live_preview`), so the new page has to write them too, or the script changes with it.
3. **Measure a really large category too** (thousands of channels). The baseline covers only 26 and 13; All channels was only scrolled, not timed from the choice to the first rows.
4. **Repeat the steps of section 10** on the new page and compare with the baseline and the targets in section 7.

### The spec's "Live TV" section

Complete in `prime-ux-spec.md` since 2026-12-23. §3's "Not migrated yet" note still names Live's sort, day and upcoming-programme menus, because they are old popups.

---

## 9. Core and DB changes, risks, questions

### Done so far, and where it differs from the plan

- **Stage 1 and 2 are built**; tested on the TV by the owner.
- *To confirm in stage 2:* Settings → Customize lists every entry of a category, headings too, and saving a name there (even the same one) makes the entry a channel again. Read in the code, to be seen on the TV.
- Entries without a category are never headings: Customize cannot list them, so there would be no way back.
- The current page shows a heading as a title line in the guide list. The old interface (switch "New interface" off) still shows them as channels; its CH+/- skips them.
- A profile switch also stops what plays when the profile changes without the profile picker.
- `LiveCategoryMemory`'s default is a setting shared with mobile: stage 3 changes it for TV only, so mobile stays as it is.

- **Fixes after the first TV test (2026-12-22):** the lock per visit (section 5), badges from the category (gone again, 3.6) and plain letters (3.2), Start and Back (section 4), and the slowness below. `prime-ux-spec.md` section 5 has the same Back rule.

### Stage 3 as built (2026-12-22; tested on the TV by the owner)

**Why the first opening of Live froze** (from reading the code, not measured):

| Work in the first seconds | How sure | In the new page |
| :-- | :-- | :-- |
| The page built the settings screen's whole view model on the main thread, to read three values | high: the same call was a third of the sampled first opening of Movies and Series | gone, `MonoBrowseSettings` |
| 1.2 s after the start the old guide's list was read: every channel, filtered, matched and sorted. The new interface never shows it | high that it ran, medium for its share: mostly off the main thread, but it competes for processor, memory and database | skipped in the new interface |
| Six guide rows at once, each with its own guide read, drawn cells and measured text | medium | the guide is composed only behind `TV guide`; cards share one read |
| The player and its video surface were built while the rows were being laid out | medium | only after the first cards are there and 300 ms have passed. Building the player itself still runs on the main thread |

**Where it differs from the plan**

- **Home** came with stage 4 (below). "Remember last category" is off by default on the TV already; a backup only carries it when the user had set it.
- **Search** came with stage 4 (below).
- **Up to 2,000 rows in memory** instead of 400. When rows above are dropped, their headings and hidden channels are unknown again and every card below changes its column. A list entered up to about 1,400 rows down is therefore read from its top.
- **The focus fault** was what section 8 suspected: rows dropped from memory. They are read again first and focus waits for them (`enterGrid`).
- **`TV guide`** opens the old grid with its own category list; Back closes it to the card of the same channel.
- `LivePreviewPolicy` holds the texts' rules; the checks for the player, downloads and recordings are in the view model. Multiview is not checked separately.

**For the measuring round:** the log lines are the same, but a `row` is now a card's place, so one press down adds 6; a category is chosen with OK in the picker only; Down from the tabs lands on the category pill. The script needs these steps changed.

### Stage 3, second round (owner, 2026-12-22; tested on the TV by the owner)

After the first TV test the owner changed the page: section 2 and the table in section 4 are the new state.

- The list at the start side and the hero's buttons are gone; `LivePillRow` and the shared `MonoVodCategoryPicker` took their place. The picker's new behaviour (opens in the middle, arrows, names never cut) holds for Movies and Series too.
- **Cards are 96 dp tall, not 84:** a 32 dp logo and two lines at the smallest text size do not fit in less.
- **All channels** still shows a heading that has a category's name: there it tells the parts of a long list apart.
- `LivePageEffects` opens a picked category only once the panel is closed, so the panel's window cannot take focus back from the cards.
- The full-screen failure message has its new look (spec, player section). Its reasons, buttons and keys did not change.

### Stage 6, part 1 as built (2026-12-22; tested on the TV by the owner)

- **Headings are left out of the guide**, so every row has the same height; their places still count, so the switch finds the same channel among the cards.
- **`Match guide`** opens the existing match window for the channel used last in that list, else its first. Auto-match with review is part 2.
- **"Go to day"** also reaches days before the two hours the timetable reads: the window grows to that day.
- **A favourite** has no heart in the timetable's channel cell (logo, name, badge only).
- **A guide that arrives while the user walks** fills the rows at once; which group a channel is in is asked again when the list is opened the next time. Only a list without any guide is split again at once.
- No database change: `LiveRowDao` only reads.

### The guide, second round (owner, 2026-12-22; tested on the TV by the owner)

- **Why the timetable was empty:** the stored guide had ended days before, and the new grouping looked only at stored programmes, while the old guide went on with each provider's short guide. Not a fault in reading the stored guide. Now such channels stand in the timetable (3.4) and fill as in section 7.
- **Refresh:** opening the guide also looks whether a feed's stored guide has ended, and starts the usual refresh when the feed's own Auto refresh setting is due (`AutoRefresh.guideOpened`), once per feed and app start. `Off` and `At start` stay what they say. A feed nobody chose anything for refreshes every 24 hours, on TV and mobile (`EpgRefresh.DEFAULT`, stage 4); a stored choice, also `Off`, stays.
- **More room under the pills:** they begin at 35% instead of 47.5%. At 100% zoom, with the size of 2026-12-23: 2 whole rows of cards, 6 rows of the timetable and 6 categories on the same lines. The grid scrolls by whole rows (`CardRowsScrollSpec`), where focus used to stand in the middle with a part of a row above and below it. The hero's description has 2 lines, fewer when room is short, and the preview's gradient follows (`LiveScrim`, held to 4.5:1 by a test).
- **Hint bar:** the caps are quieter and smaller, on one baseline with their words; `MonoKeyHint` moved to ui-shared, where it is drawn and measured in Arabic and English. A cap in a right-to-left language now reads that way.
- **Message for a channel that does not play:** a filled circle with a large exclamation mark instead of the small triangle; name and quality badge share one centre line. Both parts are in ui-shared (`MonoFailureParts`) and drawn there in Arabic and English.
- **Match window:** normal spacing under the title; `Current match:` and its value stand on a line of their own, the value as its own text (`MonoMatchSummary`).

### Measured on the Fire TV (2026-12-22)

`LiveTimesTest` in `core/`, run through the test APK: 20,000 invented channels, 200 categories, database in memory, debug build. Medians.

| Part | At `6cc8016` | After stage 2 | Now |
| :-- | --: | --: | --: |
| One row's guide judged (120 programmes) | not done | 12.5 ms | 4.5–5.8 ms |
| One decorated name, first read | 0.19–0.23 ms | 1.56 ms | 1.03 ms |
| One name with a tag, first read | 0.17 ms | not measured | 0.55 ms |
| Heading query | not there | 0.24 s | 0.23–0.28 s, unchanged |
| First page of a category | not measured | 13 ms | 12–17 ms, unchanged |
| Category reads of one gate check (3) | not measured | 11 ms | 10–14 ms, unchanged |

What counted most is where the first two ran: on the main thread, the guide of every visible row again on each focus step. They now run off it, once per read. Whole-page times (category chosen → first rows, focus step, preview start) are only in the log so far; the baseline in section 10 reads them.

New log lines (`adb logcat -s OwnTVPerf`): `live_category`, `live_focus_step`, `live_preview`, `live_preview_playing`, `heading_query`.

### Core changes

- New: `PlaybackGate`, `ChannelHeadings`, `ChannelDisplayName`, `CategoryLabels`, `GuidePlausibility`, `GuideSourceFilter`.
- New read-only queries: heading candidates, ids with guide keys per category, recently watched channels per category. No new index planned; checked with the query plan in stage 3.
- Mobile keeps its behaviour in all stages. The guide switch reaches it through the shared readers, but it is on by default and gets no mobile setting now.

### DB change (approved, stage 7 only)

`sources.useProviderGuide INTEGER NOT NULL DEFAULT 1`, migration **63 → 64**. It only adds a column and is the same pattern as "Ignore connection limit". It also goes into the backup file; an old backup without it means "on".

The alternative without a migration is a list of playlist ids in the app settings. It would need its own clean-up when a playlist is deleted and its own id mapping in backup and local sync, so it can go wrong in more places.

**Real picture quality (3.6):** no further schema change is needed. The channels' sizes go into the existing table `video_resolution` with the content type `LIVE`. The migration test also checks that the rows of that table survive.

### Risks

| Risk | Answer |
| :-- | :-- |
| The gate touches every way to play | First stage, alone, with its own TV test |
| A real channel taken for a heading | Strict rule, the category check, seven reasons to stay a channel, rename as a way back |
| Paging and headings: the last page is not known, so a heading can stand above nothing | Accepted: two titles in a row, harmless |
| Restoring focus deep in a huge list | Pager starts at the position; tested with 20,000 rows |
| Preview on a playlist with one connection | `LivePreviewPolicy` also checks running recordings and Multiview, not only the player and downloads |
| The old UI shares both view models until Task 16 | No function is removed from them here |
| Two playlists with the same guide address | Rule in 3.5, unit-tested |

### Where the task and the current rules differ

1. Spec §3 gives compact list rows a solid light fill in focus; outline only for cards and timetable cells (decision 1).
2. The current list has **Catch-up**; it is kept (decision 2).
3. `AGENTS.md` says one TV install at the end of a task; your stages need one per stage. I follow your prompt.
4. `AGENTS.md` wants new screen logic in a shared place, and mobile is out of scope: rules go to core, page state stays in `tv/`.

### Stage 4 as built (2026-12-23; tested on the TV by the owner)

- **Home** (`LiveHomePane`, `LiveHomeFocus`, `LiveHomeEffects`): the focused row stands at the top with its title, so the next one shows a useful part or nothing. Nothing about it is stored: which lists were watched comes from the watch history, no table and no schema change.
- **Zapping from Home** goes through the 20 channels of the row the channel was started from.
- **A locked category closes** when Home is opened, as when any other category is.
- **Down from the tabs** goes to the Home pill while Home is on show, and to the Search pill in a search.
- **Search** (`LiveSearch`, `LiveSearchPane`, `LiveChipFocus`; `LiveSearchRows` in core): the ids of all results are read once, the channels page by page. Channels found by the user's own name stand first. Hidden categories are not searched, as in All channels. A category is found by its shown name and by its label (`AR`).
- **A search closes a category the PIN had opened**, as Home does: Back then shows its lock.
- **CH+ and CH-** from the results go through up to 100 of them to each side.
- The old page's filter is cleared when this page opens, because here nothing would show it.

### Stage 7 as built (2026-12-23; tested on the TV by the owner)

- **`GuideSourceFilter`** gives the ids of the guide stores that are left out: a switched-off playlist's own store, its archive store, and each feed whose address belongs only to switched-off playlists. Every guide query takes that list and has no default for it, so a new reader cannot forget it.
- **Readers:** now and next, the timetable and its groups, Home and search on Live, the old guide, player, details, global search, Sports, guide logos, matching (suggestions and automatic), filling a short or past guide, automatic refresh, recording rules, and the same places on mobile.
- **Left out on purpose:** what keeps the stored rows (they must be there when the switch goes back on), the EPG sources pages with their counts and `Sync now` (the user asks for that feed), reminders and recordings already made, backup.
- **A guide added by hand with the same address as the playlist's own** cannot be told apart from it and counts as the playlist's.
- **Changing the switch** empties the now/next caches and an open page reads again.
- **A sync wrote the whole playlist row back** and so could undo a switch changed while it ran. It now writes only the guide address it found.
- Backup format 31 carries the switch. An old file means on, or the present value for a playlist that is already there.

### Stage 8 as built (2026-12-23)

- Deleted: `MonoToolPill`, `MonoLiveBadge`, `MonoTagChip`, `MonoSwitchTrack`, the text `live_future_programme_title`, unused imports. The rest of the old page's files went with stages 3 to 6.
- `LivePerf` stays for the measuring round. The old screens and all they use stay until Task 16.

### What is left

- **Stage 5:** built on 2026-12-23 (gaps 1, 2, 3 and 11), not yet tested on the TV by the owner.
- **Stage 6, part 2:** gaps 5, 6 and 7, after v0.2.0, see ROADMAP.

### Decisions (owner, 2026-12-22)

| # | Decision |
| :-: | :-- |
| 1 | Outline only for cards and timetable cells. Buttons, pills, tabs and side-panel rows stay solid |
| 2 | Catch-up stays, after All channels, only when a playlist has an archive |
| 3 | Migration 63 → 64 (`sources.useProviderGuide`, default 1), in stage 7 only |
| 4 | Switch off = only that playlist's own guide is hidden |
| 5 | A programme longer than 8 hours is not believed |
| 6 | Timetable: one shared row at the end for channels without a guide, loaded lazily |
| 7 | Live opens on Home after an app start, or in the guide when that is the saved view (2026-12-23); "Remember last category" off by default (section 4) |
| 8 | No "Recently added" |
| 9 | Headings: half-or-more rule, minimum of 8 entries (below it only a strong frame, 3.1), refresh after every change named in 3.1. If Customize does not list heading entries, stop and report |
| 10 | Before stage 3: performance baseline of the current page, with a short list of steps for the owner |
| 11 | Real quality (3.6): the badge shows only the measured quality, never a name's or category's (2026-12-23); badge and Sources show the best quality this TV can really play, not what the stream offers beyond that |
| 12 | Real quality: stored after 10 seconds, a smaller size only after 30 |
| 13 | Real quality: Multiview tiles count too; "8K" only when it is measured |
| 14 | Real quality: not in the backup file; the phone's Sources list may use it, without a new design |
| 15 | The one local comparison build (of the measuring round, decision 17) may use `-Powntv.devTools=true`; it stays on the owner's TV and is never published |
| 16 | A Live preview that cannot play says why in one short line, never with a URL or playlist name; focusing the channel again tries again (stage 3) |
| 17 | No performance measurements until all page rewrites are finished; then one round for everything, the comparison with a build that is not debuggable included. Until then the pages only keep their `OwnTVPerf` lines working |
| 18 | Live has one row of pills and the shared category picker instead of a list at the start side; the hero has no buttons |
| 19 | Only OK opens a category; moving never opens or loads one |
| 20 | Home is the first pill; the timetable uses the same pill row. Home belongs to neither view and never changes the saved one (2026-12-23) |
| 21 | The guide is a second view of the page with the same hero and pills, an always open category list and rows of one height; the pill `Channels` leads back |
| 22 | The chosen view is saved per profile, channels at first; an explicit opening wins without changing it |
| 23 | Back in the guide goes to now, then to the chosen category in the list (or the pill of Favourites or Recently watched), then to the tabs; it never switches the view |
| 24 | Search covers all channels and the categories, not only the chosen list; its results stand in the cards' place in both views (2026-12-23) |

## 10. Baseline (before stage 3)

**Every timing build needs `-Powntv.devTools=true`**, also for Movies and Series: `./gradlew assembleDebug -Powntv.devTools=true` in `tv/`. Without it the app writes no `OwnTVPerf` times and nothing says so. Debug builds only, never a release build. The one exception is the local comparison build of the measuring round (section 8), which is never published.

### How it is measured

`tools/timing/live_timing.py` sends fixed keys with fixed waits and 10 seconds of silence between steps, so every run is the same. The owner puts the focus on the start position and leaves the remote alone; the TV rule in `AGENTS.md` says what is allowed. The same steps again in the one measuring round after all page rewrites (section 8, decision 17), not after a single stage.

| Start position | Steps |
| :-- | :-- |
| App just started, focus on the For you tab (a fresh start for each run: end the app first) | 1. Open Live, wait 10 seconds |
| Live, All channels chosen, focus on its first channel | 2. Hold Down for 20 seconds, then Up for 10. 3. CH- ten times, one a second. 4a. Category list: hold Down for 10 seconds |
| All channels chosen, focus (no OK) on a large open category whose next one is open too and whose first channel plays and has a guide | 4b. OK. 5. Down 20 times, two a second. 9. Another category and back, three times. 8. Play, 5 seconds, Back, three times. 7. Panel and Back, three times. 6. Ten times towards later |

- Keys are held for real, through the TV's own virtual keyboard. The panel is opened with Menu, not by holding OK, so that no release can choose something in it.
- The log confirms steps 1, 2, 3, 4b, 5, 8 and 9. For 4a, 6 and 7 the app writes no line of its own; only the way back afterwards is confirmed.
- Frame times come from `dumpsys gfxinfo`, reset before each step. A slow frame is one that missed its deadline.
- App start itself is not measured: this TV drops those log lines.

### Baseline of 2026-12-22

`f677f8e`, debug build, Fire TV AFTANNA0, Arabic, three runs. Each cell: median of the runs (worst run).

| Step | Frames | Slow frames | p50 | p95 | p99 |
| :-- | --: | --: | --: | --: | --: |
| 1 First opening of Live | 25 (24) | 92% (92%) | 42 ms (42) | 800 ms (2,450) | 2,800 ms (2,800) |
| 2 Hold Down, then Up | 572 (565) | 98% (98%) | 65 ms (65) | 150 ms (150) | 200 ms (200) |
| 3 CH- ten times | 140 (131) | 80% (85%) | 20 ms (23) | 150 ms (150) | 200 ms (250) |
| 4a Scroll the category list | 522 (521) | 90% (90%) | 19 ms (19) | 24 ms (27) | 28 ms (32) |
| 4b Open a category | 6 (6) | 83% (83%) | 65 ms (77) | 125 ms (150) | 125 ms (150) |
| 5 Down 20 times | 203 (192) | 52% (57%) | 17 ms (17) | 85 ms (89) | 109 ms (125) |
| 6 Ten times towards later | 29 (20) | 62% (62%) | 26 ms (28) | 48 ms (48) | 48 ms (53) |
| 7 Panel and Back | 23 (23) | 96% (100%) | 113 ms (125) | 250 ms (250) | 250 ms (950) |
| 8 Play and Back | 646 (610) | 25% (29%) | 13 ms (13) | 73 ms (73) | 500 ms (850) |
| 9 Change category | 150 (134) | 42% (43%) | 12 ms (13) | 129 ms (133) | 150 ms (150) |

| Time in the app | Step | Median (worst run) | Slowest single one |
| :-- | :-: | --: | --: |
| Category chosen → first rows (26 and 13 channels) | 4b | 245 ms (347) | 347 ms |
| | 9 | 265 ms (275) | 334 ms |
| Key press → the row has focus | 5 | 84 ms (85) | 136 ms |
| while holding, completed steps only | 2 | 57 ms (59) | 327 ms |
| a page further with CH- | 3 | 228 ms (239) | 373 ms |
| Lock and profile checks before a preview | 1 | 28 ms (29) | 29 ms |
| | 5 | 5 ms (6) | 11 ms |
| Preview asked → playing | 1 | 2.07 s (2.15) | 2.15 s |
| | 5 | 0.52 s (0.53) | 0.58 s |

- **Weakest spots:** one freeze of about 2.6 to 2.8 seconds in each first opening, and about 19 frames a second while a key is held in the grid.
- **Against the targets in section 7:** slow frames while scrolling are far above 5%; category → first rows is under 300 ms in the median, not in every single case. The measured categories were small (26 and 13 channels), so a really large one is not covered.
- The first of the three runs of step 1 was the first opening in a process that was already some minutes old. An opening of Live that had been open before: p99 1.1 s, preview playing after 0.97 s (one run).
- There is no such run of `6cc8016`, so these numbers do not say how much faster the page became.
- Step 6 drew 20 frames without a slow one in its second run and 29 in the others; the cause is not known.
- **Likely fault, to be fixed in stage 3** (section 8)**:** in All channels, far down the list, choosing the same category again scrolls to the top, but focus stays in the category list. Probably the first rows were dropped from memory and are not back when focus asks for them. Seen once, from the log.
