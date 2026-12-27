# Namma Metro Pulse Pro: build guide

Offline-first Namma Metro (BMRCL) companion. A left navigation drawer holds six sections: Live Commute Tracker, Metro Timetable, Namma Metro Map, Station Parking Guide, Metro Card Wallet, and Commute History & Insights (Settings sits below a divider).
Min SDK 30 (Android 11) · Target and compile SDK 36 (Android 16) · Kotlin 2.0.21 · Jetpack Compose Material 3 · Room 2.6.1 · DataStore 1.1.1 · OkHttp 4.12 · AGP 8.9.1 · Gradle 8.11.1.
Application id `com.local.nammametropulse.pro`, so it installs next to v1 and v2.

## Build the debug APK

### Android Studio
1. **File, Open**, choose the `NammaMetroPulsePro` folder and let Gradle sync. Accept **Android SDK Platform 36** and **Build-Tools 35** if asked.
2. Connect a phone with USB debugging and press **Run**, or **Build, Build Bundle(s) / APK(s), Build APK(s)**.
3. The file is `App/build/outputs/apk/debug/App-debug.apk`.

### Gradle command line
There is no `gradlew` script here. Create one once with any installed Gradle, or call Gradle 8.11+ directly. `JAVA_HOME` must be JDK 17 and `local.properties` must contain `sdk.dir=<Android SDK path>`.

```bash
gradle wrapper --gradle-version 8.11.1     # one time only

./gradlew assembleDebug                    # App/build/outputs/apk/debug/App-debug.apk
./gradlew testDebugUnitTest                # 141 unit tests
./gradlew assembleRelease                  # App/build/outputs/apk/release/App-release.apk (about 3 MB)

adb install -r --user 0 App/build/outputs/apk/debug/App-debug.apk
```

`assembleRelease` is signed with the **debug key** so it installs directly. Make your own key before sharing it widely (`keytool -genkeypair -v -keystore namma.jks -alias namma -keyalg RSA -keysize 2048 -validity 10000`, then point `signingConfig` in `App/build.gradle.kts` at it).

## Project structure

```
NammaMetroPulsePro/
├── settings.gradle.kts · build.gradle.kts · gradle.properties
├── Docs/MetroDataSample.json              # a file you can host for "Sync Now"
└── App/
    ├── build.gradle.kts
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml          # location, notifications, foreground service, internet, NFC, FileProvider
        │   ├── assets/metro_data.json       # bundled timetable, fares and parking facts
        │   ├── res/xml/file_paths.xml       # the card photo folder shared with the camera app
        │   └── java/com/local/nammametropulse/
        │       ├── MainActivity.kt          # Compose host, permissions, wiring
        │       ├── domain/                  # pure Kotlin, unit-tested
        │       │   ├── Models.kt · ScheduleCalculator.kt · Catchability.kt · TripPlanner.kt · RouteEtaEngine.kt
        │       │   ├── JourneyProgress.kt · CaughtVerifier.kt · CalibrationAdvisor.kt · StationOffsets.kt · TravelMode.kt
        │       │   ├── Timetable.kt         # day kinds, headway windows, generator, validation, viewer rows
        │       │   ├── Fare.kt              # fare slabs, smart-card discount, route length
        │       │   ├── Parking.kt · Wallet.kt · WalletRepository.kt · MetroMap.kt · Repositories.kt
        │       ├── data/
        │       │   ├── MetroNetworkData.kt · MetroGraphRepository.kt   # Purple + Green stations
        │       │   ├── YellowLineData.kt                               # map-only Yellow Line stops
        │       │   ├── MetroDataParser.kt · TimetableSyncService.kt    # JSON parsing, validation, "Sync Now"
        │       │   ├── db/Database.kt                                  # Room entities and DAOs
        │       │   ├── RoomCommuteRepository.kt · RoomWalletRepository.kt (+ parking)
        │       │   ├── DataStoreSettingsRepository.kt · CardImageStore.kt · FusedLocationRepository.kt
        │       ├── service/
        │       │   ├── CommuteTrackingService.kt   # countdown, on-board timeline, interchange alert, fare charge
        │       │   └── CommuteController.kt
        │       └── ui/                          # MainViewModel, ProViewModel, AppRoot (drawer), screens
        └── test/                                # 141 unit tests
```

