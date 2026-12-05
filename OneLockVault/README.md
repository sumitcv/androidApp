# OneLock Vault

Offline-first Android password and credential manager. Kotlin, Jetpack Compose (Material 3), Room, AES-256-GCM, Android Keystore, BiometricPrompt, Storage Access Framework. Min SDK 30 (Android 11), target/compile SDK 36 (Android 16). No `INTERNET` permission.

## Build

Requirements: JDK 17 and the Android SDK (platform 36 + build-tools). Open the folder in Android Studio and press Run, or from a terminal:

```powershell
# Windows: point Gradle at your SDK (Android Studio creates this file for you)
echo "sdk.dir=C:/Users/<you>/AppData/Local/Android/Sdk" > local.properties
.\gradlew assembleDebug
```
```bash
# macOS / Linux
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
./gradlew assembleDebug
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`. Install with `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

### Signed release APK

`./gradlew assembleRelease` produces an **unsigned** APK, which Android will not install. Create a keystore once, add `keystore.properties`, and the build signs automatically:

```bash
keytool -genkeypair -v -keystore onelock-release.jks -alias onelock -keyalg RSA -keysize 4096 -validity 10000
```
```properties
# keystore.properties (project root, never commit it)
storeFile=onelock-release.jks
storePassword=...
keyAlias=onelock
keyPassword=...
```
```bash
./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk (R8-shrunk, about 3 MB)
```
Keep the `.jks`: you need the same key to ship updates.

## Look and feel

White-paper theme: `#FAF9F6` background, `#FFFFFF` cards with 1 dp `#E2E8F0` hairlines and no shadows, `#1E293B` ink text, `#475569` slate secondary text, `#0F766E` teal and `#2563EB` ink-blue accents. Every text style is `FontFamily.Monospace`, so `0/O` and `1/l/I` stay distinct. Light only (dark mode on the phone does not change it). No gradients inside the app.

## Adding a credential (category first)

1. Tap **Add**. Only a **Category** dropdown shows: Email, Bank, Investment, Website / App, Other.
2. After you pick, only that category's essential fields appear:

| Category | Fields |
|---|---|
| Email | Email Address, Password |
| Bank | Bank Name, User ID, Password |
| Investment | Platform / Broker / AMC Name, User ID / Client ID / Folio / PRAN, Password |
| Website / App | Choose **Website**, **App** or **Both (Separate Passwords)** first. Website: Website Name / URL, Username / Email, Password. App: App Name, User ID / Login, Password. Both: Title, a Website block (URL, Username, Password) and an App block (App Name, User ID, Password) |
| Other | Title, Username / ID, Password |

3. **Add More Credential** opens a sheet with chips: ATM PIN, MPIN, T-PIN, Transaction Password, UPI PIN, Security Q&A, Custom. A chip sets the label; Security Q&A first offers common questions, then shows Question and Answer inputs. Only what you add is saved.
4. The **detail view** shows only saved values. Secrets are masked until you tap the eye, and every row has a 1-tap copy. There are no empty boxes.

Entries saved by earlier builds are converted on load (customer ID, PINs, Q&A, 2FA codes and notes become extra credentials), and old backups restore the same way.

## Project layout

```
app/src/main/java/com/onelock/vault/
  CryptoManager.kt    PBKDF2 key derivation, AES-256-GCM seal/open, password verifier
  VaultDatabase.kt    Room entity, DAO, database (entries stored as encrypted blobs)
  SettingsStore.kt    salt, iterations, verifier, idle timeout, wipe toggle, backup-needed flag
  BackupManager.kt    .onelock backup build/read, merge logic
  BiometricHelper.kt  Keystore-backed biometric unlock
  PasswordTools.kt    strength meter, generators, password health (weak/reused/old)
  Models.kt           Entry, Extra, HistoryItem, Category, AccessKind, JSON (with legacy decode)
  VaultViewModel.kt   state and business logic, password history, clipboard auto-clear
  MainActivity.kt     FLAG_SECURE, ON_STOP and idle auto-lock, guarded file pickers, snackbars
  UnlockScreen.kt  HomeScreen.kt  DetailScreen.kt  EntryScreen.kt  SettingsScreen.kt  GeneratorSheet.kt
  Components.kt  Theme.kt
app/src/main/res/
  drawable/ic_launcher_{background,foreground,monochrome}.xml
  mipmap-anydpi-v26/ic_launcher.xml, ic_launcher_round.xml
  xml/file_paths.xml  (share fallback)  data_extraction_rules.xml
```

