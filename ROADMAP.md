# MonoTV Roadmap

> **Status Legend:** `⬜ غير منجز` | `🟡 قيد التنفيذ` | `✅ منجز`
>
> **Agent Workflow Rules:**
> 1. Follow `AGENTS.md`. Current state and the order of the next work: [docs/HANDOFF.md](./docs/HANDOFF.md).
> 2. MonoTV keeps the OwnTV engine (`core/`) and changes the apps on top of it (rules for `core/` in `AGENTS.md`).
>    MonoTV (`tv/`) and MonoTV Mobile (`mobile/`) are **one product**: same screens, same look, same behaviour, adapted to each screen size. Shared UI code lives in `ui-shared/` (created in Task 08).
> 3. For every task in Phases 4, 5 and 6, read [docs/ui-refactor-guide.md](./docs/ui-refactor-guide.md) first. Its rules win over anything you would otherwise do.
> 4. **Design gate:** tasks marked 🎨 must not start until an approved mockup exists in `docs/design/` for that screen. If it is missing, stop and say so.
> 5. Device testing: see `AGENTS.md`.

## Versioning

Everything before the new interface is a `0.x` release, and **`v1.0.0` is the first stable release with the new UI on TV and mobile**.

| بعد المرحلة | الإصدار |
| :-- | :-: |
| Phase 0 — جاهزية النشر وأول رفع للكود | `v0.1.0` |
| Phase 1 — الهوية والتصليحات | `v0.2.0` |
| Phase 2 — الأداء | `v0.3.0` |
| Phase 3 — تقييمات IMDb والفلترة | `v0.4.0` |
| Phase 4 — واجهة التلفزيون الجديدة (خلف المفتاح) | `v0.5.x` |
| Phase 5 — واجهة الموبايل الجديدة | `v0.6.x` |
| Phase 6 — التحويل والإصدار | **`v1.0.0`** |

- **Released so far:** `v0.1.0`, `v0.1.1`, `v0.1.2`, `v0.2.0` (2026-12-23), which already holds the new TV interface, `v0.2.1` (2026-12-23, TMDB trending and lists on the Movies and Series pages) and `v0.2.2` (2026-12-24, TMDB posters first, metadata language without a restart, IBM Plex Sans Arabic for subtitles, Stalker next season), so the numbers in the table are behind the phases.
- Fixes between phases bump the patch number (`v0.5.1`, `v0.5.2`, …).
- Publish `0.x` versions as normal GitHub Releases, **not** pre-releases: the in-app updater skips pre-releases.
- `versionCode = MAJOR*10000 + MINOR*100 + PATCH` keeps working (`v0.1.0` → `100`, `v1.0.0` → `10000`), so every update installs over the previous one.

## Phase 0 — Public-Ready Baseline

> MonoTV is used by other people with their own sources. It must cost nothing to run, need no support, and depend on no service that belongs to someone else.

| # | الميزة / التحسين | ملف البرومبت | يعتمد على | الحالة |
| :-: | :--- | :--- | :-: | :-: |
| 00 | تجهيز أول نسخة عامة: الإصدار 0.1.0، بدون Worker مشترك، مفاتيح TMDB وOpenSubtitles من المستخدم، فك الاعتماد على خدمات OwnTV، README | [00-public-baseline.md](./docs/prompts/00-public-baseline.md) | — | ✅ منجز |

## Phase 1 — Branding & Quick Fixes

| # | الميزة / التحسين | ملف البرومبت | يعتمد على | الحالة |
| :-: | :--- | :--- | :-: | :-: |
| 01 | تركيب اللوغو النهائي: أيقونة وبانر ثابتين للـ launcher، ولوغو جوّا التطبيق بلون الثيم، وحذف منتقي الأيقونات الميت | [01-logo-firetv-banners.md](./docs/prompts/01-logo-firetv-banners.md) | — | ✅ منجز |
| 02 | تنظيف شاشة الـ About وتحديث النصوص والاعتمادات | [02-about-screen-cleanup.md](./docs/prompts/02-about-screen-cleanup.md) | — | ⬜ غير منجز |

