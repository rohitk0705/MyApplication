# EventsApp (Android - Kotlin + Jetpack Compose)

EventsApp is a native Android application built with Kotlin and Jetpack Compose.
It supports role-based login (Student/Admin), event creation, event registration, and registered event tracking.

## Features

- Role-based authentication (Student/Admin)
- Sign up and login flows
- Admin dashboard with event list
- Create new events (Admin)
- Student event browsing with expandable cards
- Event registration with duplicate registration protection
- Registered events screen (Student)
- Logout action from authenticated screens
- Google Apps Script backend integration

## Tech Stack

- Kotlin
- Jetpack Compose (Material 3)
- Navigation Compose
- Coroutines
- SharedPreferences (local persistence)
- Gradle Kotlin DSL

## Project Structure

- app/src/main/java/com/brainstormtrooper/eventsapp/MainActivity.kt
- app/src/main/res/
- app/build.gradle.kts
- build.gradle.kts

## Requirements

- Android Studio (latest stable recommended)
- Android SDK installed
- JDK 11+
- USB debugging enabled (for physical device testing)

## Getting Started

1. Clone or open this project in Android Studio.
2. Let Gradle sync complete.
3. Run on emulator or physical device.

## Build Commands (Windows)

From project root:

- Debug APK build:

  .\gradlew.bat :app:assembleDebug

- Clean:

  .\gradlew.bat clean

- Signed release bundle (for Play Store):

  .\gradlew.bat :app:bundleRelease

## GitHub Actions CI

This repository includes a CI workflow at `.github/workflows/android-ci.yml`.

On every push to `main`/`master` and every pull request, it will:

- Build debug APK
- Run unit tests
- Upload build artifacts (`app-debug-apk` and `test-reports`)

You can download artifacts from the workflow run page in the GitHub Actions tab.

## Direct APK Download (GitHub)

To let anyone download your app easily from GitHub, this repo includes
`.github/workflows/publish-apk.yml`.

It publishes `EventsApp.apk` to GitHub Releases.

### One-time setup

1. Push this repository to GitHub.
2. Open `Actions` tab.
3. Run workflow: `Publish APK` (click `Run workflow`).

### Share this direct link

- Latest release page:
  `https://github.com/rohitk0705/MyApplication/releases/latest`

- Direct APK download link:
  `https://github.com/rohitk0705/MyApplication/releases/latest/download/EventsApp.apk`

Now anyone can open the direct APK link and download the app.

## Backend Notes

This app calls a Google Apps Script endpoint configured in MainActivity.kt (BASE_URL).

If your backend returns HTML instead of JSON, the app now handles it and shows a readable error message.

## Play Store Release Checklist

1. Update app version:
   - versionCode (increment every release)
   - versionName (e.g., 1.0.0)
2. Generate signed AAB:
   - Build > Generate Signed Bundle / APK > Android App Bundle
3. Create app in Google Play Console.
4. Complete required forms:
   - Data safety
   - Content rating
   - App access
   - Ads declaration
5. Upload AAB and submit for review.

## Known Behavior

- Student role is normalized as user/student for compatibility with backend role values.
- Already registered events show an "Already Registered" state instead of Register button.

