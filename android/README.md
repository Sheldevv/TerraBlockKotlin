# TerraBlock for Android

A small wrapper app around the web build. The game itself is unchanged: this is
the same `build/web` folder that the site serves, packaged into an APK and shown
fullscreen in a WebView.

```
bash web/build.sh          # 1. the game
bash android/build-apk.sh  # 2. the APK
adb install -r dist/TerraBlock-0.4.1-android.apk
```

The script needs the Android SDK build-tools and platform 34. They are installed
under `android/sdk` (about 1.5 GB, not committed); `android/tools` holds the SDK
manager that installed them.

## How it works

- `app/src/online/sheldi/terrablock/MainActivity.java` loads
  `https://appassets.androidplatform.net/index.html` and answers every request
  for that host from `assets/` inside the APK.
- A real `https://` origin matters: the page loads its sprites with `fetch` and
  keeps saves in IndexedDB. A `file://` page gets neither.
- Back leaves the game. The screen stays awake, and the system bars are hidden.

## Limits

- Signed with a local debug key (`android/debug.keystore`). Install it on your
  own device; the Play Store wants a real key.
- It was built and checked with `aapt2 dump badging` and `apksigner verify`, but
  not run on a phone or an emulator here. The first real test is on the device.
- Saves live in the app's WebView storage, so clearing app data clears worlds.