## Security design

| Area | Detail |
|---|---|
| Master key | PBKDF2WithHmacSHA256, 600,000 iterations, random 16-byte salt in app-private prefs, 256-bit output. The master password is never stored. |
| Records | Each entry is JSON sealed with AES-256-GCM and a fresh random 12-byte IV, with the entry ID as associated data. Room stores only the ID, update time and the sealed blob. |
| Unlock check | A small sealed verifier decides right or wrong password without decrypting any entry. |
| Biometrics | The derived key is encrypted by a Keystore AES key that needs a strong biometric on every use and is invalidated if biometrics change. The master password is always the fallback. |
| Screenshots | `FLAG_SECURE` blocks screenshots, screen recording and the recent-apps thumbnail. |
| Auto-lock | Locks in `onStop` and after 30 s / 60 s / 3 min idle. Locking zeroes the in-memory key. A file picker is exempt for up to 2 minutes so export and restore work. |
| Clipboard | Copies are flagged sensitive, a countdown pill shows, and the clipboard clears after 25 s. |
| Password history | Replacing a password, app password or any secret extra (PIN, transaction password...) archives the old value with a timestamp. |
| Wipe | Optional, off by default: 10 consecutive wrong master passwords delete all data and the biometric key. |
| Network | No `INTERNET` permission; cloud backup and device transfer of app data are disabled. |

## Backup and restore (no Google sign-in, no crash)

The app has **no Google Sign-In or Drive API** and needs no `google-services.json`. Google Drive, Downloads and other cloud drives appear inside Android's own file picker (Storage Access Framework), which needs no OAuth and no internet permission in this app.

- **Export** uses `CreateDocument("application/octet-stream")`; **Restore** uses `OpenDocument` with `*/*`.
- Every launch, read and write sits in `try/catch` (`ActivityNotFoundException`, `SecurityException`, `IOException`, wrong password / `AEADBadTagException` via `GeneralSecurityException`, corrupt data) and reports through a snackbar.
- **Root cause of the earlier crash** (from the phone's crash log): `ActivityNotFoundException: No Activity found to handle Intent { act=android.intent.action.CREATE_DOCUMENT ... }`. The file picker intent was launched with no guard, so a phone with no picker available at that moment killed the app. Now, if no picker is found, export falls back to the share sheet (pick Drive, Files, Gmail) and restore falls back to `GetContent`; if neither exists you get a snackbar, not a crash.
- Format: `ONELOCK1 | iterations | salt | IV | AES-256-GCM(JSON)`, header authenticated. **Merge** keeps the newer copy of duplicates; **Replace** swaps everything.
- A banner reads "Vault updated - Tap to save encrypted backup" after any change until you export.

## Launcher icon

Adaptive icon: white-bordered deep-teal shield with a keyhole on a teal background, artwork inside the 72 dp safe zone of the 108 dp canvas, plus a single-colour `ic_launcher_monochrome` for Android 13+ themed icons. The manifest sets `android:icon="@mipmap/ic_launcher"` and `android:roundIcon="@mipmap/ic_launcher_round"`.

Optional PNG density sets: in Android Studio, right-click `app/src/main/res` > **New > Image Asset**, Icon Type **Launcher Icons (Adaptive and Legacy)**, set foreground and background layers, then Next > Finish. This writes `mipmap-mdpi` to `mipmap-xxxhdpi`. With minSdk 30 the vector icon is all you need.

## Limits

- Forgetting the master password makes the vault and its backups unrecoverable. There is no reset or change-password screen yet.
- Clipboard clearing runs in-process; if Android kills the app within 25 s of a copy, the clip stays.
- A rooted or compromised phone can read memory while the vault is unlocked.
