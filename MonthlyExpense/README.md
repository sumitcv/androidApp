# Monthly Expense

An Android app for planning and tracking monthly expenses. It works fully offline and has no internet permission. The release APK is about 2 MB.

## What it does

- **Month:** expenses grouped by category, with paid ticks, due dates, limits, split amounts and savings goals. Any month can be copied into another (merge or replace). Hold an item and drag it to move it to another category.
- **Chart:** spending by category, compared with the month before.
- **Year:** what was paid each month and for each item, with a full history per item. Exports to Excel and PDF.
- **Settings:** five themes, salary, category limits, automatic copy into a new month, backup and restore, app lock, and deleting a month.
- **Reminders:** one notification at about 9 in the morning for bills that are due today or late.

Yearly totals and goals count only expenses that are ticked as paid.

## Build

Needs JDK 17 and the Android SDK (platform 36). Put the SDK path in `local.properties` as `sdk.dir`.

```
./gradlew :App:testDebugUnitTest
./gradlew :App:assembleRelease
```

The release APK is signed with the local debug key, so it is for personal installs only. The tests draw every screen into `App/build/Screens`.

## Code

| Folder | Holds |
|---|---|
| `Domain` | The rules: `Book` is immutable and every change returns a new one. Money is kept in paise. |
| `Data` | The saved file, the backup format, Excel and PDF files, and the app lock |
| `Reminders` | The daily check and its notification |
| `UI` | The screens. `Look.kt` holds the themes. |

`ExpenseModel` connects the screens to the data.

All data stays in the app's private folder on the phone. Uninstalling the app deletes it, so save a backup first.
