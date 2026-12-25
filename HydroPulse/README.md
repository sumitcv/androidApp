# HydroPulse v5

Offline Android health monitor: water, blood pressure, sugar, medicine courses, vitals and a
combined health report. Kotlin, Jetpack Compose, Material 3, Room (SQLite) and WorkManager.
No internet permission; everything stays on the phone.

## Tabs

| # | Tab | What it does |
|---|-----|--------------|
| 1 | Water | Presets (Sip 30, Half Glass 125, Cup 180, Glass 250, Bottle 500 ml) and custom ml with live litres, goal bar (weight × 33 ml, 1.8–4.0 L), day-by-day logs, 30-min reminder toggle, last-7-days table, CSV |
| 2 | BP | Systolic / diastolic / pulse, context (Morning Rested, Evening, After Coffee, Post-Drive), range flag, history, CSV |
| 3 | Sugar | Fasting, Post-Meal (PP), Random in mg/dL with range flag, history, CSV |
| 4 | Meds & Course | Add course (system, start, days, 1x–4x/day, slot times, dose, timing rule), today checklist, day grid (done / partial / missed), timestamped audit log, CSV |
| 5 | Health Report | Overall verdict, narrative, 5 cards (Hydration, BP, Sugar, Medicines, Vitals & BMI), CSV, share text, print / save as PDF |
| 6 | Vitals & Export | Weight, SpO2, sleep, energy 1–5, history, CSV export of every section |
| 7 | Profile | Age, weight, height, live BMI and water goal |

The top strip shows Water Today, latest BP, latest sugar, meds taken/due today and the overall status.

Reminders run every 30 minutes from 07:00 to 22:00 until the day's goal is met. The notification
has **+180 ml**, **+250 ml** and **Snooze 30m** buttons that work without opening the app.

## Build

You need JDK 17 and the Android SDK (platform 35). Point Gradle at the SDK once:

```powershell
Copy-Item local.properties.example local.properties
```

Edit `local.properties` so `sdk.dir` is your SDK path, then from this folder:

```powershell
.\gradlew.bat :App:assembleDebug
```

```powershell
.\gradlew.bat :App:assembleRelease
```

```powershell
.\gradlew.bat :App:testDebugUnitTest
```

Outputs:

- `App\build\outputs\apk\debug\App-debug.apk`
- `App\build\outputs\apk\release\App-release.apk` (signed with the debug key so it installs for testing; use your own keystore for the Play Store)

## Install

With USB debugging on and the phone connected:

```powershell
adb devices
```

```powershell
adb install -r App\build\outputs\apk\debug\App-debug.apk
```

```powershell
adb shell am start -n com.hydropulse/.MainActivity
```

Without ADB: copy the APK to the phone (USB, Drive, email), open it in Files and allow
"Install unknown apps" for that app when Android asks. Allow notifications on first launch so
the 30-minute reminders can appear.

## Optional backend (Phase 2): office email / chat reminders

`Backend/HydroPulseServer.py` is a small FastAPI + SQLite + APScheduler service. Every 30 minutes
in office hours it messages each user who is below their goal, by email (SMTP) and/or a chat
incoming webhook (Slack, Google Chat or Teams), with one-click links like
`/log?ml=180&token=...`. It is separate from the app; the phone app does not sync with it.

```powershell
cd Backend; python -m venv .venv; .\.venv\Scripts\Activate.ps1; pip install -r requirements.txt
```

```powershell
$env:HP_ADMIN_KEY = "pick-a-long-secret"; $env:HP_BASE_URL = "http://your-office-host:8000"; uvicorn HydroPulseServer:app --host 0.0.0.0 --port 8000
```

Add a user (the response contains their personal token and links):

```powershell
Invoke-RestMethod -Method Post -Uri http://localhost:8000/users -Headers @{ "X-Admin-Key" = $env:HP_ADMIN_KEY } -ContentType "application/json" -Body '{"name":"Asha","email":"asha@example.com","weightKg":62}'
```

Settings (environment variables): `HP_DB`, `HP_BASE_URL`, `HP_ADMIN_KEY`, `HP_OFFICE_START` (9),
`HP_OFFICE_END` (18), `HP_OFFICE_DAYS` (mon-fri), `SMTP_HOST`, `SMTP_PORT` (587), `SMTP_USER`,
`SMTP_PASS`, `SMTP_FROM`. Other endpoints: `/snooze?token=`, `/today?token=`, `/export.csv?token=`.
The token in each link is the only credential, so serve it over HTTPS on your office network.

HydroPulse is for self-tracking and is not a medical device.
