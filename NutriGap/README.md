# NutriGap — Offline Calorie & Meal-Gap Tracker (Jetpack Compose)

Open this folder in Android Studio (Ladybug or newer) and let Gradle sync. It downloads Gradle 8.9 automatically.
Requirements: JDK 17, compileSdk 35, minSdk 26. The app is 100% offline: it asks for no internet permission and keeps
everything in a local Room database.

Features:
- Colour ePaper look: warm matte paper, 1.5dp ink borders, muted ink colours, rounded cards, custom adaptive launcher icon.
- Setup: age, gender, height, current and target weight, pace (Gentle / Steady / Fast), activity, goal, medical
  conditions and a typed meal gap. Calories come from Mifflin-St Jeor × activity, then a deficit or surplus sized from
  the pace (1 kg ≈ 7,700 kcal), with safety floors (1,200 / 1,500 kcal) and an estimated date to reach the target.
  Targets can be overridden.
- Dashboard: calorie ring (green < 80 %, amber 80–100 %, red over), protein bar, meals today, a live timer toward the
  meal gap, and today's meals with the gap between each.
- Add food by typing: suggestions appear as you type, with Hindi/English aliases (tea → Chai, baingan → Bhate,
  chowmein → Noodles). Before typing, the list shows recently logged foods. About 125 foods (home-style Indian,
  curries, Chinese, street and fast food, South Indian, fruit, drinks, sweets), plus foods you create yourself.
  Each food has a − / + portion stepper, add-on chips (e.g. Jaggery, No Sugar) and pairing chips (e.g. + 2 Roti).
- Edit any logged meal (items, portions, time, delete) and add missed food to past days.
- History: 180 days kept on the phone, a weekly summary with a 7-day bar chart, date cards with status badges, and a
  day view with every meal, timestamps, gaps between meals and totals.

Structure (App/src/main/java/com/nutrigap):
- MainActivity.kt: navigation between screens and the food sheet
- Data/: Room database (profile, meals, meal items, custom foods; migrations v1 → v3) and the repository
- Domain/: profile options, the nutrition calculator, the food catalog and search, and the meal builder
- UI/: theme, shared paper components, ViewModel, and the Setup, Dashboard, AddFood and History screens

CLI build (wrapper included): copy `local.properties.example` to `local.properties` and set your SDK path (Android
Studio does this for you), then run `.\gradlew.bat assembleDebug` (Windows) or `./gradlew assembleDebug`. The APK lands
in `App/build/outputs/apk/debug/App-debug.apk`. Unit tests: `./gradlew testDebugUnitTest`.
