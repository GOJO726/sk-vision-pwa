# SK Vision Android app

An installable wrapper around the same web app that runs at https://sk-vision-five.vercel.app.

What it adds over the browser:

- opens full screen with no address bar, camera working
- can list the apps installed on the phone and launch them (a web page is not allowed to do this)
- answers the camera and microphone permission request from the page itself

The page itself is loaded from the live URL so it stays current. A copy of the web app is also
bundled in the APK (`android/app/build.gradle` stages the files from the repo root at build time),
so the app still opens with no network.

## Build

The APK is built by `.github/workflows/android-apk.yml` on every push that touches `android/`.

- `assembleDebug` output: `android/app/build/outputs/apk/debug/app-debug.apk`
- downloadable artifact: the `skvision-debug-apk` artifact on the workflow run
- tappable download: the `android-v1` release asset `SK-Vision.apk`

Locally, with a JDK 17 and an Android SDK:

```
cd android
gradle assembleDebug
```

## Install (first time sideloading on Android)

1. Tap the `SK-Vision.apk` download link in the phone's own browser.
2. Chrome says the file type can harm your device. Tap **Download anyway**.
3. Open the downloaded file from the download notification, or from Files > Downloads.
4. Android says installing unknown apps is blocked. Tap **Settings**, turn on
   **Allow from this source**, then go back and tap **Install**.
5. Play Protect may warn about an unknown app. Tap **Install anyway**.
6. Open SK Vision, allow camera and microphone when it asks.

The build is debug-signed, which is why Android warns. Nothing here is published to the Play Store.

## Launching other apps

The page talks to the app over a small bridge (`SKVisionAndroid`), and the app adds one button in
the bottom-right corner that opens the list of launchable apps. Links of the form `intent://`,
`package://` or any app scheme are parsed and started as Android intents.

The app list is built on the device and handed only to the page running inside the app. It is never
sent anywhere.

## Test hooks

Deep links used by the CI emulator run:

- `skvision://apps` opens the app list
- `skvision://launch?package=com.example` launches an app by package name
- `skvision://offline` forces the bundled copy