## Phase 2 — Foundations: Audits & Performance

| # | الميزة / التحسين | ملف البرومبت | يعتمد على | الحالة |
| :-: | :--- | :--- | :-: | :-: |
| 07 | تقرير بنية الواجهة: فصل الواجهة عن المنطق (بدون تعديل) | [07-ui-architecture-audit.md](./docs/prompts/07-ui-architecture-audit.md) | — | ✅ منجز |

## Phase 3 — IMDb Ratings & Filtering

| # | الميزة / التحسين | ملف البرومبت | يعتمد على | الحالة |
| :-: | :--- | :--- | :-: | :-: |
| 05 | دمج تقييمات IMDb محلياً (Zero-RAM Streaming + SQLite) مع تسمية تقييم مونوكروم — ترحيل Room 59→60 ومحلّل خلفي لمعرّفات IMDb يعمل بمفتاح المالك فقط | [05-imdb-local-ratings.md](./docs/prompts/05-imdb-local-ratings.md) | 08c | ✅ منجز |
| 06 | فلترة وترتيب الأفلام والمسلسلات حسب التقييم عبر SQLite | [06-rating-filter-sort.md](./docs/prompts/06-rating-filter-sort.md) | 05 | ✅ منجز |
| 23 | Built-in TMDB key: metadata works with no setup (own key optional, backoff on 401/429), remove the TMDB Worker route, TMDB credit and privacy line in About | [23-tmdb-builtin-key.md](./docs/prompts/23-tmdb-builtin-key.md) | — | ✅ منجز |

## Phase 4 — UI Refactor on TV (Google TV–style experience)

> MonoTV gets its **own Google TV–style experience**, not OwnTV's look: new navigation (top tabs instead of the side dock), new design system and new screens, on top of the OwnTV engine. Existing screens are **restyled in place** (they already have the right structure: Home has a hero and rows, Search uses FTS). Only the new top-tab navigation shell is built next to the old dock, behind a setting (`New interface`, off by default), until the cutover in Phase 6.

