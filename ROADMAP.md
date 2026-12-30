# MonoTV Roadmap

> **Status Legend:** `⬜ غير منجز` | `🟡 قيد التنفيذ` | `✅ منجز`
>
> **Agent Workflow Rules:**
> 1. Follow `AGENTS.md`. Current state and the exact order of next work: [docs/HANDOFF.md](./docs/HANDOFF.md).
> 2. MonoTV keeps the OwnTV engine (`core/`) and changes the apps on top of it (rules for `core/` in `AGENTS.md`).
>    MonoTV (`tv/`) and MonoTV Mobile (`mobile/`) are **one product**: same screens, same look, same behaviour, adapted to each screen size. Shared UI code lives in `ui-shared/`.
> 3. For every task in Phases 4, 5 and 6, read [docs/ui-refactor-guide.md](./docs/ui-refactor-guide.md) first. Its rules win over anything you would otherwise do.
> 4. **Design gate:** tasks marked 🎨 must not start until an approved mockup or Robolectric preview exists in `docs/design/` (or Usame explicitly approves/waives it).
> 5. Device testing: see `AGENTS.md`.

## Versioning

Everything before the new interface on both TV and mobile is a `0.x` release, and **`v1.0.0` is the first stable release with the new UI on TV and mobile**.

- **Released so far:**
  - `v0.1.0`, `v0.1.1`, `v0.1.2` — public baseline, branding, and core foundations.
  - `v0.2.0` (2026-12-23) — new TV interface only (old dock & Jellyfin removed).
  - `v0.2.1` (2026-12-23, PR #15) — TMDB trending and hub lists on Movies and Series.
  - `v0.2.2` (2026-12-24, PRs #17–#22) — TMDB posters first, live metadata language switch, IBM Plex Sans Arabic subtitles, Stalker next season.
  - `v0.2.3` (2026-12-25, PRs #23–#25) — white contrast for dark title logos, `FirstScreenGate` on For you / Movies / Series hubs.
  - `v0.3.0` (2026-12-26) — full player-core refactor (`PlaybackEngine`), ExoPlayer primary for Live & VOD + FFmpeg audio default + hidden mpv fallback logging, Mono Player HUD v2, Live EPG shelf (`On now` / `Info` / `Schedule`).
  - `v0.3.1` (2026-12-26) — bottom-only Live HUD, strict LTR player controls, Live Up/Down fast zap, live frame-preview VOD scrubbing.
  - `v0.3.2` (2026-12-28, PRs #26–#31) — favourite categories, simplified TV player & single channel list, 7 larger posters/row, watched at 90%, Multiview/mini-player/audio-only removed from TV, hero trailers on all slides, Related TMDB enrichment.
  - `v0.4.0` (2026-12-29, PRs #32–#39) — unified TV windows & keyboard, rebuilt Library & Search (with Trending/Recent), automatic channel logos (`iptv-org` → provider → `picons`) & provider badges, instant language switch, full rebuilt TV Settings with Service check & Categories/hidden page, 20 profile avatars, "Who is watching?" start screen.
- Publish `0.x` versions as normal GitHub Releases, **not** pre-releases: the in-app updater skips pre-releases.
- `versionCode = MAJOR*10000 + MINOR*100 + PATCH` (`v0.4.0` → `400`, `v1.0.0` → `10000`).

## Phase 0 — Public-Ready Baseline

> MonoTV is used by other people with their own sources. It must cost nothing to run, need no support, and depend on no service that belongs to someone else.

| # | الميزة / التحسين | ملف البرومبت | يعتمد على | الحالة |
| :-: | :--- | :--- | :-: | :-: |
| 00 | تجهيز أول نسخة عامة: الإصدار 0.1.0، بدون Worker مشترك، مفاتيح TMDB وOpenSubtitles من المستخدم، فك الاعتماد على خدمات OwnTV، README | [00-public-baseline.md](./docs/prompts/00-public-baseline.md) | — | ✅ منجز |

## Phase 1 — Branding & Quick Fixes

| # | الميزة / التحسين | ملف البرومبت | يعتمد على | الحالة |
| :-: | :--- | :--- | :-: | :-: |
| 01 | تركيب اللوغو النهائي: أيقونة وبانر ثابتين للـ launcher، ولوغو جوّا التطبيق بلون الثيم، وحذف منتقي الأيقونات الميت | [01-logo-firetv-banners.md](./docs/prompts/01-logo-firetv-banners.md) | — | ✅ منجز |
| 02 | تنظيف شاشة الـ About وتحديث النصوص والاعتمادات (مراجعة نهائية للتأكّد من عدم بقاء نصوص قديمة) | [02-about-screen-cleanup.md](./docs/prompts/02-about-screen-cleanup.md) | — | ⬜ غير منجز |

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

## Phase 4 — TV Interface, Player Rewrite & Core Catalog

| # | الميزة / التحسين | ملف البرومبت | يعتمد على | الحالة |
| :-: | :--- | :--- | :-: | :-: |
| 08 | وحدة التصميم المشتركة `ui-shared/` (الألوان والثيمات والخط والـ tokens) | [08-design-system-components.md](./docs/prompts/08-design-system-components.md) | 07 | ✅ منجز |
| 08c | مكوّنات التلفزيون ونظام الفوكس و`MonoLogo` وتسمية التقييم والمنسّقات المشتركة ومعرض المكوّنات للتطوير | [08c-tv-components-gallery.md](./docs/prompts/08c-tv-components-gallery.md) | 08 | ✅ منجز |
| 08b | رفع الطبقات العامة خارج `OwnTVShell` فوق حدود الهيكل | [08b-hoist-global-overlays.md](./docs/prompts/08b-hoist-global-overlays.md) | 08 | ✅ منجز |
| 09a–09b | 🎨 هيكل التبويبات العلوية `MonoShell`، قواعد الإخفاء، وحذف Jellyfin (PR #12) وحذف الواجهة القديمة (Task 16, PR #11) | [09-navigation-shell.md](./docs/prompts/09-navigation-shell.md) | 08b, 08c | ✅ منجز |
| 24a–24c, 24e | تطبيع بيانات المزوّد (الترحيل 58→59، قواعد العناوين، حقول المزوّد، مطابقة موحّدة للبحث والـ Trending والـ EPG والترجمة) | [normalization-plan.md](./docs/normalization-plan.md) | — | ✅ منجز |
| 24d | Identity: validated `providerTmdbId` direct lookup merged; `0.8` no-year score cap and lazy re-validation of old matches deferred to `core/` pass | [normalization-plan.md](./docs/normalization-plan.md) | 24b, 24c, 23 | 🟡 قيد التنفيذ |
| 10 | 🎨 الشاشة الرئيسية "For you" + `FirstScreenGate` (PR #24) | [10-home-for-you.md](./docs/prompts/10-home-for-you.md) | 09b, 23 | ✅ منجز |
| 11–12 | 🎨 صفحة تفاصيل الفيلم والمسلسل (Prime UX) + تصفح الأفلام والمسلسلات (Hub + Level 2 Grid + TMDB Lists + 7 posters + Favourite categories) | [11-details-screen.md](./docs/prompts/11-details-screen.md), [12-movies-series-browse.md](./docs/prompts/12-movies-series-browse.md) | 06, 09b | ✅ منجز |
| 13 | 🎨 البث المباشر (Channel-first Live Home + Guide part 1 + `PlaybackGate` + Favourite categories, DB v64) | [13-live-tv-epg.md](./docs/prompts/13-live-tv-epg.md), [live-rewrite-plan.md](./docs/live-rewrite-plan.md) | 09b | ✅ منجز |
| 14, 14b | 🎨 البحث الشامل الجديد على التلفزيون ببطاقات المكتبة + البحث الأخير والـ Trending قبل الكتابة (PR #34) | [14-search.md](./docs/prompts/14-search.md) | 09b | ✅ منجز |
| — | 🎨 إعادة بناء المكتبة بالكامل (My List, History incl. channels, Downloads, Recordings, Files — PR #33) | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | 09b | ✅ منجز |
| 15 | 🎨 الإعدادات الكاملة على التلفزيون، فحص الخدمة، الفئات والمخفيّات، تبديل اللغة بلا ومضة، البروفايلات بـ 20 أفاتار، وشاشة "من يشاهد؟" (PRs #37–#39, v0.4.0) | [15-settings-profiles.md](./docs/prompts/15-settings-profiles.md), [settings-31.md](./docs/design/settings-31.md) | 09b | ✅ منجز |
| — | 🎨 النوافذ العامة الموحّدة ومجموعة الأيقونات الواحدة والكيبورد والتحديثات بالخلفية (part 1–3a, PR #13 & PR #32) | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | — | ✅ منجز |
| 26 | 🎨 إعادة بناء المشغّل بالكامل (`PlaybackEngine`، ExoPlayer أساسي + FFmpeg Audio + `MpvFallback`، Mono Player HUD v2، رفّ المباشر `On now`، القائمة الموحّدة، المعاينة الحيّة للـ scrub — v0.3.0–v0.3.2, PR #29 & #36) | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | 13 | ✅ منجز |
| — | 🎨 شعارات القنوات التلقائية (`iptv-org` → المزوّد → `picons`) وشارات بادئات المزوّد (PR #35) | — | 13 | ✅ منجز |
| — | 🎨 **قسم الرياضة الجديد على التلفزيون (Prime Sports style فوق `MonoShell`):** `core/sports/` و`ui-shared/sports/` منجزين؛ المرحلة 3A قيد المراجعة البصرية عالتلفزيون، وتبقى المرحلة 3B (صفحة الدوري والترتيب، التفاصيل، الفريق، التقويم، الفلاتر) على `feature/sports-redesign` | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | 15 | 🟡 قيد التنفيذ |
| — | 🎨 الإعداد الأولي (First-run setup): اختيار الفئات عند إضافة قائمة مع `Skip` وتجميع البادئات الواضحة | — | 15 | ⬜ غير منجز |
| — | 🎨 بقايا `StagePopup` (part 3b) ومشغّل الموسيقى (مراجعة ما تبقّى بعد الرياضة والإعداد الأولي) | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | Sports, Setup | ⬜ غير منجز |
| — | دليل التلفزيون الجزء 2 + مصادر XMLTV خارجية: زر اليوم الواحد، المطابقة التلقائية مع المراجعة، Catch-up لأيام أقدم، تأكيد إلغاء التسجيل عالتلفزيون، ومصادر XMLTV قانونية مباشرة | [live-rewrite-plan.md](./docs/live-rewrite-plan.md) | 13 | ⬜ غير منجز |
| 10e | 🎨 توحيد قائمة Hold-OK على For you (مع إزالة من Continue watching) بنفس ترتيب Movies/Series | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | 12, 14 | ⬜ غير منجز |
| 10c | 🎨 For you: صف Top 10 المرقّم (يُخفى تحت 5 عناصر) وصف محلي «لأنك شاهدت» | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | 10e | ⬜ غير منجز |
| 10d | 🎨 For you: صف «قائمتي» للأفلام والمسلسلات المفضّلة | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | 10c | ⬜ غير منجز |
| 25 | لاحقاً: صف "Collections" بصفحة تفاصيل الفيلم (TMDB `belongs_to_collection` مع تعديل `core/` واختبار) | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | 24d | ⬜ غير منجز |
| — | 🎨 لاحقاً (مقترح غير محسوم): صفوف أحدث أعمال Apple TV+ وPrime Video وHBO Max على الـ Hubs مثل «جديد على Netflix» | — | PR #15 | ⬜ غير منجز |
| — | لاحقاً: الكتابة من تطبيق هاتف Fire TV أثناء فتح كيبورد البحث الخاص بنا | [prime-ux-spec.md](./docs/design/prime-ux-spec.md) | 14 | ⬜ غير منجز |
| 04a–04b | جولة قياس الأداء الواحدة لكل الشاشات وتنفيذ أهم التحسينات (تُنفّذ بعد آخر إعادة تصميم شاشة وقبل نقل `core/`) | [04a-performance-audit.md](./docs/prompts/04a-performance-audit.md), [04b-performance-fixes.md](./docs/prompts/04b-performance-fixes.md) | Sports, Setup, Guide p2 | ⬜ غير منجز |
| — | نقل حزمة `core/` إلى package خاص بـ MonoTV (تقرير أولاً، بلا تغيير منطق أو جداول أو ترحيلات) | [docs/HANDOFF.md](./docs/HANDOFF.md) | 04b | ⬜ غير منجز |
| — | إعادة كتابة Query Builder للفلترة والترتيب من الصفر (يحل بطء "All" ومشكلتي الفرز — يُنفّذ مع 24f/24g بعد نقل `core/`) | [docs/vod-performance.md](./docs/vod-performance.md) | core move | ⬜ غير منجز |
| 24f–24g | نسخ الأفلام: طبقة التجميع واختيار النسخة و"فصل" (ترحيل مع اختبار) + واجهة النسخ بصفحة الفيلم | [normalization-plan.md](./docs/normalization-plan.md) | 24d, core move | ⬜ غير منجز |
| 24h | نسخ المسلسلات (اختيار نسخة المسلسل وحلقاتها) | [normalization-plan.md](./docs/normalization-plan.md) | 24g | ⬜ غير منجز |
| 24i | القنوات: مفتاح قناة موحّد للأسماء ونسخ الجودة والـ EPG والرياضة | [normalization-plan.md](./docs/normalization-plan.md) | 24h | ⬜ غير منجز |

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
| 15b | 🎨 Design system consolidation: one source for tokens, shared control text style, icon set, reusable components, preview catalogue, and screenshot/centering tests (One toast already merged in PR #13) | — | — | ⬜ غير منجز |
| 16 | اعتماد هيكل التنقل الجديد على التلفزيون وحذف الـ Dock القديم (PR #11) | [16-cutover-remove-old-ui.md](./docs/prompts/16-cutover-remove-old-ui.md), [old-ui-removal.md](./docs/old-ui-removal.md) | 10–15 | ✅ منجز |
| 22 | اعتماد هيكل التنقل الجديد على الموبايل وحذف القديم | [22-mobile-cutover.md](./docs/prompts/22-mobile-cutover.md) | 18–21 | ⬜ غير منجز |
| 17 | فحص أداء نهائي وإصدار `v1.0.0` للتطبيقين | [17-final-performance-release.md](./docs/prompts/17-final-performance-release.md) | 16, 22 | ⬜ غير منجز |

## Known issues

| البند | الحالة |
| :--- | :-: |
| Metadata: TMDB-first mode, Trending auto-refresh on own key, TV live language/mode cache clear, Readex Pro Arabic subtitle clipping, Stalker cross-season auto-next, `XtreamCatalogReader` locale-safe date, Hero slide trailers & Related TMDB enrichment | ✅ منجز |
| Local sync TV ↔ mobile: pairing works and changes are received, but applying them fails with "sync error". | ⬜ غير منجز |
| `SubtitleRepository.resolveForPlayback` still has 0 callers (remembered subtitle choice may not be restored); decide to wire or remove. | ⬜ غير منجز |
| Live audio check on KABEL 1 LIVE (reported after v0.3.0 — verify if still reproducible on v0.4.0 Exo/FFmpeg/mpv). | ⬜ غير منجز |
| Trending: clearing the TMDB key does not hide the Now Trending row until Home refreshes; a kids profile can drop below 4 items after adult-category filtering. | ⬜ غير منجز |
| Check focus restore in Home rows; add unit tests for playback parts hoisted in Task 08b. | ⬜ غير منجز |
| Guide day page & remaining old guide menus: verify spacing under top bar and raw age codes (`TV-MA` → `+18`) in guide part 2. | ⬜ غير منجز |
| TV: `MonoVodHubViewModel` logic still lives in `tv/`; move to a shared place before Mobile Task 19. | ⬜ غير منجز |
| Old database upgrade tests from schema v2/v3/v7 fail (`no such column: nameKey` in `MIGRATION_7_8`). | ⬜ غير منجز |
| Movies/Series: Highest-rated count badge shows total instead of count after vote floor; custom-category "Date added" sort and `searchInCategory` sort order (fixed in Query Builder rewrite). | ⬜ غير منجز |
| mpv does not recognise the provider's filler clip yet (ExoPlayer only); re-evaluate alongside the decision on whether mpv stays or goes. | ⬜ غير منجز |
| Mobile legacy bugs (fixed in Phase 5): MoviePage/SeriesPage hardcoded provider-first year, TMDB language change not calling `clearCacheForLanguageChange()`, next-episode countdown when auto-play next is off. | ⬜ غير منجز |
| Both apps are dark-only; remove remaining light-theme code as old screens are retired. | ⬜ غير منجز |

## Maintenance backlog

| البند | الحالة |
| :--- | :-: |
| CI: `paths-ignore` for docs + release publish flow; Channel logos (`iptv-org` → provider → `picons`, PR #35). | ✅ منجز |
| Every 4–6 months: run builds with `--warning-mode all`, report deprecations and fix worthwhile ones in small steps. | ⬜ غير منجز |
| CI: run `core/tools/i18n/check_number_locale.py` in `ci.yml`. | ⬜ غير منجز |
| Backup file: rename `owntv-backup.own` to a MonoTV name while still reading old `owntv-backup` files. | ⬜ غير منجز |
| EPG accuracy (`docs/epg-logo-investigation`): automatic Xtream `xmltv.php`, guide auto-refresh on by default, `server_info.timezone` for feeds without UTC offsets, prefer short EPG when stored guide > 1 day old, apply guide shift to Sports & recording rules, warn when two channels share one `epg_channel_id`. | ⬜ غير منجز |
| Evaluate removing `libmpv` after sufficient real-world `MpvFallbackLog` data (requires packaging FFmpeg audio `.so` libraries separately first). | ⬜ غير منجز |
