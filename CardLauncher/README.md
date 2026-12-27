# Card Launcher

A small, fast Android home screen made of plain cards, with a paper-like look. Plain Kotlin and framework Views: no AndroidX, no Compose, no other libraries. The release APK is about 180 KB.

| Home | Categories | All apps |
|---|---|---|
| ![Home page in the Warm theme](Docs/Screenshots/Home.png) | ![Categories page with Health open](Docs/Screenshots/Categories.png) | ![All apps page with the letter rail](Docs/Screenshots/AllApps.png) |

| Colour | Colour dark | Settings | Phone status |
|---|---|---|---|
| ![Home page in the Colour theme](Docs/Screenshots/Colour.png) | ![Home page in the Colour dark theme](Docs/Screenshots/ColourDark.png) | ![Settings page](Docs/Screenshots/Settings.png) | ![Phone status page](Docs/Screenshots/PhoneStatus.png) |

The pictures are from a phone; names, the place and some apps are covered. The Colour and Colour dark pictures show an earlier Home layout, with a battery ring and 16 favourites.

## What it does

* Home on one page without scrolling: place and map buttons, battery, RAM, storage and CPU, missed calls and new messages, quick dial, weather and AQI, network, steps, quick buttons, search and 12 favourite apps.
* Categories (A to Z) and All apps with a letter rail, including apps in the Work profile.
* Five themes: E-ink, Warm, Dark, Colour and Colour dark. The order of the Home cards, the quick buttons and the text size can be changed.
* Min SDK 31 (Android 12), target SDK 35.

## Compared with the phone's own launcher

![Table comparing the size and RAM of Card Launcher and the OnePlus launcher](Docs/Comparison.png)

| | Card Launcher | OnePlus launcher | Difference |
|---|---|---|---|
| App size (APK) | 0.18 MB | about 97 MB | over 500x smaller |
| RAM in the background | 30 MB | 255 MB | about 8x less |
| RAM while open | 86 MB | not measured | – |
| Cold start | about 0.4 s | not measured | – |
| Processor, Home open | about 1% of one core | not measured | – |

Measured on a OnePlus Nord CE4 on 27 December 2026, before the later Home changes. RAM is PSS from `dumpsys meminfo`, one reading each. The OnePlus launcher also runs the Recent apps screen and has more features, so part of its size and RAM goes there.

## Build

1. Install JDK 17 and the Android SDK (platform 36, build-tools 35).
2. Copy `local.properties.example` to `local.properties` and set `sdk.dir`.
3. Open this folder in Android Studio, or run:

```bash
./gradlew :App:assembleRelease     # App/build/outputs/apk/release/App-release.apk
```

On Windows use `gradlew.bat`. The release build is signed with the computer's debug key: it installs on a phone, but is not for the Play Store.

## Privacy

* Every permission is optional; a card whose permission is missing says so or stays empty.
* Weather and AQI come from [Open-Meteo](https://open-meteo.com). It gets the position rounded to 0.1 degree (about 11 km), at most every 30 minutes. The place name comes from the phone's own geocoder.
* Notification access is used only to count. Message text is not read; from a missed call only the number of calls is taken.
* There are no API keys, accounts, ads or analytics.

## App names and icons

`Tools/Packages.txt` gives common apps their name, category and icon. Any other app shows its own name and first letter. To name more apps, put `package=Name` lines in `Tools/PackagesPrivate.txt`, which Git ignores. `Tools/ExportDesign.js` turns both lists into the app's assets; it needs the design prototype, which is not in this repository.

## Good to know

* Android does not let an app switch Wi-Fi, Bluetooth, mobile data or airplane mode, so those buttons slide down the phone's own quick panel.
* It is made for a 1080 x 2412 screen and has only been tried on one phone.
* Steps are counted from the moment the permission is given.
