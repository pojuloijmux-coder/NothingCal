# Nothing Weather / 01

Standalone Android 12+ home-screen weather widget, inspired by monochrome dot-matrix industrial design. Original artwork, no Nothing fonts or assets; not affiliated with Nothing.

## Features
- Compact, wide and expanded layouts; expanded layout shows a three-day forecast.
- Dot-matrix temperature and weather symbols, black card and red refresh button.
- City search, current temperature, feels-like temperature and wind speed.
- One selected city shared by all widgets. Default city: Moscow.
- Open-Meteo public API: no key for this noncommercial prototype. See Open-Meteo usage terms before commercial deployment.
- Weather cache, offline status and WorkManager updates approximately every 30 minutes; Android may defer background work.
- No GPS, calendar access, account or advertising SDK.

## Build
JDK 17, Android SDK 35, Gradle 8.9:

```sh
gradle -p NothingWeather assembleDebug
```

The `Nothing Weather APK` Actions workflow builds the project and publishes `NothingWeather-debug.apk` to Releases. Debug build, not production signing. Older NothingCal source archive and build remain separate.

## Use
Install APK, open Nothing Weather, search and select city, tap Add to home screen. Alternatively add the widget through the launcher. Tap the background to change settings; tap the red button to refresh. Resize wider and taller for the forecast.

## Verification
XML resources parsed and live forecast/geocoding API responses checked in the workspace. Android build is checked by GitHub Actions. UI/device behavior requires testing on a real launcher.

Weather data: https://open-meteo.com/ (CC BY 4.0). Geocoding: Open-Meteo / GeoNames. Attribution information: https://open-meteo.com/en/docs and https://open-meteo.com/en/docs/geocoding-api.
