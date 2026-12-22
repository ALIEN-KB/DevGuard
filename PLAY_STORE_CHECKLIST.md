# Google Play Store Publishing Checklist

Use this checklist before submitting **DevGuard** to Google Play Console.

## 1. App Identity & Signing
- [ ] **Unique `applicationId`:** Update `applicationId` in `app/build.gradle.kts` from `com.devguard.app` to your own unique reverse-domain package ID before your **first** Play Store upload (it cannot be changed later).
- [ ] **Versioning:** Increment `versionCode` and `versionName` in `app/build.gradle.kts` for every release.
- [ ] **Upload Keystore:** Generate a release keystore (`keytool -genkey -v -keystore upload-key.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload`) and configure `keystore.properties` (copy from `keystore.properties.example`). **Never commit `.jks` or `keystore.properties`.**
- [ ] **Play App Signing:** Opt in to Google Play App Signing when creating the app in Play Console.
- [ ] **Build AAB:** Run `./gradlew bundleRelease` and upload `app/build/outputs/bundle/release/app-release.aab`.

## 2. Play Console Policy Declarations
Because DevGuard uses sensitive system permissions, you will need to complete these declarations in **App content**:

- [ ] **Privacy Policy URL:** Host `PRIVACY_POLICY.md` (e.g. via GitHub or GitHub Pages) and paste the public URL into Play Console.
- [ ] **Data Safety Form:**
  - Does your app collect or share any of the required user data types? **No** (DevGuard has no `INTERNET` permission and stores all data locally on-device).
- [ ] **App Access / Special Permissions (`PACKAGE_USAGE_STATS`):**
  - Explain that Usage Access is used solely on-device to detect when a user-selected sensitive/banking app enters the foreground so Developer Options/USB Debugging can be temporarily disabled.
  - Provide a short screen-recording video demonstrating the in-app permission prompt and automated behavior if requested by Play Review.
- [ ] **Foreground Service (`FOREGROUND_SERVICE_SPECIAL_USE`):**
  - The manifest already declares `android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE`.
  - In Play Console's Foreground Service declaration, describe the subtype as user-initiated foreground app monitoring to temporarily disable developer debugging options and watch selected accessibility services, with a persistent notification.
- [ ] **Query All Packages / `<queries>`:**
  - The manifest uses scoped `<queries>` (`MAIN`/`LAUNCHER` apps and `AccessibilityService` intents) rather than `QUERY_ALL_PACKAGES`, which aligns with Play Store package visibility rules.

## 3. Store Listing Assets
- [ ] App icon: `512 × 512` PNG (32-bit, no alpha)
- [ ] Feature graphic: `1024 × 500` PNG/JPG
- [ ] Phone screenshots: At least 2 screenshots (Dashboard, App Picker, ADB Setup, Diagnostics/History)
- [ ] Short description (max 80 chars) & Full description (max 4,000 chars) clearly explaining that `WRITE_SECURE_SETTINGS` requires a one-time ADB command.
