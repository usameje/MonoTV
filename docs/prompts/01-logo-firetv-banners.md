# Task 01: Install the MonoTV Logo, Launcher Icon & Fire TV Banner

## Context
The logo is final and already drawn. Do NOT redesign, redraw or "improve" it. Your job is to install the supplied assets.

- **Wordmark:** `mono▸tv`, lowercase, Nunito ExtraBold (800) converted to outlines. A small rounded play triangle in the accent colour sits between `mono` and `tv`.
- **App icon:** `m▸`, the same `m` and the same play triangle.
- **Launcher (outside the app): one fixed icon and one fixed banner**, using the **Midnight** files. Per-theme launcher icons are not used: the `activity-alias` icon switching was already removed, and on Fire OS changed launcher icons get stuck in the launcher cache.
- **Inside the app:** the logo follows the active theme. Letters stay `#F2F2EE` on dark; only the play triangle takes the theme accent.
- Asset pack: `brand/` (see `brand/README.md`). Theme colours: `brand/themes.json`.

## Step 1: Audit First (no edits yet)
1. Confirm `tv/app/src/main/AndroidManifest.xml` and `mobile/app/src/main/AndroidManifest.xml` have no `<activity-alias>` left, and list every current launcher icon and banner resource.
2. List what is left of the old icon switcher: `core/.../brand/AppIconSwitcher.kt` (now a stub), `tv/.../ui/components/AppIconPicker.kt`, `mobile/.../settings/AppIconSheet.kt`, and their call sites (`OwnTVApp.kt`, `OwnTVMobileApp.kt`, `MainActivity.kt`, `AutoStart.kt`, settings rows, `BrandLockup.kt`, `Brand.kt`).
3. Report the exact files you plan to add, change or delete, then continue.

## Step 2: Install
1. **Launcher icon (TV and mobile):**
   - Adaptive icon: foreground = `brand/svg/icon-foreground-midnight.svg` imported as a VectorDrawable (108×108 dp viewport; the artwork already sits inside the 66 dp safe zone, do not rescale it); background = solid `#0F1222`.
   - `mipmap-anydpi-v26/ic_launcher.xml` and `ic_launcher_round.xml`.
   - Legacy PNG mipmaps (mdpi → xxxhdpi) rendered from `brand/svg/icon-midnight.svg`.
2. **Fire TV / Android TV banner (TV only), raster only, never vector XML:**
   - `drawable-xhdpi/tv_banner.png` ← `brand/png/banner/banner-midnight-320x180.png`
   - `drawable-xxxhdpi/tv_banner.png` ← `brand/png/banner/banner-midnight-640x360.png`
   - Keep the 1280×720 file out of the APK (it is for the README).
3. **In-app logo (`BrandLockup.kt` on TV, `Brand.kt` on mobile, splash, About):** import `brand/svg/wordmark-midnight-on-dark.svg` as one VectorDrawable and tint only the `play` path with the active theme accent at runtime. No text views or fonts for the logo.
4. **Font licence:** copy `brand/Nunito-OFL.txt` into the repo's licence folder.

## Step 3: Remove the dead icon picker
- Delete `AppIconPicker.kt` (TV) and `AppIconSheet.kt` (mobile) and the settings rows that open them; they no longer change anything.
- Delete `AppIconSwitcher` and the `AppIcon` enum from `core/` (allowed in this task), and remove every call site. Keep the "restart the app" helper if other code uses it, moved to a neutral name.
- Remove their strings from all locales and from `tools/i18n/safe_literals.txt` where listed.
- Delete the old "M with play triangle" icons and any launcher assets nothing uses.

## Verification
- Both apps compile; every manifest reference resolves; i18n checks pass.
- Install on the Fire TV: the launcher shows the new banner and icon (reboot the device if the old one is cached). Switch themes inside the app: the in-app logo's play triangle changes colour, the launcher icon does not.
- Same check on a phone for the icon.
- When the last step of this task is done, tell the owner Task `01` is ready to be marked `✅ منجز` in `ROADMAP.md`.
