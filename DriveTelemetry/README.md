# Drive Telemetry

An Android trip dashboard for the driver's seat, written in Kotlin with Jetpack Compose and Room.

* **Live telemetry from GPS:** speed, distance, altitude and time for the trip, and how long the trip was spent in each speed zone (11 zones of 10 km/h), with the share of the trip as a percentage.
* **Auto start and pause:** a trip can start by itself when you begin moving and pause when you stop. The speed limit for this is set on the dashboard.
* **Trip history:** finished trips are saved on the phone (Room database). Each one can be exported to CSV and shared, or deleted.
* A foreground service keeps GPS running with the screen off, with a notification you can use to stop the trip.
* Min SDK 26 (Android 8), target SDK 35 (Android 15). The speed and distance maths is in `TelemetryEngine.kt`, which has unit tests.

## Permissions

| Permission | Why |
|---|---|
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | GPS speed, distance and altitude. |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_LOCATION` | Keeps tracking while the screen is off (Android 14 and newer). |
| `POST_NOTIFICATIONS` | The notification of the running trip (Android 13 and newer). |

Trip data stays on the phone. The only way it leaves is when you share a CSV yourself.

## Build

1. Install JDK 17 and the Android SDK (platform 35).
2. Copy `local.properties.example` to `local.properties` and set `sdk.dir`.
3. Run (on Windows use `gradlew.bat`):

```bash
./gradlew assembleDebug        # App/build/outputs/apk/debug/App-debug.apk
./gradlew testDebugUnitTest
```

`assembleRelease` is signed with the debug key, so it installs but is not for the Play Store. Use your own keystore before publishing.

## Get the APK from GitHub

The workflow `.github/workflows/BuildApk.yml` in the repository root builds this app on every push to `main`. Open the **Actions** tab, pick the latest run, and download `DriveTelemetryDebug` from **Artifacts**.
