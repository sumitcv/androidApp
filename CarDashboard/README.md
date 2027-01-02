# Car Dashboard

An Android dashboard for a phone or tablet fixed in a car or on a two-wheeler. Native Android views, no libraries; the release APK is about 0.2 MB.

## Screens

On a tablet:

| Home | On the way |
|---|---|
| ![Home with speed, map, tyres and the song that is playing](Docs/Screenshots/TabletHome.png) | ![Map turned with the road, next turn in 260 metres](Docs/Screenshots/TabletRoute.png) |

| Media | Papers |
|---|---|
| ![Song, singer, album and cover beside the music apps](Docs/Screenshots/TabletMedia.png) | ![Insurance, PUC, RC and service dates](Docs/Screenshots/TabletPapers.png) |

| Fuel | Night colours, phone on its side |
|---|---|
| ![Fill-up form with the average and past fill-ups](Docs/Screenshots/TabletFuel.png) | ![The route in the Gold night colours](Docs/Screenshots/PhoneNight.png) |

On a phone:

| Home | Press Start | On the way | Colours |
|---|---|---|---|
| ![Home on a phone](Docs/Screenshots/PhoneHome.png) | ![The whole way with the Start button](Docs/Screenshots/PhoneStart.png) | ![Next turn on a phone](Docs/Screenshots/PhoneRoute.png) | ![Five day and five night colour sets](Docs/Screenshots/PhoneColours.png) |

Drawn by the app's own tests with sample data. Map © OpenStreetMap contributors.

## What it does

- **Home:** speed with a limit warning, trip distance, average and top speed, map, music buttons.
- **Maps:** search a place, see the whole way, press Start. The map then turns with the road, shows the next three turns and speaks them in Hindi (English if the phone has no Hindi voice). It finds a new way when you leave the route.
- **Saved places:** one button saves the spot where you are; name it later.
- **Media and Apps:** name, singer, album and cover of the song that is playing, its buttons, and shortcuts. Android ties the song name to "Notification access"; the app asks for it and reads no notifications. Video apps open only when the car is parked.
- **Fuel:** fill-ups and the average per litre (full tank to full tank).
- **Papers:** insurance, PUC, RC and service dates, with a notice 15 or 30 days before.
- **Several vehicles**, each with its own data, and ten colour sets for day, night and e-ink.

Not connected yet: tyre pressure sensors and the air quality sensor. Both show a dash. There is no traffic information.

## Internet and privacy

Vehicles, fuel, papers and saved places stay in the app's private folder on the phone. Uninstalling the app deletes them. These go out to other services:

| What | Where |
|---|---|
| Map pictures around you | OpenStreetMap tile server |
| Start and end of a route | Valhalla server of FOSSGIS (`valhalla1.openstreetmap.de`) |
| Search words and your rough area | Photon (`photon.komoot.io`) and the phone's own Geocoder |

These are free public servers for light personal use. Map data © OpenStreetMap contributors.

## Build

Needs JDK 17 and the Android SDK (platform 36). Put the SDK path in `local.properties` as `sdk.dir`.

```
./gradlew :App:testDebugUnitTest
./gradlew :App:assembleRelease
```

The release APK is signed with the local debug key, so it is for personal installs only. The tests draw every screen for a phone, a tablet and a bike into `App/build/Screens`, and drive a recorded route in Delhi.

## Code

| File | Holds |
|---|---|
| `Model`, `Store` | Vehicles, fuel, papers, places, and the saved file |
| `DriveSource`, `TripMeter` | GPS, speed and trip |
| `Finder`, `Route`, `Guide`, `GuideBar` | Search, the route, turn calls and voice, the bars on the map |
| `MapPane`, `TileStore` | The map and its picture store |
| `HomePage`, `MorePages`, `Panels`, `Kit`, `Palettes` | Screens, sheets, building blocks and colours |

The font is a small part of Roboto Condensed.
