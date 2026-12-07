# Dead Launcher

> This was made entirely with Claude Code, I was just too lazy for this and wanted a hyper specific alternative launcher

A retro-terminal home screen for Android, built with Kotlin and Jetpack Compose.

## Features

- **HOME**: configurable widgets (clock, weather, calendar, favourites, power) and a working command prompt (`./app`, `ls`, `sys`, `--help`).
- **APPS**: a searchable list of all apps.
- **SYS**: colours, display options, home-screen layout, weather location, calendars and security.
- **Security**: a full lock on non-favourite apps with a cooldown, a confession phrase and a hand-turned alignment game; a hidden-app vault; and an admin mode behind a master password.

## Building

Requirements: Android Studio (or JDK 17+ with the Android SDK). Minimum SDK 26, target SDK 36.

```sh
./gradlew :app:assembleDebug      # build
./gradlew :app:installDebug       # install to a connected device
```

Android Studio writes `local.properties` (the SDK path) on first open; it is not committed.

After installing, press Home and choose **Dead Launcher**, or use **SYS > LAUNCHER > SET AS DEFAULT HOME**.

## Third-party assets

- [VT323](https://fonts.google.com/specimen/VT323): SIL Open Font License 1.1 ([licence](third_party/fonts/VT323-OFL.txt))
- [DSEG](https://www.keshikan.net/fonts-e.html): SIL Open Font License 1.1 ([licence](third_party/fonts/DSEG-LICENSE.txt))
- Weather data: [Open-Meteo](https://open-meteo.com/) (no API key needed)