| # | الميزة / التحسين | ملف البرومبت | يعتمد على | الحالة |
| :-: | :--- | :--- | :-: | :-: |
| 08 | وحدة التصميم المشتركة `ui-shared/` (الألوان والثيمات والخط والـ tokens) | [08-design-system-components.md](./docs/prompts/08-design-system-components.md) | 07 | ✅ منجز |
| 08c | مكوّنات التلفزيون ونظام الفوكس و`MonoLogo` وتسمية التقييم والمنسّقات المشتركة ومعرض المكوّنات للتطوير | [08c-tv-components-gallery.md](./docs/prompts/08c-tv-components-gallery.md) | 08 | ✅ منجز |
| 08b | رفع الطبقات العامة خارج `OwnTVShell` (المشغّل الكامل و`AudioPlayerHud` والنوافذ العامة وحوار الخروج وتنسيق البث والـ EPG) فوق حدود الهيكل — إعادة هيكلة فقط دون تغيير مرئي أو سلوكي | [08b-hoist-global-overlays.md](./docs/prompts/08b-hoist-global-overlays.md) | 08 | ✅ منجز |
| 09a | 🎨 التبويبات العلوية فوق الشاشات الحالية، في نسخ الـ debug فقط خلف مفتاح | [09-navigation-shell.md](./docs/prompts/09-navigation-shell.md) | 08b, 08c | ✅ منجز |
| 09b | 🎨 إكمال هيكل التنقل: المفضلة والسجل في المكتبة، صفحة البروفايل، قواعد الإخفاء (إعداد «الواجهة الجديدة» للإصدار أُضيف في 10b، ولون الساعة يُحذف مع الهيكل القديم في المهمة 16، و«تذكّر آخر تبويب» أُلغي لأن إعداد بدء التشغيل يحدد أين يفتح التطبيق) | [09-navigation-shell.md](./docs/prompts/09-navigation-shell.md) | 09a | ✅ منجز |
| — | مهمة تنظيف صغيرة | — | 09b | ✅ منجز |
| — | حذف Jellyfin من التلفزيون والجوال و`core` والمشغّل. Merged and tested on the TV (PR #12). (حذف Stalker أُلغي: Stalker يبقى مصدراً مدعوماً) | — | 09b | ✅ منجز |
| 24a | Provider data normalization, first step: normalized fields stored next to the raw ones, rule version and background rebuild (migration 58→59, with test), rules unchanged, debug sample export. Replaces "Clean provider titles for display". | [normalization-plan.md](./docs/normalization-plan.md) | — | ✅ منجز |
| 24b | Fix the title rules (years like `1917` and `Blade Runner 2049`, `NCIS:`-style titles, `IT`, Arabic/Turkish/German tags), one shared rule list, scorer fix, real tests | [normalization-plan.md](./docs/normalization-plan.md) | 24a | ✅ منجز |
| 24c | Read provider fields safely: year, release date, TMDB id, backdrop, original name, container | [normalization-plan.md](./docs/normalization-plan.md) | 24a | ✅ منجز |
| 24d | Identity: validated provider TMDB id, title+year+type match with a confidence limit, overrides win, old matches re-checked on focus (needs Task 23 merged first) | [normalization-plan.md](./docs/normalization-plan.md) | 24b, 24c, 23 | 🟡 قيد التنفيذ (validated `providerTmdbId` direct lookup merged; `0.8` no-year score cap and lazy re-validation of old matches deferred to post-UI polish) |
| 24e | One matcher for Trending, search, EPG and subtitles (Arabic letter folding; FTS decision) | [normalization-plan.md](./docs/normalization-plan.md) | 24b | ✅ منجز |
| 24h | Series versions (whole-show choice, episodes of the chosen version) | [normalization-plan.md](./docs/normalization-plan.md) | 24g | ⬜ غير منجز |
| 24i | Channels: one channel key shared by names, quality variants, EPG and Sports | [normalization-plan.md](./docs/normalization-plan.md) | 24h | ⬜ غير منجز |
| 10 | 🎨 الشاشة الرئيسية الجديدة "For you" في هيكل التبويبات العلوية (10a: الصفحة في نسخ الـ debug؛ 10b: مفتاح الإصدار). التصميم = مكوّنات 08c وقسم "TV home page" في الدليل، بدون ملف mockup. تأتي قبل 24d و24f–24i | [10-home-for-you.md](./docs/prompts/10-home-for-you.md) | 09b, 23, 24a–24e | ✅ منجز |
| 11 | 🎨 صفحة تفاصيل الفيلم والمسلسل | [11-details-screen.md](./docs/prompts/11-details-screen.md) | 09b | ✅ منجز |
| 12 | 🎨 تصفح الأفلام والمسلسلات مع الفلاتر | [12-movies-series-browse.md](./docs/prompts/12-movies-series-browse.md) | 06, 11 | ✅ منجز |
| 13 | 🎨 البث المباشر: شبكة الـ EPG وقائمة القنوات فوق المشغّل بالشكل الجديد | [13-live-tv-epg.md](./docs/prompts/13-live-tv-epg.md) | 09b | ✅ منجز |
| 14 | 🎨 البحث الشامل | [14-search.md](./docs/prompts/14-search.md) | 09b | ✅ منجز |
| 15 | 🎨 الإعدادات والبروفايلات وشاشة About بالشكل الجديد | [15-settings-profiles.md](./docs/prompts/15-settings-profiles.md) | 09b | ✅ منجز |
| — | 🎨 Category UI and Movies/Series hub redesign: category strip and All categories with count badges, shared MonoSidePanel (All categories, Filter & sort, Hold-OK, grid Search), vote floor on every Highest-rated sort, History in Library only, My List row on the hubs, session-only IMDb filter, Level 2 grid on the hub's hero/card components, shared Back/focus restore (PR #5) | — | 12 | ✅ منجز |
| — | 🎨 Details page rewrite (Prime skeleton, MonoTV identity: hero with actions, More overlay, tech badges, episode/related/cast rows). Spec §5.5 | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | 12 | ✅ منجز |
| — | 🎨 Live rewrite: channel-first Live page, the guide as its second view, Home and search, one shared check before anything plays, "Use the provider's guide" switch (database 63→64). Merged and tested on the TV. Left for later: stage 5 and stage 6 part 2 of the plan (PR #9) | [live-rewrite-plan.md](./docs/live-rewrite-plan.md) | 13 | ✅ منجز |
| — | 🎨 Last gaps of the new TV interface, before the old one is removed: move, move to category, external player and Multiview for channels, move and restore categories, hub rows that follow hidden and renamed titles, progress bars on grid posters; the guide without its category pill, new poster sizes and 100% zoom at the size of the former 90%. Merged and tested on the TV (PR #10) | [old-ui-removal.md](./docs/old-ui-removal.md) | Live rewrite | ✅ منجز |
| — | Filter & sort rewrite from scratch (why "All" is slow: `docs/vod-performance.md`): one query builder for every sort and filter (IMDb minimum, category, custom, search, favorites); fixes the two known sort issues. Done together with 24f and 24g, after the core package move, starting with a speed measurement. | — | Details page rewrite, v0.2.0 release, core package move | ⬜ غير منجز |
| 24f | Movie versions: grouping layer, version choice and "Separate" (user data in backup and local sync), title-level favourites/history/resume (migration 60→61, with test). Done together with 24g and the filter & sort rewrite, after the core package move; starts with a speed measurement. | [normalization-plan.md](./docs/normalization-plan.md) | 24b, 24d, core package move | ⬜ غير منجز |
| 24g | Movie versions on the movie page: version list, Play rules, Versions button (TV first) | [normalization-plan.md](./docs/normalization-plan.md) | 24f, together with the filter & sort rewrite | ⬜ غير منجز |
| — | 🎨 New popups, part 1: one spacing scale, a more see-through background, category lists in one look, Hold-OK panels of at most 5 rows a page with joined rows, the last old menus of the new pages as side panels, the film and series error screen in plain words. Merged and tested on the TV (PR #13). | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | — | ✅ منجز |
| — | 🎨 New popups, part 2 (temporary): the old StagePopup windows take the look of the new popups from one place; their contents are unchanged. Merged (PR #13), not yet looked at one by one on the TV. | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | part 1 | ✅ منجز |
| — | 🎨 New popups, part 3a: the general windows with icons and explaining lines (exit, reminder, adding and syncing a source, scheduling and catch-up times, move, folders, typing a name, update), and one icon set. Not yet tested on the TV. | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | part 2 | 🟡 قيد التنفيذ |
| — | 🎨 New popups, part 3b: a real redesign of the contents of the remaining StagePopup windows, with the rewrite of their pages (settings, setup, profiles, sports, files, customize). | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | part 3a | ⬜ غير منجز |
| 10e | 🎨 Hold-OK side panel on For you and Search cards, with "Remove from Continue watching" (one panel, same action order as Movies/Series). Spec §5.4 | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | 12, 14 | ⬜ غير منجز |
| 10c | 🎨 For you: numbered Top 10 (from the Trending data, hidden below 5 matches) and a local "Because you watched" row (reuses the Similar readers). Spec §5.2 | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | 10e | ⬜ غير منجز |
| 10d | 🎨 For you: "My List" row of favourite movies and series (view over existing favourites, no new table); Library keeps the full lists. Owner approved; extends Task 10's row list. Spec §5.2 | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | 10c | ⬜ غير منجز |
| 14b | 🎨 Search: trending titles you have when the query is empty. Spec §5.8 | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | 10d | ⬜ غير منجز |
| 26 | 🎨 VOD player: skip button, next-episode card and controls restyled with Mono tokens and `MonoText` (looks only, behaviour unchanged). Spec §5.7. The last episode of a season moves to the next season without a next-episode card. `PlayerHud.kt` and `PlayerHudChrome.kt` are over 600 lines; split them in the rewrite. | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | 14b | ⬜ غير منجز |
| 25 | Later: "Collections" row on movie details (TMDB `belongs_to_collection`; needs a `core/` metadata and database change, with test). Spec §5.5 | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | 24d, 26 | ⬜ غير منجز |
| 04a | تقرير أداء للأجهزة الضعيفة (بدون تعديل) | [04a-performance-audit.md](./docs/prompts/04a-performance-audit.md) | 15 | ⬜ غير منجز |
| 04b | تنفيذ أهم تحسينات الأداء من التقرير | [04b-performance-fixes.md](./docs/prompts/04b-performance-fixes.md) | 04a | ⬜ غير منجز |
| — | Later: typing from the Fire TV phone app while our own search keyboard is open, as Prime Video does (Latin letters only there). Spec §3, "Search window". | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | — | ⬜ غير منجز |
| — | Live, player rewrite: an "On now" row under the live player, as Prime has. | [live-rewrite-plan.md](./docs/live-rewrite-plan.md) | player rewrite | ⬜ غير منجز |
| — | Live, the rest of the guide after v0.2.0: day sheet, matching with review, older catch-up, catch-up player choice, cancel recording. | [live-rewrite-plan.md](./docs/live-rewrite-plan.md) | v0.2.0 release | ⬜ غير منجز |
| — | First-run setup: choose which categories to load, with Skip. | — | — | ⬜ غير منجز |
| — | 20 own profile avatars, together with the profiles rewrite. | — | profiles rewrite | ⬜ غير منجز |
| — | 🎨 Later: hub rows with the newest films and series of Apple TV+, Prime Video and HBO Max, built like "New on Netflix" (PR #15), only titles the playlists hold. To check then: differences by country, and that the JustWatch credit on the About page (since v0.2.1) still fits. The owner chooses the services (proposal, not decided). | — | PR #15 | ⬜ غير منجز |
| — | Hidden list in Library: one list of hidden movies, series and channels per profile, with Show again in one press (today only via Settings → Customize → type → category → filter Hidden). | — | — | ⬜ غير منجز |

## Phase 5 — Mobile App (same experience on phone sizes)

> Each task brings the matching TV screens to MonoTV Mobile with the same data, ViewModels and behaviour, adapted for touch, portrait and landscape.

| # | الميزة / التحسين | ملف البرومبت | يعتمد على | الحالة |
| :-: | :--- | :--- | :-: | :-: |
| 18 | 🎨 مكوّنات الموبايل وهيكل التنقل السفلي الجديد والشاشة الرئيسية | [18-mobile-shell-home.md](./docs/prompts/18-mobile-shell-home.md) | 08, 09b, 10 | ⬜ غير منجز |
| 19 | 🎨 صفحة التفاصيل وتصفح الأفلام والمسلسلات على الموبايل | [19-mobile-details-browse.md](./docs/prompts/19-mobile-details-browse.md) | 11, 12, 18 | ⬜ غير منجز |
| 20 | 🎨 البث المباشر والمشغّل على الموبايل (قائمة بالطول، EPG بالعرض) | [20-mobile-live-player.md](./docs/prompts/20-mobile-live-player.md) | 13, 18 | ⬜ غير منجز |
| 21 | 🎨 البحث والإعدادات والبروفايلات على الموبايل | [21-mobile-search-settings.md](./docs/prompts/21-mobile-search-settings.md) | 14, 15, 18 | ⬜ غير منجز |

## Phase 6 — Cutover & Release

| # | الميزة / التحسين | ملف البرومبت | يعتمد على | الحالة |
| :-: | :--- | :--- | :-: | :-: |
| 15b | 🎨 Design system consolidation: one source for tokens (spacing, type, colours, shapes), shared control text style, icon set, and reusable components (buttons, chips, keys, badges, hero facts, cards). Remove per-screen copies of the same rules; add a component preview catalogue and screenshot/centering tests; move tv test deps if needed. | — | — | ⬜ غير منجز |
| 15b | ↳ One toast for the whole TV app. Merged and tested on the TV (PR #13). | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | — | ✅ منجز |
| 16 | اعتماد هيكل التنقل الجديد على التلفزيون وحذف الـ Dock القديم. **Brought forward:** merged and tested on the TV (PR #11). The report, the owner's decisions (the Resume row goes on TV, among others), the gaps to close first (closed, PR #10) and the commit plan are in [old-ui-removal.md](./docs/old-ui-removal.md). | [16-cutover-remove-old-ui.md](./docs/prompts/16-cutover-remove-old-ui.md), [old-ui-removal.md](./docs/old-ui-removal.md) | 10–15, Details page rewrite | ✅ منجز |
| 22 | اعتماد هيكل التنقل الجديد على الموبايل وحذف القديم | [22-mobile-cutover.md](./docs/prompts/22-mobile-cutover.md) | 18–21 | ⬜ غير منجز |
| 17 | فحص أداء نهائي وإصدار v1.0.0 للتطبيقين | [17-final-performance-release.md](./docs/prompts/17-final-performance-release.md) | 16, 22 | ⬜ غير منجز |

## Known issues

| البند | الحالة |
| :--- | :-: |
| Metadata: in "TMDB + provider" mode the provider wins over TMDB (e.g. English Xtream plot instead of the Arabic TMDB overview). TMDB should win in the selected TMDB language; the provider only fills empty fields. "Provider only" and "TMDB only" stay unchanged. — Resolved: modes relabelled (Provider only / Provider first / TMDB first); TMDB first is the default for fresh installs. Merge logic unchanged. | ✅ منجز |
| Trending: after saving an own TMDB key, "Now trending" stays hidden until a manual full re-sync. It should run only the trending-build step in the background (one unique job). Check that the upstream 400-request limit never limits OWN_KEY / SELF_HOST. — Resolved: TrendingConfigObserver watches metadataConfigFlow and enqueues TrendingRefreshWorker sequentially (with 3 min wait timeout); Mobile Home observes trending_items live; verified OWN_KEY/SELF_HOST are never metered. | ✅ منجز |
| Local sync TV <-> mobile: pairing works and changes are received, but applying them fails with "sync error". | ⬜ غير منجز |
| Mobile MoviePage/SeriesPage: year is hardcoded provider-first. | ⬜ غير منجز |
| Mobile: changing the TMDB language does not call `clearCacheForLanguageChange()` (TV does). | ⬜ غير منجز |
| TV: in-memory `resolvedMeta`/`cachedPosters` are not cleared when the mode or language changes (needs an app restart). Fixed in PR #19 and, for the For you hero, PR #20; confirmed by the owner on the TV. | ✅ منجز |
| Trending: clearing the TMDB key does not hide the Now Trending row until Home refreshes. | ⬜ غير منجز |
| Trending: a kids profile can drop below 4 Now Trending items after adult-category filtering. | ⬜ غير منجز |
| TV subtitles: Arabic subtitles clip at the bottom when using the Readex Pro subtitle font (dots under final `ي` missing; tails of `و`/`ل`/`ي` and drop shadow cut horizontally) because `readex_pro_variable.ttf` declares `hhea`/`sTypo` descent `-250` while Arabic glyphs reach `-473` (and `-787` with tashkeel), and `SubtitleOverlay` clips both at `androidx.tv.material3.Text`'s `CompositingStrategy.Offscreen` layout bounds and at its outer `.clip(RoundedCornerShape(8.dp))`. | ✅ منجز |
| Check focus restore in today's Home rows. | ⬜ غير منجز |
| `resolveForPlayback` is never called, so a remembered subtitle choice may not be restored. Needs a check. | ⬜ غير منجز |
| Check before the next release: the release build has not been run on a device since Task 08b. — Done: the owner tested the v0.2.0 release build on the TV. | ✅ منجز |
| Check before the next release: the playback parts moved in Task 08b have no unit tests, except player Back. | ⬜ غير منجز |
| Top-tab shell, space still wasted under the bar (left by 09b): Home with a hero and its "Loading your library" note; the full details page and the guide's day page. The long-press menus in Movies, Series and Live, and the guide's pop-up menus, still sit at their old heights. | ⬜ غير منجز |
| TV: the logic of the 2-level Movies/Series browse lives in `tv/` (`MonoVodHubViewModel`), not in a shared place. Move it for mobile (Task 19). The dock shell's screens went with Task 16. | ⬜ غير منجز |
| `core/tools/i18n/check_number_locale.py` is not run by CI and fails: `XtreamCatalogReader.kt:98` formats the release date without `Locale.ROOT`, so an Arabic locale could store it in Arabic digits. Fixed in PR #17; the script is still not run by CI. | ✅ منجز |
| Some screens still format durations directly (Guide, Live, player HUD, Settings); fix in player/Live rewrites. | ⬜ غير منجز |
| Old database upgrade tests from schema v2/v3/v7 fail (`no such column: nameKey`): `MIGRATION_7_8` creates `nameKey` indexes before the column exists. | ⬜ غير منجز |
| Movies/Series: the Highest-rated count badge shows the total, not the count left after the vote floor. | ⬜ غير منجز |
| Shared History code: checked after Task 16, and it stays. `VodQueries.kt` and the History queries serve the History list on mobile, and Live uses its own on both apps. On TV, Movies and Series no longer offer that list; their `MovieViewModel`/`SeriesViewModel` branches only answer a stored "History" choice until the page moves it to All. | ✅ منجز |
| Movies/Series: a custom category's "Date added" sort lists A–Z (the custom-category query only knows A–Z and provider order). | ⬜ غير منجز |
| Movies/Series: search inside a category sorts in provider order instead of the chosen sort (`searchInCategory`). | ⬜ غير منجز |
| Live: the live programme page and the Guide still show raw age codes (`TV-MA`) instead of the age badge (`+18`); fix in the Live rewrite. | ⬜ غير منجز |
| Stalker: auto-next into the next season probably never starts. `SeriesViewModel.continueToNextSeason` finds the finished episode by its stored stream URL, but a Stalker URL is minted per play and never matches; match on the content key instead. Seen in the code, not on the TV. Fixed in PR #18; confirmed on the TV. | ✅ منجز |
| mpv does not recognise the provider's filler clip yet (ExoPlayer only): it plays the clip instead of saying that the provider is not sending the channel. Fix in the player rewrite. | ⬜ غير منجز |
| Both apps are dark only; the remaining light code goes with the old screens. | ⬜ غير منجز |
| Mobile's next-episode card still counts down when auto-play next is off; fix when mobile moves to the new player. | ⬜ غير منجز |

## Maintenance backlog

| البند | الحالة |
| :--- | :-: |
| Every 4–6 months: run the builds with `--warning-mode all`, write a short report of deprecations (Gradle 10 features, `allNetworks`, library warnings) and fix the worthwhile ones in small steps. | ⬜ غير منجز |
| CI: skip `ci.yml` runs when only `docs/**` or `*.md` files change (`paths-ignore`). — Done, together with faster releases. The publish step worked for v0.2.0. | ✅ منجز |
| Backup file: rename `owntv-backup.own` to a MonoTV name, while still reading old `owntv-backup` files. | ⬜ غير منجز |
| EPG accuracy (from `docs/epg-logo-investigation`, details in the investigation report): (1) compare the owner's real feed with `/home/usameje/Work/tools/xtream_check.py epg --xmltv` first; (2) fix what the numbers show, smallest first: let an Xtream playlist use its own `xmltv.php` without the manual "Fill from playlist" step, turn guide auto-refresh on by default, make a feed without UTC offsets (and the short-EPG fallback) use the panel's `server_info.timezone` instead of assuming UTC, prefer the short EPG when the stored guide is older than a day, apply the guide shift to Sports and recording rules, and warn when two channels share one `epg_channel_id`. Needs a plan and tests in `core/`; the owner's playlists and matches must survive. | ⬜ غير منجز |
| Channel logos (from `docs/epg-logo-investigation`): choose the logo automatically in one place (`displayLogoUrl`): the provider logo if it loads and is at least 150 px on its longer side, otherwise a better guide logo matched by the exact `epg_channel_id`, otherwise a clean tile with the channel name (not just the first letter). Cache the result per URL, so no list checks the size twice. Screens that still read `logoUrl` directly (Home live hero, Sports, GlassEffectPage, the player's tuned-channel info, recording and catch-up entries) switch to it. Decide on the numbers from `xtream_check.py logos` before building; no external logo library unless those numbers show many channels left without a usable logo. | ⬜ غير منجز |
