# ReelGuard progress report

Saved 22 December 2026, about 09:25 UTC.

**The project is not complete.** The app builds and its unit tests pass, but it has never run on a
real phone or against the real Instagram app, and its on-device (emulator) test has not passed yet.

- Repository: `Dhruv-cell-max/reel-breaker`
- Branch: **`arena/59b7a46a-reel-breaker`** (all the work is here)
- `main` still holds only the original one-line README. Nothing has been merged.

## Features completed

"Completed" means written, compiled, and passing lint and automated tests in CI. None of it has
been verified on a physical device.

- **Reels detection** from Instagram's internal view names, through an accessibility service that
  only receives Instagram's events. Stories, feed, messages, search and profiles are not counted.
  When it can't tell, it doesn't count, and it reports the problem.
- **Time accounting:** daily allowance, midnight reset, sessions, clock and time-zone handling,
  recovery after the app restarts.
- **Warnings** at 80% and 95%, on screen and optionally as notifications.
- **Blocking at the limit:** overlay plus leaving Reels; optional "all of Instagram" mode.
- **Allowance control:** lowering applies at once; raising needs PIN, optional task, written reason
  and a pause, and starts the next day unless changed.
- **PIN:** salted hash bound to the Android Keystore, lock-out after repeated failures, 24-hour
  recovery.
- **Screens:** onboarding, setup, permissions, dashboard, statistics, day detail, insights,
  settings, history (with delete), detection check, privacy, about, warning previews.
- **Notifications** if protection is switched off or Instagram can't be recognised.
- **Optional online analysis:** app side and stateless service (Node or Cloudflare Workers).
- **Docs:** `README.md` and `analysis-service/README.md`.

## Features currently being implemented

- **Emulator test** (`app/src/androidTest/.../EnforcementTest.kt`): drives the real accessibility
  service against a fake Instagram. Written and compiled, but it has not executed yet (see Errors).
- **Delivering a verified APK:** CI builds and checks it; the final copy should come from the last
  CI run after the emulator test passes.

## Features remaining

- Get the emulator test to run and pass, fixing whatever it finds.
- Try the app on your phone with real Instagram. This is the largest risk: the view names it relies
  on come from public open-source projects and may not match your Instagram version.
- Review the screens visually. Nobody has looked at the UI on a device or in screenshots.
- A stable release signing key (needs your repository secrets; steps are in the README).
- Deploy the analysis service, if you want it (needs your own hosting). No default address is set.
- Only if you want it on Google Play: developer account, accessibility declaration, privacy policy.
- Not covered by design today: Instagram Lite, instagram.com in a browser, and someone moving the
  phone's date forward to get a fresh day.

If your original brief asked for anything not listed above, treat it as not done. The brief is not
stored in this repository.

## Project structure

```
core/                     Plain Kotlin rules (no Android)
  src/main/kotlin/com/reelguard/core/
    detection/  tracking/  allowance/  checkpoint/  security/  stats/  analysis/  format/
  src/test/               60 unit tests
app/                      Android app
  src/main/java/com/reelguard/app/
    service/              accessibility service and screen reader
    tracking/             turns screen snapshots into time, warnings and blocking
    overlay/              warning and limit screens
    data/  security/      Room, DataStore, PIN
    analysis/  notifications/  permissions/
    ui/                   Jetpack Compose screens
  src/test/               32 unit and UI tests (Robolectric)
  src/androidTest/        1 emulator test
analysis-service/         Optional analysis API and 7 tests
testapps/fake-instagram/  TEST ONLY. Uses Instagram's package name: emulator only, never a phone
.github/workflows/        Android CI
.github/scripts/          Build report, APK inspection, emulator runner
```

## Important technical decisions

- The only thing that makes time count is the view `clips_viewer_view_pager` covering most of the
  screen. All view names are in `core/.../detection/InstagramClassifier.kt`.
- Overlays are accessibility overlays, so no "draw over other apps" permission is needed. They never
  take focus and leave the navigation bar uncovered.
- Gaps of more than 5 seconds between observations are never counted.
- A raise can only be created with a `CheckpointPass`, which only `:core` can construct.
- No cloud backup. Online analysis is off by default, HTTPS only, sends daily totals only, and the
  app ignores any suggestion that would raise the limit.
- Versions: Gradle 9.9.4, AGP 9.5.3, Kotlin 2.5.0, Compose BOM 2026.12.00, Room 2.8.5;
  min SDK 26, target SDK 36, compile SDK 37.2.
- The coding sandbox has no Android SDK, so **GitHub Actions does all Android builds**. Results come
  back as annotations on each job.

## Build and testing status

| Check | Status |
| --- | --- |
| `:core` unit tests | 60/60 pass (CI run 51017689185) |
| `:app` unit and UI tests | 32/32 pass (same run) |
| Analysis service tests | 7/7 pass |
| Android lint | no errors; 1 warning (`OldTargetApi`) |
| Debug and release APK | build; release is about 2 MB |
| Release APK inspection | v2 signature verifies, `com.reelguard.app` 1.0.0, not debuggable, backups off |
| Emulator test | **has not run yet** |
| Real phone, real Instagram | **not tested** |

The APK is signed with a temporary debug key. It is in the `reelguard-build` artifact of each CI
run, at `app/build/outputs/apk/release/app-release.apk`.

## Errors and blockers

- **Emulator job, runs 51016113876 and 51017689185:** failed before any test ran. Maven Central
  answered `429 Too Many Requests` for `org.junit.platform:junit-platform-engine:1.13.3`, a library
  Android's test runner needs.
  - Fix pushed in `4164732`: on CI only, try Google's Maven Central mirror first.
  - Run **51020083928** is testing that fix. Its result was not known when this was written.
  - If it still fails the same way: skip AGP's test runner and use `installDebug`,
    `installDebugAndroidTest` and `adb shell am instrument` in
    `.github/scripts/emulator-tests.sh`.
- **No real Instagram here.** Only you can do that test.

## Exact next steps

1. Open the **Actions** tab (or run `gh run view 51020083928`). The run continues on GitHub whether
   or not your laptop is on.
2. If the emulator job failed, read its annotations:
   `gh run view 51020083928 --json jobs`, then
   `gh api repos/Dhruv-cell-max/reel-breaker/check-runs/<job id>/annotations`.
   Fix, commit, push, and repeat until both jobs pass.
3. Download the APK from the latest run whose build job passed and install it with
   `adb install -r app-release.apk`. See `README.md` for Play Protect and "restricted settings".
4. On the phone, use Instagram for a minute, then open **Settings → Detection check**. If Reels are
   not recognised, tap **Copy diagnostic report** and share it. Then update `InstagramIds`, the fake
   app's ids and the tests to match.
5. Set up your signing key before relying on the app, so updates keep your history.
6. When satisfied, merge the branch into `main`.

To resume with a coding agent: point it at branch `arena/59b7a46a-reel-breaker` and this file, and
paste your original brief again.
