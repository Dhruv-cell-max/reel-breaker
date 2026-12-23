# ReelGuard progress report

Updated 23 December 2026, about 14:25 UTC.

**The project is not complete.** The app builds, and its unit tests and emulator test pass in CI.
It has never run on a real phone or against the real Instagram app.

- Repository: `Dhruv-cell-max/reel-breaker`
- Branch: **`arena/59b7a46a-reel-breaker`** (all the work is here)
- Pull request: [#1](https://github.com/Dhruv-cell-max/reel-breaker/pull/1), open. `main` still holds
  only the original one-line README.

## Features completed

"Completed" means written, compiled, and passing lint and automated tests in CI. None of it has
been verified on a physical device.

- **Reels detection** from Instagram's internal view names, through an accessibility service that
  only receives Instagram's events. Stories, feed, messages, search and profiles are not counted.
  When it can't tell, it doesn't count.
- **Time accounting:** daily allowance, midnight reset, sessions, clock and time-zone handling,
  recovery after the app restarts.
- **Warnings** at 80% and 95%, on screen and optionally as notifications.
- **Blocking at the limit:** overlay plus leaving Reels; optional "all of Instagram" mode.
- **Overlays keep off the navigation bar**, so Back, Home and Recents work over the limit screen.
  Until 22 December they covered it. Checked on the Android 15 emulator only.
- **Allowance control:** lowering applies at once; raising needs PIN, optional task, written reason
  and a pause, and starts the next day unless changed.
- **PIN:** salted hash bound to the Android Keystore, lock-out after repeated failures, 24-hour
  recovery.
- **Screens:** onboarding, setup, permissions, dashboard, statistics, day detail, insights,
  settings, history (with delete), detection check, privacy, about, warning previews. Screenshots
  from the CI emulator have been reviewed.
- **Troubleshooting:** detection check, copyable report, and **Record all element names** for
  Instagram layouts ReelGuard doesn't recognise.
- **Notifications** if protection is switched off or Instagram can't be recognised.
- **Optional online analysis:** app side and stateless service (Node or Cloudflare Workers).
- **Docs:** `README.md`, `DEVICE_TEST.md` and `analysis-service/README.md`.

## Features currently being implemented

Nothing is half-finished.

## Features remaining

- **Run [DEVICE_TEST.md](DEVICE_TEST.md) on your phone with real Instagram.** This is the largest
  risk: the view names ReelGuard relies on come from public open-source projects and may not match
  your Instagram version.
- A stable signing key: create the `release` environment and add your secrets to it
  ([README](README.md#signing-with-your-own-key)). The release workflow runs only from `main`, so
  it can be used after merging.
- Deploy the analysis service, if you want it (needs your own hosting). No default address is set.
- Only if you want it on Google Play: developer account, accessibility declaration, privacy policy.
- Not covered by design today: Instagram Lite, instagram.com in a browser, and someone moving the
  phone's date forward to get a fresh day.

If your original brief asked for anything not listed above, treat it as not done. The brief is not
stored in this repository.

## Known issues

Found by reading the code and the emulator screenshots. None is fixed.

1. A renamed Reels player could go unnoticed without a warning: if no tab reports itself selected
   (which can happen just after Instagram starts), the Reels tab is read as "Not Reels: other".
   Test 6 in `DEVICE_TEST.md` would show it.
2. A story opened on top of a Reel would be counted if Instagram keeps the player underneath
   visible to accessibility. Test 10 checks this.
3. PIN lock-out, the PIN reset wait and the checkpoint timers use the phone's clock, so moving the
   time forward skips them.
4. If ReelGuard can't load its stored data, nothing is enforced until you open the app and tap
   **Try again**, and no notification warns you.
5. Small layout faults: no gap between the PIN field and **Continue**, or between the analysis
   address field and **Save**; on the onboarding permissions page, the page dots overlap the third
   card.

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
  src/test/               38 unit and UI tests (Robolectric)
  src/androidTest/        emulator enforcement test and screenshot walk-through
analysis-service/         Optional analysis API and 7 tests
testapps/fake-instagram/  TEST ONLY. Uses Instagram's package name: emulator only, never a phone
.github/workflows/        Android CI, and the manual signed release
.github/scripts/          Build report, APK inspection and signing, emulator runner
```

## Build and release security

Reviewed and fixed on 23 December. No app code changed.

- **Token permissions:** no Android CI job can write to the repository. An independent review found
  that a `hand-back` job ran a script from the branch being built with write access; the job and its
  script are removed. Checkouts don't keep the token in the git config.
- **Build outputs:** APKs, screenshots and reports are ordinary workflow artifacts on the Actions
  tab, kept for 90 days.
- **Third-party actions:** the only one, the Android emulator runner, is pinned to a commit.
- **Signing secrets:** push and pull-request builds no longer read any. Only `release.yml` does: run
  by hand, only from `main`, with the build done first without secrets and the signing done on a
  separate machine inside the `release` environment.
- **No credentials found in git:** every file in every commit was checked for keystore and key file
  names and headers, private keys, encoded keystores, signing passwords and GitHub tokens. The only
  literal password is the one for CI's throwaway test key.
- **Ignore rules:** `*.keystore.b64` and `reelguard.keystore.b64` were missing and are now ignored.
- **Not yet done:** `release.yml` has never run, because GitHub only starts it once it is on `main`.
  Its signing script runs on every CI build with a throwaway key.
- **Needs you:** the `release` environment does not exist yet. Until you create it with the `main`
  restriction, any secrets added as *repository* secrets could be read by a workflow on any branch.

## Important technical decisions

- The only thing that makes time count is the view `clips_viewer_view_pager` covering most of the
  screen. All view names are in `core/.../detection/InstagramClassifier.kt`.
- Overlays are accessibility overlays, so no "draw over other apps" permission is needed. They never
  take focus. `fitInsetsTypes` had no effect on them in the emulator, so `OverlayController` measures
  the system bars itself. Full-screen overlays stop short of the navigation bar but cover the status
  bar.
- Gaps of more than 5 seconds between observations are never counted.
- A raise can only be created with a `CheckpointPass`, which only `:core` can construct.
- No cloud backup. Online analysis is off by default, HTTPS only, sends daily totals only, and the
  app ignores any suggestion that would raise the limit.
- Versions: Gradle 9.9.4, AGP 9.5.3, Kotlin 2.5.0, Compose BOM 2026.12.00, Room 2.8.5;
  min SDK 26, target SDK 36, compile SDK 37.2.
- The coding sandbox has no Android SDK, so **GitHub Actions does all Android builds**. Results come
  back as annotations on each job. A coding agent there can't download artifacts: to have it look at
  an APK or screenshot, download it from the Actions tab and attach it.

## Build and testing status

Current results are under **Checks** on
[pull request #1](https://github.com/Dhruv-cell-max/reel-breaker/pull/1). The figures below are from
[run 51345522301](https://github.com/Dhruv-cell-max/reel-breaker/actions/runs/51345522301), commit
`2ea32d5`. The CI changes since then remove a job and pin an action; no app code changed.

| Check | Status |
| --- | --- |
| `:core` unit tests | 60/60 pass |
| `:app` unit and UI tests | 38/38 pass |
| Analysis service tests | 7/7 pass |
| Android lint | no errors; 1 warning (`OldTargetApi`) |
| Debug and release APK | build; release is about 2 MB |
| Release APK inspection | v2 signature verifies, debug key, not debuggable, backups off |
| Release signing script | re-signs the APK with a throwaway key (v2 and v3) |
| Emulator enforcement test (Android 15, three-button navigation, fake Instagram) | passes |
| Screenshot walk-through | completes, but failed once (see below) |
| Signed release workflow | **never run** (needs `main` and your secrets) |
| Overlays with gesture navigation, in landscape, on rotation | **not tested** |
| Any Android version other than 15, on a device or emulator | **not tested** |
| Real phone, real Instagram | **not tested** |

The APK is signed with a temporary debug key that changes on every run. It is in the
`reelguard-build` artifact, at `app/build/outputs/apk/release/app-release.apk`.

## Errors and blockers

- **Open, intermittent:** the screenshot walk-through failed once on commit `dea1cfb`
  ([run 51351096463](https://github.com/Dhruv-cell-max/reel-breaker/actions/runs/51351096463), first
  attempt) and passed when re-run; the pull-request run of that commit passed. A tap just after the
  font-size reset found nothing (`ScreenshotTour.kt`), most likely because the screen was still being
  rebuilt. It is test code, not the app. If a run fails this way, re-run the failed job.
- Resolved: every CI job had write access, and branch and pull-request builds would have received
  any signing secrets. None appears to have been set: every APK CI built was debug-signed.
- Resolved: a CI job ran a branch's script with write access (see above).
- Resolved: the overlay fault above, first reproduced in
  [run 51086510806](https://github.com/Dhruv-cell-max/reel-breaker/actions/runs/51086510806).
- Resolved: the emulator job failed twice with `429 Too Many Requests` from Maven Central. CI now
  tries Google's Maven Central mirror first (`settings.gradle.kts`, only when `CI` is set).
- **Blocker:** testing with the real Instagram app needs your phone.

## Exact next steps

1. Follow [DEVICE_TEST.md](DEVICE_TEST.md). The CI build has a temporary key.
2. For any failed test, send the report described at the end of that file. If Instagram's names
   differ, update `InstagramIds`, the fake app's ids and the tests to match.
3. When satisfied, merge pull request #1.
4. To keep using the app: set up the `release` environment and your key
   ([README](README.md#signing-with-your-own-key)), run **Signed release**, uninstall the test
   build once, and install the signed one.

To resume with a coding agent: point it at branch `arena/59b7a46a-reel-breaker` and this file, and
paste your original brief again.