## The drawer sections

1. **Live Commute Tracker.** Everything from v2: nearest station, travel mode and live GPS speed above 3 m/s, gate buffer 0/30/60/90 s, switch threshold (0 to 300 s, chips 45/60/90/120/180/240), no force-skip with a **Tight Catch** badge, **Lock Current Train**, **Switch to Next Train (+MM:SS)**, the **-30s / -10s / +10s / +30s** nudge buttons with **Save offset for [Station] ([Direction])**, saved routes, the arrival question, GPS-verified **Caught the Train** / **Missed It**, the destination picker (Majestic interchange), the live station timeline, the interchange alert two stations before, and the underground fallback.
2. **Metro Timetable.** Read-only viewer filtered by line, station, direction and Monday / Tuesday to Friday / Saturday / Sunday. See "Data sync" below.
3. **Namma Metro Map.** A vector map drawn from station coordinates: pinch to zoom, drag to pan, double-tap to zoom in, tap a station for details, zoom buttons, legend. Purple, Green and Yellow lines with interchanges (Majestic, RV Road). Your station and, on a journey, the boarding and destination stations are ringed. It needs no image and no network, and stays sharp at any zoom.
4. **Station Parking Guide.** Per station: two-wheeler and four-wheeler facts, a note, and crowd chips **Available / Filling Fast / Full** with "Updated X mins ago". Crowd reports are stored in Room on the phone. Facts you correct are stored too and win over synced and bundled facts.
5. **Metro Card Wallet.** Up to four cards (nickname, 10 to 12 digit number, photo from Camera or Gallery stored in app-private storage and scaled to 1280 px, balance in ₹, last updated). **Check Official Balance** copies the number and opens the portal in an in-app WebView. **NFC tap to read** shows the card identifier. **+ Top-up / Edit balance**, a balance history, an "active card" choice, and automatic fare deduction when a trip ends.
6. **Commute History & Insights.** Catch rate per station, recent attempts, and threshold suggestions that you can apply per station.

## Data sync (Metro Timetable)

`assets/metro_data.json` is read first, so the app works with no network. **Sync Now** downloads a JSON document from the address you enter (https only, up to 512 KB), checks it, and keeps a copy on the phone.

```json
{
  "schemaVersion": 1,
  "dataVersion": 2,
  "publishedAt": "2026-12-01",
  "source": "Where this data comes from",
  "timetable": {
    "weekday":  { "lastDepartureMinute": 1380, "windows": [ { "from": "05:00", "to": "07:00", "headway": [15] },
                                                            { "from": "08:00", "to": "11:30", "headway": [5], "coreHeadway": [4, 3] } ] },
    "saturday": { "...": "optional, falls back to weekday" },
    "sunday":   { "lastDepartureMinute": 1380, "windows": [ { "from": "07:00", "to": "23:00", "headway": [10] } ] }
  },
  "fares":   { "label": "...", "smartCardDiscountPercent": 5, "maxFare": 95, "slabs": [ { "upToKm": 2, "fare": 11 } ] },
  "parking": { "stations": [ { "code": "IDN", "twoWheeler": true, "fourWheeler": false, "note": "..." } ] }
}
```

