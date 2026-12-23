# ReelGuard

An Android app that limits the time you spend on Instagram Reels, while the rest of Instagram keeps
working. You pick a daily allowance; ReelGuard counts only the time the Reels player is on screen,
warns you as you get close, and pauses Reels until midnight when it is used up.

> **Status (please read):** ReelGuard has not yet been tested against the real Instagram app.
> Its tests run against a small stand-in app that uses the same internal view names. Use
> **Settings → Detection check** on your phone to confirm that Reels are recognised.

## What it does

- **Counts only Reels.** The full-screen player counts, whether it is opened from the Reels tab,
  messages, a profile, Explore or the feed (the last four can be switched off). Feed, messages,
  search, stories and profiles are not counted. When ReelGuard can't tell, it doesn't count.
- **Warns at 80% and 95%** of your allowance, on screen and optionally as a notification.
- **Pauses Reels at 100%** by covering the player and leaving it. A stricter "all of Instagram" mode
  is available, but only if you choose it.
- **Makes raising the limit deliberate.** Lowering applies at once. Raising needs your PIN, a small
  task if you set one, a short written reason and a pause, and by default starts the next day.
- **Shows your progress:** today's use, daily history, weekly average and trend, streak, and limit
  changes. You can delete the history.
- **Works offline.** No account, ads or trackers. An optional
  [analysis service](analysis-service/README.md) is off by default.

## Install

Needs Android 8.0 or newer and the official Instagram app.

### 1. Get the APK

Open this repository's **Actions** tab, pick the latest successful **Android CI** run, download the
`reelguard-build` artifact and unzip it. The APK to install is
`app/build/outputs/apk/release/app-release.apk`.

### 2. Install it with `adb`

