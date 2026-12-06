# Paper AQI — CPCB AQI & Weather (Jetpack Compose)

Open this folder in Android Studio (Ladybug or newer) and let Gradle sync. It downloads Gradle 8.9 automatically.
Requirements: JDK 17, compileSdk 35, minSdk 26. Data comes from Open-Meteo, which is free and needs no API key.

Features:
- Hero card for the current GPS location: CPCB AQI gauge, 6 pollutants, temperature, rain, wind, visibility, UV and a walk tip.
- Search a city and press Enter to pin it; pinned table with abbreviated status and sort by AQI, Temp or PM2.5.
- One refresh button in the header updates the GPS location and every pinned city together, with a sync progress bar.
- Exposure History (HISTORY badge on the hero card): readings are saved in a local Room database every hour by WorkManager
  and whenever the app is opened or refreshed. Today / 24h shows hour-by-hour AQI with the places visited; 30 Days shows
  daily averages with a tap-through day breakdown. Records older than 30 days are deleted automatically. Without
  "Allow all the time" location, hourly background logs use the last place the app was opened (marked "last known").

Structure (App/src/main/java/com/paperaqi):
- MainActivity.kt: edge-to-edge setup and the paper theme
- Data/: Retrofit API and DTOs, OkHttp setup, repository, DataStore (pinned cities and the offline hero cache), Fused location and Geocoder
- Data/History/: Room database, exposure logger (throttling and 30-day pruning) and the hourly WorkManager worker
- Domain/: models, the CPCB AQI calculator, plain-language weather text, exposure record and history statistics
- UI/: ViewModel, home screen, hero card with a speedometer gauge, pinned table, theme
- UI/History/: History screen (Today / 24h and 30 Days tabs, day breakdown) and its ViewModel

CLI build (wrapper included): copy `local.properties.example` to `local.properties` and set your SDK path (Android Studio does this for you), then run `.gradlew.bat assembleDebug` (Windows) or `./gradlew assembleDebug`. The APK lands in `App/build/outputs/apk/debug/App-debug.apk`.
