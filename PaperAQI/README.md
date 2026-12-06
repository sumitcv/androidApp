# Paper AQI — CPCB AQI & Weather (Jetpack Compose)

Open this folder in Android Studio (Ladybug or newer) and let Gradle sync. It downloads Gradle 8.9 automatically.
Requirements: JDK 17, compileSdk 35, minSdk 26. Data comes from Open-Meteo, which is free and needs no API key.

Structure (App/src/main/java/com/paperaqi):
- MainActivity.kt: edge-to-edge setup and the paper theme
- Data/: Retrofit API and DTOs, OkHttp setup, repository, DataStore (pinned cities and the offline hero cache), Fused location and Geocoder
- Domain/: models, the CPCB AQI calculator, plain-language weather text
- UI/: ViewModel, home screen, hero card with a speedometer gauge, pinned table, theme

CLI build (wrapper included): copy `local.properties.example` to `local.properties` and set your SDK path (Android Studio does this for you), then run `.gradlew.bat assembleDebug` (Windows) or `./gradlew assembleDebug`. The APK lands in `App/build/outputs/apk/debug/App-debug.apk`.
