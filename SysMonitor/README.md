# SysMonitor

A small Android system monitor written in plain Java, with no Gradle and no libraries.

* **Home screen widget** "SysMonitor (CPU / RAM)": CPU use of every core, the overall CPU use, and RAM.
* **App screen:** live line graphs, a short history, and the RAM used by each app.
* **Alerts:** a notification when a limit you set is crossed.
* Works on phones and tablets (a wide layout for screens of 600 dp and more).
* Min SDK 26 (Android 8), target SDK 34.

## Permissions

| Permission | Why |
|---|---|
| `POST_NOTIFICATIONS` | Limit alerts (Android 13 and newer). |
| `PACKAGE_USAGE_STATS` | The RAM of each app. Switch on "Usage access" for SysMonitor in Settings. |
| `QUERY_ALL_PACKAGES` | Showing the name of every app in the RAM list. |
| `DUMP` | Reading the memory table of running apps. Android only grants it through adb: `adb shell pm grant com.local.sysmonitor android.permission.DUMP`. Without it the per-app RAM list stays empty. |

## Build (Windows)

The script `Build.ps1` builds the APK with the Android build tools directly: aapt2, javac, d8, zipalign and apksigner.

1. Install JDK 17 and the Android SDK with platform 34 and build-tools 34.0.0 (the script looks in `%LOCALAPPDATA%\Android\Sdk`).
2. Run:

```powershell
powershell -ExecutionPolicy Bypass -File Build.ps1            # builds SysMonitor.apk
powershell -ExecutionPolicy Bypass -File Build.ps1 -Install   # builds and installs over adb (add -Serial <id> for one device)
```

The first run creates a local debug key (`SysMonitorDebug.keystore`, password `android`). That file is not stored in Git and is only for test signing. If your `adb` or SDK is somewhere else, change the paths at the top of `Build.ps1`.

## Build on Linux, macOS or Git Bash

`Build.sh` does the same steps as `Build.ps1`. Set `ANDROID_HOME` to your Android SDK (platform 34 and build-tools 34.0.0) and run:

```bash
bash Build.sh      # builds SysMonitor.apk
```

GitHub Actions uses this script, so every push to `main` builds the APK; download `SysMonitorDebug` from the **Artifacts** of the latest **BuildApk** run in the **Actions** tab.

## Layout

```
SysMonitor/
├── AndroidManifest.xml
├── Build.ps1       Windows build
├── Build.sh        Linux, macOS and Git Bash build (used by GitHub Actions)
├── res/        layouts, drawables, strings, widget description
└── src/com/local/sysmonitor/
    ├── MainActivity.java         main screen
    ├── StatsReader.java          CPU and RAM numbers
    ├── StatsWidgetProvider.java  the home screen widget
    ├── AppMemoryReader.java      RAM of each app
    ├── HistoryStore.java         short history for the graphs
    ├── LineGraphView.java        the graph view
    └── AlertMonitor.java         limit alerts
```
