# A-Dailer

A native Android phone dialer built with Kotlin and Jetpack Compose (Material 3).

## Features

- **Keypad & T9 Smart Search**: Dial pad with T9 contact matching, speed dial (slots 1–9), and Smart Number Scanner.
- **Customizable Home Screen**: Search bar shortcut, missed-call badge, quick tools strip, recent calls preview, and favorite contacts (grid/list).
- **Recents & Call History**: Call log browsing, filters (including declined/blocked), Group by Contact view, individual delete & clear history, local spam reporting & blocking, and missed-call notifications.
- **Contacts & Customization**: Paginated contacts list (15k+ ready), Google multi-account filtering, duplicate detection & merge, favorites, contact groups, profile photo cropping, custom contact color/birthday/notes/emergency flags, and private contacts protected by App Lock (biometric/PIN).
- **Active In-Call & Screening**: Full-screen `InCallService` UI with incoming call slide controls, dual SIM support, mute/speaker/Bluetooth/hold/keypad controls, call screening, private/hidden number blocking, camera flash alert, connect/disconnect vibration haptics, and optional call recording.
- **Call Statistics & Widgets**: Today/This Week/This Month dashboard with charts and Jetpack Glance widgets for Favorites, Speed Dial, Quick Dial, and Recent Calls.
- **Backup, Reminders & Settings**: Callback reminders, custom ringtones, language selector, privacy transparency, local backup/restore, and Google Drive backup integration.

## Running Locally

1. Open the project directory in **Android Studio**.
2. Sync Gradle and allow Android Studio to resolve dependencies (JDK 21 / Android SDK 36).
3. Remove the `signingConfig = signingConfigs.getByName("debugConfig")` assignment in `app/build.gradle.kts` if building with your own local signing configuration.
4. Run the `app` configuration on a physical device or emulator.
5. Note: System dialer, call log, call recording, and Google Drive OAuth features require granting the corresponding Android runtime permissions, default dialer role, or Google OAuth configuration on device.