* Every section is optional. A section that fails the checks (overlapping windows, headway outside 1 to 60 minutes, falling fares, and so on) is dropped and named in the sync message; the rest is still used.
* **`timetable.trains`** (see `Docs/MetroDataSample.json`) lists every train: per line and direction, `stops` holds `[code, arrive, depart]` in seconds after leaving the terminal, and `days` holds the departures from each starting station. When it is present the countdown uses it and ignores the `windows`. A synced `timetable` without `trains` replaces it, and goes back to the rougher `windows` estimate.
* **New BMRCL timetable:** get https://github.com/Vonter/bmrcl-gtfs and unzip its `gtfs/bmrcl.zip`, then run `python -I Tools/BuildTrainSchedule.py <unzipped feed folder> <its schedule folder> App/src/main/assets/metro_data.json <dataVersion> <date>` with a higher `dataVersion`.
* **Version check:** a file is applied only when its `dataVersion` is higher than the one in use; otherwise the message says "Already up to date".
* A failed download (no network, bad file, wrong schema) never changes the data in use.
* The synced timetable also drives the trip countdown, the route ETAs and the timeline, not only the viewer.
* Host `Docs/MetroDataSample.json` (for example as a GitHub Raw file or a Firebase Hosting file) and paste its https address into the Timetable screen. No address is built in, so nothing is contacted until you set one.

## Things to know before relying on it

* **Fares are an estimate.** BMRCL revised fares in February 2025 and again by about 5% in February 2026. The full 2026 slab table could not be confirmed, so the bundled table is the 2025 slabs plus 5% (₹11 to ₹95), with a 5% smart-card discount. The distance is the sum of straight lines between stations, not the track length. A synced `fares` section replaces the table, and you can correct a balance by hand any time.
* **The balance portal address** (`https://nammametro.agsindia.com`) was named in third-party reports about the RBL Bank Namma Metro NCMC card, and no official BMRCL address could be confirmed. It is editable in the wallet settings (a card from another issuer may use a different portal, for example `https://transit.sbi`). Check the address with BMRCL or your card issuer before entering anything on it. Inside the WebView only that host and its subdomains can be opened; the card number is filled into a box only if the page has one named like a card field, and nothing is ever submitted for you. The page shows the balance, which you then type into the wallet: the app cannot read it from the page.
* **NFC:** the Namma Metro closed-loop card keeps its balance in an encrypted chip that only BMRCL's system reads, so tap-to-read shows the identifier and chip type only. The app says so on screen.
* **Parking facts are mostly "not verified".** Only a few stations have facts from press reports and BMRCL documents (Indiranagar, Majestic, Hosahalli, Attiguppe), and those are older snapshots. A station shows "not verified" rather than a guess. Crowd chips are reports made on this phone only; the sync file can carry facts, not crowd levels.
* **Yellow Line** (RV Road to Bommasandra) is on the map only, from OpenStreetMap (ODbL, 2026-12-01). Routes, timetables, parking and fares cover the Purple and Green lines. Pink Line is not included.
* Station positions, codes and timings for Purple and Green are as in v2: positions from OpenStreetMap; train times from BMRCL's published timetable (June 2026) through the unofficial bmrcl-gtfs dataset. BMRCL publishes times at the starting stations only and does not list every short trip, so times at other stations are modelled and can be a couple of minutes off.
* Not run on a device yet in this build: camera capture, gallery picking, the WebView, NFC and the drawer have been compiled and unit-tested (parsers, rules, geometry, fare maths) but not tried by hand.

## Permissions

| Permission | Why | If denied |
|---|---|---|
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | Nearest station, reach time, GPS check, timeline re-sync | Manual station picker; taps stay `MANUAL_UNVERIFIED` |
| `POST_NOTIFICATIONS` (Android 13+) | Lock-screen countdown and interchange alert | Works inside the app |
| `FOREGROUND_SERVICE` + `_LOCATION` + `_SPECIAL_USE` | Keeps the commute running | n/a |
| `VIBRATE` | Interchange alert and arrival | n/a |
| `INTERNET` | Timetable sync and the balance portal only | Everything else works offline |
| `NFC` | Tap-to-read in the wallet | Wallet works without it (the phone may have no NFC) |

The camera needs no permission: the system camera app writes the photo into the app's private folder through a FileProvider that shares only that folder.
