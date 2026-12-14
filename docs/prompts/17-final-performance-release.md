# Task 17: Final Performance Pass & v1.0.0 Release

## Prerequisite
Tasks `16` and `22` done.

## Tasks
1. Re-run the 04a audit checklist against the new UI of **both** apps and write `docs/reports/17-final-performance.md` (same format, Top 5 per app at the end).
2. Fix any High-cost finding; leave the rest documented.
3. Check memory: open Home, Movies, Live and Search in a loop for 10 minutes on the Fire TV and on a phone; no growth that does not settle.
4. Update `README.md` with new screenshots from `docs/design/after/` and the 1280×720 banner from `brand/`.
5. Tag `v1.0.0` so the release workflow builds and publishes `MonoTV-tv-arm-1.0.0.apk` and `MonoTV-mobile-arm-1.0.0.apk`; write release notes listing the new interface on TV and mobile, IMDb ratings and filters.

## Verification
- The in-app updaters on the TV and on the phone each find their own APK and install v1.0.0 over the previous version without losing settings.
- When the last step of this task is done, tell the owner Task `17` is ready to be marked `✅ منجز` in `ROADMAP.md`.
