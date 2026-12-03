# RF Signal & 5G Monitor — build guide

Min SDK 30 (Android 11) · Target/compile SDK 35 (Android 15) · Kotlin 2.0.21 · Jetpack Compose (Material 3) · AGP 8.7.3 · Gradle 8.11.1

## Project structure

```
RFSignalMonitor/
├── settings.gradle.kts            # repositories + :App module
├── build.gradle.kts               # plugin versions
├── gradle.properties
└── App/
    ├── build.gradle.kts           # SDK levels, Compose, dependencies, release signing
    ├── proguard-rules.pro
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml          # location, READ_PHONE_STATE, INTERNET, <queries>
        │   ├── res/values/strings.xml
        │   └── java/com/local/rfsignalmonitor/
        │       ├── RFMonitorApp.kt          # Application + AppContainer (manual DI)
        │       ├── MainActivity.kt          # Compose host, permission gate, onResume → refresh step 2
        │       ├── domain/                  # pure Kotlin, no Android types
        │       │   ├── Models.kt            # SimSnapshot, LTEMetrics, NRMetrics, NetworkMode, Ping*, RefreshLogEntry
        │       │   ├── SignalMath.kt        # EARFCN/NR-ARFCN → band, TA → distance, thresholds, ping stats
        │       │   └── Repositories.kt      # TelephonyRepository, PingRepository, RadioToolsRepository
        │       ├── data/
        │       │   ├── TelephonyRepositoryImpl.kt  # per-SIM TelephonyCallback (12+) / PhoneStateListener (11) + 2 s poll
        │       │   ├── CellInfoParser.kt           # CellInfo/SignalStrength/DisplayInfo → domain, OEM diag parser
        │       │   ├── PingRepositoryImpl.kt       # ICMP via system ping, TCP-handshake fallback
        │       │   └── RadioToolsRepositoryImpl.kt # RadioInfo/Testing intents, *#*#4636#*#*, airplane settings
        │       └── ui/
        │           ├── MonitorViewModel.kt  # StateFlow UI state, 60 s history, ping, Smart Refresh
        │           ├── DashboardScreen.kt   # SIM tabs, gauges, LTE/NR/identity cards, tools, ping
        │           ├── Components.kt        # ArcGauge, MetricTile, SignalHistoryChart, SectionCard
        │           ├── PermissionGate.kt    # rationale → request → denied / "don't ask again" → settings
        │           └── Theme.kt             # dark palette + grade colours
        └── test/java/com/local/rfsignalmonitor/SignalMathTest.kt
```

## Build with Android Studio

1. **File → Open** and choose the `RFSignalMonitor` folder. Let Gradle sync (it downloads the dependencies once).
2. If asked, install **Android SDK Platform 35** (SDK Manager).
3. Connect the phone (USB debugging on) and press **Run ▶**, or use **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
4. The APK is at `App/build/outputs/apk/debug/App-debug.apk`.

## Build from the command line (Gradle CLI)

The Gradle wrapper (`gradlew`, `gradlew.bat`) is in this folder, so nothing needs installing except JDK 17 and the Android SDK. On Windows use `gradlew.bat`.

```bash
# debug APK  →  App/build/outputs/apk/debug/App-debug.apk
./gradlew assembleDebug

# unit tests (band math, TA distance, thresholds, ping stats)
./gradlew testDebugUnitTest

# release APK (minified)  →  App/build/outputs/apk/release/App-release.apk
./gradlew assembleRelease

# install on a connected phone (main user only, skips a work profile)
adb install -r --user 0 App/build/outputs/apk/debug/App-debug.apk
```

### Release signing
`assembleRelease` is signed with the **debug key** so it installs straight away. Before sharing it publicly, create your own key and point `signingConfig` in `App/build.gradle.kts` at it:

```bash
keytool -genkeypair -v -keystore rfmonitor.jks -alias rfmonitor -keyalg RSA -keysize 2048 -validity 10000
```

## What Android does and does not allow (by design, not a bug)

| Wanted | Status |
|---|---|
| RSRP / RSRQ / SINR / RSSI / CQI / TA (LTE) | ✅ public API (values depend on what the modem reports) |
| SS-RSRP / SS-RSRQ / SS-SINR / CSI values (NR) | ✅ public API |
| NR CQI | ✅ Android 13+ (`getCsiCqiReport`) |
| NR timing advance | ✅ Android 14+ (`getTimingAdvanceMicros`), else N/A |
| Band, EARFCN, NR-ARFCN, PCI, TAC, CI/NCI, MCC/MNC | ✅ (needs Location switched on) |
| Bandwidth | LTE from `CellIdentityLte`; NR estimated from `ServiceState.getCellBandwidths()` |
| BER, BLER/FER, Rx/Tx AGC, MCS | 🔒 modem-internal; shown only if the OEM HAL prints them in `SignalStrength.toString()` |
| Toggle airplane mode / force NR-only from the app | 🔒 system-only; the app opens the right screens instead |
| Background location | Not requested: the app only reads the radio while it is open |
