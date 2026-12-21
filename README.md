# Better Brightness

A small Android app that replaces auto-brightness indoors.

Android's auto-brightness can drop when a hand shades the light sensor, then stay dim. This app recovers.

## What it does

- Ignores quick shadows
- Brightens after 1 second of steady light, dims after 4 seconds
- Lets you set a level for dark, dim, indoor and bright light
- Learns when you move the normal brightness slider
- Hands over to Android's auto mode in strong light

## Build

Needs Android 14 or newer, JDK 17 or 21, and the Android SDK.

```bash
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Open the app, tap **Allow changing brightness**, then turn it on.

## Status

Early version, built for a Pixel 9 Pro XL. No internet permission and no data collection.

## Licence

[MIT](LICENSE)
