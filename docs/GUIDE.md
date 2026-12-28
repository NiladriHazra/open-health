# Using and checking Open Health

How the finer parts of the app behave, and how to review its screens on an emulator.

## Daily use

- **Health refresh** checks access on resume. While visible, the app normally refreshes every two minutes and responds to watch changes, day boundaries and changes of time zone. Returning after 20 seconds can refresh sooner. Repeated failures back off for up to five minutes. With background read access and a supported Health Connect version, Android schedules a refresh approximately every 15 minutes. Battery settings and system scheduling affect the interval. This is separate from uploading summaries.
- **Weather** is optional. Sign in, open Weather on Today, then pick a city or use your approximate area once. The picker says who gets the area before you choose. The last forecast stays on screen, with its issue time, for up to six hours while a newer one is fetched. The phone remembers that selection until you change it, turn off weather or sign out. It does not track travel. Atom can adjust eligible walking suggestions using hourly forecasts on the phone. Rest, consent and higher-priority plans still take precedence.
- **Nutrition copies** are opt-in. In Nutrition settings, enable food copies and choose the nutrients to include. Open one saved food and review its values before copying it to Health Connect. Use the same entry to replace or remove a copy. Disabling the option or deleting the original leaves existing copies in Health Connect. Open Health excludes its own exports from imported nutrition totals. Before Play distribution, declare the write permission and publish the matching privacy disclosure.
- **Support** lets you review the report text, optional version and optional photo. Signed-in submission issues a receipt only after Cloudflare stores it. Retrying unchanged content uses the same report ID. Guests can share a copy through Android. Selecting a share target cannot confirm delivery.

## Privacy

City search uses Android’s geocoder. Weather requests send coordinates rounded to 0.1° to the Open Health Worker, which looks up the area at [MET Norway](https://api.met.no/weatherapi/locationforecast/2.0/documentation). Forecast data is shared by area, without linking the cache to a user. The app reformats selected forecast hours, units and times under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). It never sends a city name, raw device fix or health readings to the forecast provider.

Submitted support reports are private to Open Health support and automatically expire after 30 days. Review screenshots for personal details before sending. See the [Worker guide](server/cloudflare/README.md) for limits, receipts and deletion behavior.

Scores are calculated on-device. **Sync health summaries** is off by default. Enabling it uploads your profile and up to 14 recent daily summaries to Cloudflare D1. Friends sharing has separate controls.

**Atom memory** is stored locally on Android. Open Atom Intelligence → Manage memory to review, edit, expire or delete facts. The regular chat agent uses up to 30 recent messages plus context that includes active facts. The automatic updater considers six recent messages at most once per minute and returns up to 80 facts. It can miss details. Each thread stores up to 400 messages on disk. The Android chat path does not restore those conversations or local facts from Cloudflare. Relevant facts can be sent to the AI provider when you use Atom.

AI features can send relevant health context and prepared images from photos or PDFs to DeepSeek V4.1 Flash 1214 through Vercel AI Gateway. The signed-in app sends requests through the Worker. Supplying your own API key allows direct gateway requests. API errors never trigger a different model.

## Reviewing the Android UI

Today updates automatically. Look in Profile for sync status and manual refresh. Partial reads preserve the previous successful sync time. Nutrition can show glucose readings from Health Connect when permitted. Open Health doesn’t pair directly with a glucose sensor.

Saved strength routines can be sent from Fitness to a reachable Wear OS watch with the companion installed. The phone waits for a matching receipt from the selected watch. After a timeout, check the watch library before retrying. A timeout leaves delivery uncertain. The watch can browse the received library offline.

Open Customization → Goals for sleep, nutrition and daily water. Sleep and nutrition open their editors. Water shows the automatic target used in Journal.

Widgets use Light by default. Select Glass, Texture or Clear under Appearance to change the background. A previously saved choice is respected.

Macro balance and Net energy can be pinned separately. Macro dots show each nutrient’s share of energy from fat, carbs and protein. The gram labels show logged amounts. Net energy subtracts today’s recorded burn from food intake. Missing meals or a missing burn total leave the result blank. Tap either tile to open today’s nutrition log.

Install the debug APK on an emulator. Use a new output directory for each run. The review activity uses synthetic examples and simulated sign-in and device states.

```sh
python3 app/src/debug/review_onboarding.py /tmp/openwatch-review --only recipe-review pricing profile-sleep reply-visuals macros food-icon
python3 app/src/debug/review_onboarding.py /tmp/openwatch-dashboard --only today past-meals fitness quick manualActivity strain recovery sleep sleep-empty stress energy
adb -e shell am start -W --activity-clear-top -n dev.watchtracker/.TodayPreviewActivity --ez manualActivity true
```

Omit `--only` to capture every setup scenario in light and dark mode. `--dry-run` lists the requested routes without contacting a device. Manual activities entered in TodayPreviewActivity use a temporary log. Real provider permissions, watch sync and signed-in Atom requests need separate checks.

### Scroll checks

Use a dedicated emulator with no profile, account or saved foods. The scroll runner takes screenshots and saves visible accessibility labels in the requested local directory. Keep captures private.

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest -PreviewScreens
adb -e install -r app/build/outputs/apk/debug/app-debug.apk
adb -e install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
python3 app/src/debug/review_scroll.py /tmp/openwatch-review --batch first --only editor catalog-history catalog-facts glucose-setup glucose-readings
```

Choose a new batch name for each run. The runner follows vertical accessibility actions. A route with no forward action may still have gestures or nested sheets. The Home preview keeps its layout in memory. The catalog preview uses example foods and shows nutrition facts after review without saving a meal.
