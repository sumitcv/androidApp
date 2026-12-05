# Drive Telemetry

An Android trip dashboard for the driver's seat, written in Kotlin with Jetpack Compose and Room.

* **Live telemetry from GPS:** speed, distance, altitude and time for the trip, and how long the trip was spent in each speed zone (11 zones of 10 km/h), with the share of the trip as a percentage.
* **Four large tabs** (at least 60 dp tall, easy to tap in a car): **Drive**, **Trips**, **Saved Spots** and **Settings**. On a tablet the screens use two panes; on a phone they stay in one column.
* **Auto start and pause:** a trip can start by itself when you begin moving and pause when you stop.
* **Speed alert:** a beep and/or an **offline voice** (Android's own text-to-speech with a voice installed on the phone, no internet). The limit changes with -5, -1, +1 and +5 km/h buttons and a slider, and the voice has a cooldown (5 to 120 seconds) so it never talks every second. If no offline voice is installed, the beep is used.
* **Parking spot saved automatically** when a trip stops (position, time and accuracy). You can pin it, move it to where you are now, rename it, and open it in Google Maps (`geo:` link, with the Google Maps web address as a fallback).
* **Save Location:** one big button on the Drive screen keeps the newest GPS position (latitude, longitude, altitude, accuracy, time) with no dialog. A message offers RENAME afterwards. Tapping any saved spot opens Google Maps.
* **Harsh braking, harsh acceleration and sharp turns** are found from the GPS speed and heading and confirmed by the phone's motion sensor. Sensitivity (Low, Medium, High) and a 5-second calibration for a loose phone mount are in Settings. The events appear in the trip details, not on the driving screen.
* **Trip history:** finished trips are saved on the phone (Room database), with their events. Each trip can be exported to CSV and shared, or deleted.
* A foreground service keeps GPS running with the screen off, with a notification you can use to stop the trip.
* Min SDK 26 (Android 8), target SDK 35 (Android 15). The speed and distance maths is in `TelemetryEngine.kt`, the harsh-event rules in `DrivingEvents.kt` and the alert rules in `AlertRules.kt`; all three have unit tests.

## Permissions

| Permission | Why |
|---|---|
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | GPS speed, distance and altitude. |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_LOCATION` | Keeps tracking while the screen is off (Android 14 and newer). |
| `POST_NOTIFICATIONS` | The notification of the running trip (Android 13 and newer). |

The motion sensor and the offline voice need no permission. Trip data, parking spots and saved spots stay on the phone. The only way they leave is when you share a CSV yourself or open a spot in Google Maps.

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
