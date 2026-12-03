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
gradle wrapper --gradle-version 8.11.1   # one time only
./gradlew assembleDebug                  # App/build/outputs/apk/debug/App-debug.apk
./gradlew testDebugUnitTest
```

The full guide, with the structure, the data-sync file format and the known limits, is in [BuildGuide.md](BuildGuide.md).

## Good to know

* Train times follow the typical BMRCL pattern; they are not live. Segment times are estimates.
* The fare table, the balance portal address and most parking facts are not verified against BMRCL. Read the "Things to know" section of the guide.
* No API keys or passwords are in this code. `local.properties` and signing keys are ignored by Git.

## Credits

Station positions and codes: (c) OpenStreetMap contributors, available under the Open Database Licence (https://www.openstreetmap.org/copyright).
