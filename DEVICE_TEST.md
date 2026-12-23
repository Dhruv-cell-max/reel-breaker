# Testing ReelGuard on your phone

This finds out whether ReelGuard works with **your** real Instagram, which no automated test can.
Allow about 30 minutes, plus a look the next morning.

## Before you start

You need the official Instagram app, Android 8 or newer, and a computer with
[platform tools](https://developer.android.com/tools/releases/platform-tools) (`adb`).

Write these down, to send with any problem: phone model, Android version, Instagram version, and
whether you navigate with **three buttons** or with **gestures**.

## Install

1. GitHub → **Actions** → the latest successful **Android CI** run on branch
   `arena/59b7a46a-reel-breaker` → download `reelguard-build` and unzip it.
2. Turn on *USB debugging* on the phone, connect it, and run:

   ```sh
   adb install -r app/build/outputs/apk/release/app-release.apk
   ```

   `INSTALL_FAILED_UPDATE_INCOMPATIBLE` means an older build is installed. Each CI build is signed
   with a new temporary key, so remove the old one first with `adb uninstall com.reelguard.app`.
   That deletes ReelGuard's data. To keep it between versions, install only builds signed with
   [your own key](README.md#signing-with-your-own-key).
3. Open ReelGuard. Turn on its **Accessibility** switch (if it is greyed out: **App info → ⋮ →
   Allow restricted settings**), allow notifications, and set battery use to **Unrestricted**.
4. In setup, choose an allowance of **3 minutes**.

## How to check what ReelGuard saw

Stay on the Instagram screen you are testing for about 5 seconds, then **leave Instagram from that
screen** (Home button or gesture) and open ReelGuard → **Settings → Detection check**. The top entry
is how that screen was recognised.

## A. These must not count

"Reels today" on ReelGuard's first screen must stay at **0s** throughout.

| # | In Instagram | Expected top entry | Pass? |
|---|---|---|---|
| 1 | Scroll the home feed, without opening a video | Not Reels: home feed | |
| 2 | Watch a few Stories | Not Reels: stories | |
| 3 | Open the message list, then a chat | Not Reels: messages | |
| 4 | Open Search and scroll the grid | Not Reels: search or Explore | |
| 5 | Open your profile, then someone else's | Not Reels: profile | |

## B. These must count

| # | In Instagram | Expected | Pass? |
|---|---|---|---|
| 6 | Reels tab, about 30 seconds | "Reels (Reels tab): counted"; time goes up by about 30s | |
| 7 | Open a Reel someone sent in a chat, about 20 seconds | "Reels player opened from elsewhere"; time goes up | |
| 8 | Open a Reel from a profile, about 20 seconds | as 7 | |
| 9 | Open a Reel from Search, about 10 seconds | as 7 | |
| 10 | From a Reel, tap a creator's picture that has a coloured ring, to open their **story** | "Not Reels: stories"; story time is **not** counted | |
| 11 | On a Reel, go Home, wait a minute, come back | The minute away is not counted | |
| 12 | On a Reel, lock the phone, wait a minute, unlock | The minute locked is not counted | |

Test 10 checks a specific risk: Instagram may keep the Reels player loaded underneath the story.

## C. Warnings and the limit

Keep watching in the Reels tab.

| # | When | Expected | Pass? |
|---|---|---|---|
| 13 | 2m 24s (80%) | A card at the top, gone after 10 seconds; the Reel stays usable | |
| 14 | 2m 51s (95%) | "Your allowance is almost finished"; **Keep watching** continues | |
| 15 | 3m (100%) | "That's today's Reels"; the video **and its sound** stop | |
| 16 | On that screen | Your phone's Home and Back still work | |
| 17 | **Back to Instagram** | Feed, messages, stories and profiles all work | |
| 18 | Tap the Reels tab again | Blocked again | |
| 19 | Open a Reel from a chat or a profile | Blocked too | |

## D. Things that must not break it

| # | Do this | Expected | Pass? |
|---|---|---|---|
| 20 | Restart the phone, then open the Reels tab | Still blocked; ReelGuard says "Protection is on" | |
| 21 | Turn on airplane mode, open the Reels tab | Still blocked | |
| 22 | Swipe ReelGuard away from recent apps, open the Reels tab | Still blocked | |
| 23 | Turn ReelGuard's Accessibility switch off | "Protection is off", and a notification | |
| 24 | Turn it back on, open the Reels tab | Blocked again | |
| 25 | Raise the limit to 10 minutes (PIN and checkpoint) | With "Tomorrow" chosen, today stays blocked | |

## E. Daily reset (do this last)

| # | Do this | Expected | Pass? |
|---|---|---|---|
| 26 | Open ReelGuard the next day | "Reels today" is 0s, Reels open, the raised limit applies | |

To skip the wait you can set the phone's date to tomorrow, which also resets. But after you set it
back, ReelGuard stays on that newer day, so there is **no second reset** when that date really
arrives.

## When something fails

1. ReelGuard → **Settings → Detection check** → turn on **Record all element names**.
2. Open Instagram, show the screen that went wrong for about 10 seconds, then go Home.
3. Back in ReelGuard, tap **Copy diagnostic report** and paste it into an issue or your chat with
   the developer, with the test number and the details from "Before you start".

The report holds Instagram's internal element names and their sizes, never text, names, messages or
images. Without it, a detection problem can't be fixed.

To stop ReelGuard at any time, switch its Accessibility service off or uninstall it.