Enable *USB debugging* on the phone, connect it to a computer that has
[platform tools](https://developer.android.com/tools/releases/platform-tools), and run:

```sh
adb install -r app-release.apk
```

Why not just tap the file on the phone?

- In India and many other countries, Google Play Protect blocks APKs that use an accessibility
  service when they are installed from a browser, chat app or file manager ("App blocked to protect
  your device"), with no "install anyway" button. `adb` installs are not affected. The other way
  round it is to pause Play Protect scanning while installing, which leaves the phone unprotected
  until you turn it back on.
- Google's developer verification begins rolling out worldwide in January 2027. ReelGuard is not
  registered, and `adb` installs are exempt. To share it with other people, register the package
  name `com.reelguard.app` with your own signing key (below).

### 3. Allow it to work

The app walks you through this:

1. Turn on ReelGuard under Android's **Accessibility** settings. If the switch is greyed out or
   blocked, open ReelGuard's **App info → ⋮ → Allow restricted settings**, then try again.
2. Allow notifications (optional).
3. Set battery use to **Unrestricted**. Xiaomi, Oppo, Vivo, Realme, Samsung and others otherwise
   tend to stop background services.

Then choose your allowance, a PIN or password, and your checkpoint.

### 4. Check that Reels are recognised

Use Instagram for a minute (Reels, feed, messages, stories), then open
**Settings → Detection check**. Reels screens should be listed as Reels and nothing else should.

If something is wrong, turn on **Record all element names**, show that screen in Instagram again,
then tap **Copy diagnostic report**. It lists element names and sizes (never text), including ones
ReelGuard doesn't know yet, which is what a fix needs.

**[DEVICE_TEST.md](DEVICE_TEST.md)** is a step-by-step test of everything on your own phone.

## Limits you should know about

- **Instagram can change.** Detection relies on Instagram's internal view names (for example
  `clips_viewer_view_pager`, listed in
  [`InstagramClassifier.kt`](core/src/main/kotlin/com/reelguard/core/detection/InstagramClassifier.kt)).
  An update can rename them. ReelGuard then stops counting instead of blocking the wrong thing, and
  tells you.
- **Sound after the limit.** ReelGuard stops a Reel by leaving it. If an Instagram update ever
  prevents that, the screen stays covered, but on Android 15 or newer you may still hear the Reel.
- **It is a commitment aid, not a lock.** You can switch the service off, uninstall the app, clear
  its data, or move the phone's date forward to get a fresh day. Moving the clock forward also
  skips a PIN lock-out, the PIN reset wait and the checkpoint timers.
- **Only the main Instagram app** (`com.instagram.android`) is covered, not Instagram Lite, the
  website or other short-video apps.
- **Forgot your PIN?** You can set a new one after a 24-hour wait.
- Publishing on Google Play would need Google's declaration and review for accessibility use.

## Privacy

Android delivers only Instagram's events to the service. ReelGuard reads the names, sizes and
selection of a few screen elements, never text, messages, passwords, captions or images. To notice
that you left Instagram it also checks which app is in front, but nothing inside it. Only while you
turn on **Record all element names** does it note the names of all of Instagram's elements, in
memory. Records stay on the phone, with Android backup and device transfer turned off. The PIN is
stored as a salted PBKDF2 hash bound to a hardware-backed key where the phone has one.

If you turn online analysis on, only daily totals are sent, to an address you choose. You can see
the exact request under **Settings → Online analysis**.

## Build and test

Requirements: JDK 17 or newer and the Android SDK with platform 37.2.

```sh
./gradlew :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
(cd analysis-service && npm test)
```

The device tests drive the real accessibility service against
[`testapps/fake-instagram`](testapps/fake-instagram), which uses Instagram's package name.
**Run them on an emulator only**, never on a phone:

```sh
./gradlew :testapps:fake-instagram:assembleDebug
adb install -r testapps/fake-instagram/build/outputs/apk/debug/fake-instagram-debug.apk
./gradlew :app:connectedDebugAndroidTest
```

[GitHub Actions](.github/workflows/android.yml) runs both sets of tests and builds the APK.
Signed releases are made separately, by [a manual workflow](.github/workflows/release.yml).

### Signing with your own key

CI builds of branches and pull requests are signed with a temporary debug key that differs from run
to run, and they never see your signing key. Android won't update an installed app with an APK
signed by a different key, and uninstalling it deletes your history. For a copy you keep, sign it
with your own key. Create it once:

```sh
keytool -genkeypair -keystore reelguard.keystore -alias reelguard -keyalg RSA -keysize 4096 -validity 10000
base64 reelguard.keystore | tr -d '\n' > reelguard.keystore.b64
```

Git ignores both files. Back up the keystore somewhere safe.

**To sign in GitHub**, once this work is on `main`:

1. **Settings → Environments → New environment**, named `release`. Under **Deployment branches and
   tags**, choose **Selected branches and tags** and add only `main`. You can also require your own
   approval.
2. Add these as secrets **of that environment**: `REELGUARD_KEYSTORE_BASE64` (contents of the `.b64`
   file), `REELGUARD_KEYSTORE_PASSWORD`, `REELGUARD_KEY_ALIAS` (`reelguard`) and
   `REELGUARD_KEY_PASSWORD` (the same as the keystore password, unless your `keytool` asked for a
   separate one). Don't add them as repository secrets, and delete any you added before: a workflow
   on any branch can read those.
3. **Actions → Signed release → Run workflow** on `main`, then download `reelguard-release`.

**To sign on your computer**, set `REELGUARD_KEYSTORE_FILE` to the keystore's path along with the
other three variables, and run `./gradlew :app:assembleRelease`.

## Project layout

| Path | Contents |
| --- | --- |
| `core/` | Plain Kotlin rules: detection, time accounting, warnings, allowance, checkpoint, PIN, statistics |
| `app/` | The Android app: accessibility service, overlays, storage, Compose UI |
| `analysis-service/` | Optional stateless analysis service (Node or Cloudflare Workers) |
| `testapps/fake-instagram/` | Test-only stand-in for Instagram |
| `.github/` | CI workflow and report scripts |
