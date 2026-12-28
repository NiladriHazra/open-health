<div align="center">

<img src="docs/images/icon.png" width="96" alt="">

# Open Health

**The app that reads your day back to you.**

Recovery, strain, sleep, food and stress from the watch you already wear, worked out on your Android phone.

[Website](https://open-health.klipeo-scheduling.workers.dev) · [Install](#install) · [Build it](#build-it) · [How it works](#how-it-works)

<img src="docs/images/screens.webp" alt="Home, Sleep, Strain, Food and Atom, shown with sample data">

<sub>Real screens, sample data.</sub>

</div>

## What it does

- **Three scores a day.** Strain, Recovery and Sleep, each with the readings behind it.
- **Stress and energy** through the day, from your heart rate.
- **Food.** Search, scan a barcode, describe a meal or photograph it, then see what it adds up to.
- **Training.** Plans, live workouts, a plate calculator and a map of which muscles are fresh.
- **Biological age**, as an estimate with its confidence shown.
- **Atom**, a chat that answers from your own readings and can log things for you.
- **On your wrist and home screen.** A Wear OS companion and a set of widgets.

It reads from [Health Connect](https://developer.android.com/health-and-fitness/guides/health-connect), so any watch or app that shares there can feed it.

## Install

1. Open the [newest release](https://github.com/NiladriHazra/open-health/releases) on your phone and download the `.apk` file.
2. Android asks once whether your browser may install apps. Allow it, then tap Install.
3. Choose what Open Health may read in Health Connect, then turn on sharing in your watch's own app.

This is a beta, so expect rough edges. Google sign-in in the released app is still being checked. If it fails for you, please open an issue.

<details>
<summary>Check your download</summary>

Each release lists the file's SHA-256. Every version is signed with this certificate:

```
66:0C:FD:35:3B:04:18:57:F7:0C:0F:91:BC:4D:BE:C5:98:A4:C6:16:85:6D:4C:46:87:5B:4F:5C:CA:17:77:30
```

</details>

## Build it

You need JDK 21, Android SDK platform 37.1 and a phone or emulator on Android 12 or later.

1. **Get Samsung's library.** Download the [Samsung Health Data SDK](https://developer.samsung.com/health/data/overview.html) and save its `.aar` as `app/libs/samsung-health-data-api-1.1.0.aar`. Its licence doesn't let us include it. You need it even if you don't use a Samsung watch.
2. **Build and install.**

   ```sh
   ./gradlew :app:installDebug
   ```

3. **Look around with sample data.** No watch or account needed. The debug build has a review screen with made-up readings:

   ```sh
   adb shell am start -n dev.watchtracker/.TodayPreviewActivity
   ```

Run the tests with `./gradlew :app:testDebugUnitTest`.

### Optional settings

Put these in `local.properties`, which Git ignores. Without them, sign-in, Atom, weather and friends stay offline.

| Setting | What it's for |
| --- | --- |
| `OPENWATCH_WORKER_URL` | Your own copy of the [server](server/cloudflare/README.md) |
| `GOOGLE_WEB_CLIENT_ID` | Google sign-in |
| `STRAVA_CLIENT_ID`, `STRAVA_CLIENT_SECRET` | Trying Strava in a debug build |

For the watch app, also put the Samsung Health Sensor SDK at `wear/libs/samsung-health-sensor-api.aar`, then run `./gradlew :wear:assembleDebug`.

## How it works

```
watch  →  its own app  →  Health Connect  →  Open Health
                                              ├─ scores, on the phone
                                              └─ Atom, weather, friends  →  your Worker, only if you use them
```

| Folder | What's inside |
| --- | --- |
| [`app`](app) | The Android app: Kotlin and Jetpack Compose |
| [`app/…/domain`](app/src/main/java/dev/watchtracker/domain) | How every score is calculated, with no Android code in the way |
| [`wear`](wear) | The Wear OS companion |
| [`server`](server) | The Cloudflare Worker behind sign-in, Atom, weather and friends |
| [`docs`](docs) | [Finer details](docs/GUIDE.md) and [what a Galaxy Watch shares](docs/galaxy-watch-7.md) |

The code still uses its first name, OpenWatch, in places such as the package `dev.watchtracker`.

## Your data

- Scores are worked out on the phone. Uploading health summaries is off until you turn it on.
- When you use Atom or photo logging, your message, the photo and the readings it needs go to an AI provider.
- Weather sends a rounded location, never your health data.

**For information only.** The scores are estimates. Open Health isn't a medical device and doesn't diagnose anything.

## Helping out

Bug reports and pull requests are welcome. Please keep health data, and screenshots that show it, out of issues. For a change to a screen, add a before and after picture made with sample data.

## Licence

[Apache 2.0](LICENSE). Some parts belong to others: see [THIRD_PARTY.md](THIRD_PARTY.md).
