# Namma Metro Plus (Namma Metro Pulse Pro)

An offline-first Android companion for Bengaluru's Namma Metro (BMRCL) commuters, written in Kotlin with Jetpack Compose.

* Live commute tracker: nearest station, countdown to the train, a Tight Catch badge instead of skipping trains, lock and switch controls, live nudges and saved per-station offsets, GPS-verified "Caught the Train", and a live station timeline with interchange alerts.
* Metro timetable with an optional JSON sync, an offline vector map (Purple, Green and Yellow lines), a station parking guide, and a wallet for up to four metro cards.
* Min SDK 30 (Android 11), target SDK 36 (Android 16).

## Build

1. Install JDK 17 and the Android SDK (platform 36, build-tools 35).
2. Copy `local.properties.example` to `local.properties` and set `sdk.dir`.
3. Open this folder in Android Studio and press Run, or from a terminal:

```bash
./gradlew assembleDebug                  # App/build/outputs/apk/debug/App-debug.apk
./gradlew testDebugUnitTest
```

On Windows use `gradlew.bat` instead of `./gradlew`. The wrapper downloads Gradle 8.11.1 by itself the first time.

## Get the APK from GitHub

The workflow in `.github/workflows/BuildApk.yml` builds the app on every push to `main`. Open the **Actions** tab, pick the latest run, and download the `NammaMetroPlusDebug` file from **Artifacts**. Pushing a tag that starts with `v` (for example `v3.0`) also publishes the APK files on the **Releases** page. These APKs are signed with the debug key: they install on a phone, but are not for the Play Store.

The full guide, with the structure, the data-sync file format and the known limits, is in [BuildGuide.md](BuildGuide.md).

## Good to know

* Train times follow the timetable BMRCL publishes (June 2026), train by train; they are not live. BMRCL gives times at the terminals only, so times at the stations between can be a couple of minutes off.
* The fare table, the balance portal address and most parking facts are not verified against BMRCL. Read the "Things to know" section of the guide.
* No API keys or passwords are in this code. `local.properties` and signing keys are ignored by Git.

## Credits

Station positions and codes: (c) OpenStreetMap contributors, available under the Open Database Licence (https://www.openstreetmap.org/copyright).
Train times: BMRCL timetables, via the unofficial [bmrcl-gtfs](https://github.com/Vonter/bmrcl-gtfs) dataset (ODbL 1.0).
