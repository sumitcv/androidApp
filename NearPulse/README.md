# NearPulse (आसपास) — Live GPS Nearby Radar & City Explorer (Jetpack Compose)

Requirements: JDK 17, compileSdk 35, minSdk 26. Data comes from Google Places API (New); location from Google Play Services Fused Location.

## Setup
1. Copy `local.properties.example` to `local.properties`, set `sdk.dir`, and add `PLACES_API_KEY=your_key`.
2. In Google Cloud, enable **Places API (New)** (billing must be on). If you restrict the key to Android apps, add package
   `com.nearpulse.app` with your signing SHA-1 — the app sends `X-Android-Package` / `X-Android-Cert` headers.
3. `./gradlew assembleDebug` (or `.\gradlew.bat assembleDebug`). The APK is `App/build/outputs/apk/debug/App-debug.apk`.

Without a key the app shows a setup banner; debug builds also offer "Preview with demo places" (sample data marked DEMO).

## Features
- **📍 Nearby GPS**: live address, coordinates, ±accuracy, `Live: ON / PAUSED`, Refresh, radius chips (500m–5km),
  a filter bar (press search on the keyboard to also ask Places), and subject chips auto-built from the returned `types`
  with live counts. Tapping a subject runs one targeted, cached Nearby Search for that subject.
- **🏙️ City Explorer**: Text Search with no location bounds for any city, with topic pills (Highlights, Markets, Historic, Food Streets).
- **Views**: ☰ Compact (default), 🗂 Card, 📊 Table. Tapping a place opens a detail sheet with address, specialty, hotel
  stars/tariff (when the name/summary/price level shows it), walk/drive estimates, 📞 Call Now and 🧭 Start Navigation.
- **Themes** (saved in DataStore): Emerald Slate, Warm Paper, Cyber Indigo. **Language**: `हिन्दी + EN` / `EN Only`.

## Quota protection
- Distances are recomputed on-device on every 4-second GPS fix (no network).
- A new Places call only happens on the first fix, when Live is ON and you have moved ≥ 200 m, or when you change
  radius, subject, search text or tab, or press Refresh.
- Minimal `X-Goog-FieldMask`; responses cached in memory for 10 minutes keyed by rounded (lat, lng), radius and query.
  The GPS card shows the session's API calls vs cache hits.

## Structure (App/src/main/java/NearPulse, package com.nearpulse.app)
- `PlacesApiClient.kt` — Nearby/Text Search, field mask, 10-minute cache
- `LocationTracker.kt` — Fused location stream, one-shot fixes, Geocoder
- `NearPulseViewModel.kt` — two-tier tracking, fetch rules, derived UI state
- `PlaceModels.kt`, `Formatters.kt`, `PrefsStore.kt`, `DemoPlaces.kt`
- UI: `NearPulseApp.kt`, `NearbyScreen.kt`, `CityExplorerScreen.kt`, `PlaceViews.kt`, `PlaceDetailSheet.kt`, `CommonUi.kt`, `AppTheme.kt`
