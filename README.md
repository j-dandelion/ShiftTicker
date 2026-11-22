# ShiftTicker

ShiftTicker is a personal Android app that estimates gross earnings during a work shift. It updates in the app and in an ongoing notification, and can show a brief, dim ticker over the lock screen when Android allows it. Nothing is sent to a server. This is a live estimate, not a timesheet or payroll record; clocking out clears the session.

## Build

Requires JDK 17, Android SDK Platform 35, and Android SDK Build-Tools 35.0.0. Open this directory in Android Studio and select JDK 17 for Gradle, or set `JAVA_HOME` and `ANDROID_HOME` for command-line builds. The included, version-pinned Gradle wrapper downloads Gradle on first use.

```sh
./gradlew testDebugUnitTest assembleDebug lintDebug
```

On Windows, use `gradlew.bat` in place of `./gradlew`. The debug APK is at `app/build/outputs/apk/debug/app-debug.apk` and runs on Android 8.0 (API 26) and up. To install on a connected test device, run `./gradlew installDebug` or use Android Studio's Run button.

## Use

- Configure pay and timing before clocking in. The default is $16.50/hour, with 1.5× pay after 8 paid hours. Set the overtime threshold to `0` to disable automatic overtime, or enable **Already in Overtime** to use 1.5× for the whole shift.
- Use **Start Break / End Break** in the app or notification to pause paid time. A fixed meal deduction is subtracted up front, in addition to tracked breaks. Leave it at `0` if you track that meal with the break buttons.
- **Preview Peek** opens the ticker directly and shows sample earnings when off shift. This does not test background wake behavior.
- Enable notifications and use **Check Lock-Screen & Alarm Permissions** before clocking in. On Android 14+, automatic full-screen peeks require separate full-screen notification access. If it is unavailable, the app posts a regular peek notification instead. Without exact-alarm access, Android may delay peeks. Battery restrictions, Do Not Disturb, lock-screen notification settings, and device vendor behavior can limit both paths. No overlay permission is needed.
- Automatic peeks default to 20 seconds every 15 minutes during a shift, only when locked and not on break. A full-screen peek intentionally shows earnings without unlocking the phone. Disable full-screen access or the **Lock Screen Peek** notification channel if you don't want that. Android controls when the screen actually turns back off.
- The app doesn't start itself on reboot; reopen it to resume an active session. Changing the device's wall clock can affect the elapsed estimate.

## Device smoke test

1. Preview while off shift, then clock in and confirm that the ongoing notification and earnings update.
2. Start a break from the notification; verify paid time stops increasing. End the break in the app and check that paid time resumes. Clock out and verify the ongoing notification disappears.
3. With a short peek interval, lock the device and test both with and without full-screen permission. Confirm that peeks are skipped while unlocked or on break, and that the peek activity dismisses itself after the configured duration.

## Optional GitHub Actions CI

To enable CI, copy `ci/github-actions-android.yml` to `.github/workflows/android.yml` and push with a GitHub credential that can manage workflows.
