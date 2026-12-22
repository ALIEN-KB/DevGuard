# DevGuard

**DevGuard** is a minimal, offline-first Android utility that automatically toggles **Developer Options**, **USB Debugging**, and **Wireless Debugging**—and watches selected **Accessibility Services**—when you launch or use sensitive apps such as banking or payment apps.

Built with **Kotlin** and **Jetpack Compose**, DevGuard keeps all configuration and event history strictly on-device with **no `INTERNET` permission**, no analytics, and no cloud sync.

---

## Features

- **Automatic App Protection:** Monitors the foreground app (via `PACKAGE_USAGE_STATS`) and automatically disables selected debugging flags (`development_settings_enabled`, `adb_enabled`, `adb_wifi_enabled`) when protected apps open, then restores your previous state after a configurable delay.
- **Safe Launch & Pinned Shortcuts:** Pre-verifies protection state before launching a protected app (`SafeLaunchActivity`) and lets you pin verified Safe Launch shortcuts to your home screen.
- **Banking Mode Quick Settings Tile:** Native Android Quick Settings tile (`BankingModeTileService`) for instant one-tap manual protection.
- **Accessibility Watchdog:** Watches selected installed Accessibility Services and can optionally pause/restore them during protected sessions (requires `WRITE_SECURE_SETTINGS`).
- **Crash & Reboot Recovery:** Persists active session snapshots in DataStore and safely recovers or restores orphaned settings after a process restart, app update, or device reboot (`BootRecoveryReceiver`).
- **Local History & Diagnostics:** Records all protection/restoration events in a local Room SQLite database and provides a built-in Diagnostics screen with live checks.

---

## Privacy & Permissions

DevGuard **does not declare `android.permission.INTERNET`**, `SYSTEM_ALERT_WINDOW`, `MediaProjection`, or `AccessibilityService`. See [PRIVACY_POLICY.md](PRIVACY_POLICY.md) for full details.

| Permission | Purpose | How It's Granted |
| :--- | :--- | :--- |
| `WRITE_SECURE_SETTINGS` | Toggle Developer Options, USB/Wireless Debugging, and watched Accessibility Services | One-time grant via ADB |
| `PACKAGE_USAGE_STATS` | Detect the active foreground app without using an Accessibility Service | System **Usage Access** settings |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | Keep the protection monitor alive while automation or watchdog is enabled | Declared in manifest |
| `POST_NOTIFICATIONS` *(Android 13+)* | Show the active monitor status notification | Runtime prompt (optional) |
| `RECEIVE_BOOT_COMPLETED` | Recover or restore interrupted protection sessions after reboot/update | Automatic |

### One-Time ADB Setup

After installing DevGuard, grant `WRITE_SECURE_SETTINGS` from a computer with ADB:

```bash
# Release build
adb shell pm grant com.devguard.app android.permission.WRITE_SECURE_SETTINGS

# Debug build
adb shell pm grant com.devguard.app.debug android.permission.WRITE_SECURE_SETTINGS
```

*(Note: Some OEMs such as Xiaomi/MIUI/HyperOS also require enabling **"USB debugging (Security settings)"** in Developer Options before ADB can grant `WRITE_SECURE_SETTINGS`.)*

---

## Tech Stack

- **Language:** Kotlin (`2.4.21`)
- **UI:** Jetpack Compose + Material 3
- **Persistence:** Room (`2.7.0`) + Jetpack DataStore Preferences
- **Build System:** Gradle Kotlin DSL (`AGP 9.1.1`, `minSdk 24`, `targetSdk 37`)
- **Testing:** JUnit 4, Kotlinx Coroutines Test, Robolectric

---

## Building & Running Locally

### Prerequisites
- [Android Studio](https://developer.android.com/studio) (recommended) or JDK 17+ with Android SDK (`compileSdk 37`)

### Steps
1. Clone this repository and open it in **Android Studio**.
2. Wait for Gradle sync to complete.
3. Run the app on an emulator or physical device, or run via terminal:
   ```bash
   ./gradlew assembleDebug
   ./gradlew testDebugUnitTest
   ```
   *(On Windows without Git Bash/WSL, run Gradle from Android Studio's Terminal or **Run** button.)*

---

## GitHub Releases & CI/CD

This repository includes two GitHub Actions workflows:
- [android-ci.yml](.github/workflows/android-ci.yml): Runs unit tests (`testDebugUnitTest`) and builds the debug APK on pushes and pull requests to `main`.
- [release.yml](.github/workflows/release.yml): Triggered when pushing a version tag (e.g., `git tag v1.0.0 && git push origin v1.0.0`). Builds release `.apk` and `.aab` artifacts and publishes a GitHub Release.

### Optional Signing Secrets for GitHub Releases
Add these repository secrets under **Settings → Secrets and variables → Actions** to produce signed release artifacts automatically:
- `KEYSTORE_BASE64`: Base64-encoded `.jks` upload keystore (`base64 -w 0 upload-key.jks`)
- `STORE_PASSWORD`: Keystore password
- `KEY_ALIAS`: Key alias (e.g., `upload`)
- `KEY_PASSWORD`: Key password

---

## Google Play Store Publishing

1. Set your unique `applicationId` in [app/build.gradle.kts](app/build.gradle.kts) (currently `com.devguard.app`) and update `versionCode` / `versionName` for each release.
2. Copy [keystore.properties.example](keystore.properties.example) to `keystore.properties` (gitignored) with your upload keystore credentials.
3. Build a signed Android App Bundle (`.aab`):
   ```bash
   ./gradlew bundleRelease
   ```
   The output will be at `app/build/outputs/bundle/release/app-release.aab`.
4. Follow [PLAY_STORE_CHECKLIST.md](PLAY_STORE_CHECKLIST.md) for Play Console declarations (`PACKAGE_USAGE_STATS`, `FOREGROUND_SERVICE_SPECIAL_USE`, Data Safety, and Privacy Policy).

---

## License

Licensed under the [MIT License](LICENSE).
