# Privacy Policy for DevGuard

**Effective Date:** December 22, 2026

DevGuard is an offline-first Android utility designed to help users temporarily disable Developer Options, USB Debugging, and Wireless Debugging—and monitor user-selected Accessibility services—when launching or using sensitive apps (such as banking apps).

## 1. Data Collection and Network Access
- **No Internet Access:** DevGuard does **not** declare the `android.permission.INTERNET` permission. The app cannot transmit any data off your device.
- **No Analytics or Tracking:** DevGuard contains no third-party analytics, crash-reporting SDKs, advertising SDKs, or telemetry.
- **Local-Only Storage:** All configuration preferences (DataStore) and protection/restoration event logs (Room SQLite database) are stored exclusively in private app storage on your device. `android:allowBackup` is set to `false` to prevent sensitive configuration or logs from being backed up to external cloud storage.

## 2. Permissions Used
DevGuard only requests permissions strictly required for its core functionality:
- **`PACKAGE_USAGE_STATS` (Usage Access):** Used locally on-device to detect which app is currently in the foreground so DevGuard can automatically toggle protection for apps you selected. Usage data is never stored beyond your local protection event history or shared off-device.
- **`WRITE_SECURE_SETTINGS` (Granted via ADB):** Used solely to read and temporarily toggle Android's `development_settings_enabled`, `adb_enabled`, and `adb_wifi_enabled` system settings (and restore them to their prior state when you leave protected apps).
- **`FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_SPECIAL_USE`:** Used to keep the user-configured protection monitor active when automation or the accessibility watchdog is enabled, accompanied by a persistent status notification.
- **`POST_NOTIFICATIONS` (Android 13+, Optional):** Used to display the active monitor notification and optional watchdog alerts.
- **`RECEIVE_BOOT_COMPLETED`:** Used to safely recover or restore any interrupted protection session after a device reboot or app update.

## 3. Data Deletion
You can clear all recorded activity history at any time inside the app's **History** screen, or delete all app data by uninstalling DevGuard.

## 4. Contact
If you have questions about this Privacy Policy, please open an issue on the project's GitHub repository.
