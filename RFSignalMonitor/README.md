# RF Signal & 5G Monitor

An Android dashboard for the mobile radio: signal strength and quality of the LTE and 5G (NR) cells your SIM is using, band and channel numbers, timing-advance distance, and a ping test. Kotlin and Jetpack Compose, with a pure-Kotlin domain layer that has unit tests.

* Min SDK 30 (Android 11), target SDK 35 (Android 15).
* Needs location and phone-state permission to read the cell data. It asks on first start.

## Build

1. Install JDK 17 and the Android SDK (platform 35).
2. Copy `local.properties.example` to `local.properties` and set `sdk.dir`.
3. Run (on Windows use `gradlew.bat`):

```bash
./gradlew assembleDebug        # App/build/outputs/apk/debug/App-debug.apk
./gradlew testDebugUnitTest
```

The structure and the release signing notes are in [BuildGuide.md](BuildGuide.md).

## Get the APK from GitHub

The workflow `.github/workflows/BuildApk.yml` in the repository root builds this app on every push to `main`. Open the **Actions** tab, pick the latest run, and download `RFSignalMonitorDebug` from **Artifacts**. The APK is signed with the debug key: it installs on a phone but is not for the Play Store.
