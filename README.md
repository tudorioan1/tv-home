
<div align="center">
  <img src="icon.png" width="120" alt="TV Home icon">

  <h1>TV Home</h1>

  <p>
    A minimal, decluttered home screen for Android TV,<br>
    with a Kotlin UI and a Rust core.
  </p>

  <p><strong>Fast. Clean. Ad-free.</strong></p>
</div>

<br>

<p align="center">
  <img
    src="https://github.com/user-attachments/assets/5d6e741c-423c-4aaa-8ed2-faa6c40cb5cb"
    width="100%"
    alt="TV Home screenshot"
  >
</p>


## Features

- clock, date and greeting
- Two pages: Home (clock, weather, dock) and Apps (all apps, as tiles or a list)
- 3 to 7 apps per row
- Reorder, hide and inspect apps
- HDMI input switcher, network indicator, shortcut to TV settings

## Appearance

- Wallpaper: black, or shuffle (every 10 minutes, 30 minutes or daily) with blur and opacity settings
- Top buttons as icons only, or icons and text
- Animations can be turned off

The font is Outfit (SIL Open Font License, see `third_party/`). Pictures in `app/src/main/assets/wallpapers` are not covered by this project's license.

## Controls

| Action | Result |
| --- | --- |
| Press OK on an app | Open it |
| Hold OK on an app | Move, App Info, Hide |
| Press Up from the apps | Go to the Home / Apps buttons |
| Press Back | Return to Home |
| Press Settings | TV settings |
| Hold Settings | Launcher settings (apps per row, apps view, hidden apps, default launcher, about) |

Initially, the first apps in your order form the dock. To move an app, choose Move, use the D-pad, then press OK. 

## Requirements

- Android 8.0 (API 26) or newer on the TV
- JDK 17
- Android SDK: platform 34, build-tools 34.0.0 and an NDK
- Rust (rustup) and cargo-ndk

## Download

[![Download APK](https://img.shields.io/badge/Download-APK-2ea44f?style=for-the-badge&logo=android&logoColor=white)](https://github.com/tudorioan1/tv-home/releases/latest/download/TVHome.apk)

SHA-256 of `TVHome.apk`:

<!-- sha256 -->
    db6d784d2fd23de53d51fc312ccf65cc18a7d6b9eb6493cff96945783342a2bf
<!-- /sha256 -->

Check your download with `sha256sum TVHome.apk` and compare.

## Build
 
Needs JDK 17, Android SDK (platform 34, build-tools 34.0.0, NDK) and Rust.
 
    rustup target add armv7-linux-androideabi aarch64-linux-android
    cargo install cargo-ndk --version 4.1.2 --locked
    echo "sdk.dir=$HOME/Android/Sdk" > local.properties
    ./build.sh
 
This creates a debug `TVHome.apk`. For a release build, run `./gradlew assembleRelease` and sign the result with your own key using `apksigner`.

If your default Java is not 17:

    env JAVA_HOME=/path/to/jdk-17 ./build.sh

On Fedora, JDK 17 is `temurin-17-jdk` from the Adoptium repository. (For me, it is `env JAVA_HOME=/usr/lib/jvm/temurin-17-jdk ./build.sh`.)

## Install

Enable ADB debugging on the TV, then:

    adb connect TV_IP
    adb install -r TVHome.apk

Press Home and pick TV Home. Some TVs do not allow replacing the stock launcher this way;
you can then open TV Home from the app list.

## Set as default launcher

Use Launcher settings > Set as default launcher. If the TV does not offer it, try:

    adb shell cmd package set-home-activity com.tudorioan1.tvhome/.MainActivity

Some TVs still force the stock launcher.

## Test the Rust core

    cargo test --manifest-path rust/Cargo.toml

## Project layout

    app/    Kotlin UI
    rust/   app ordering logic, called through JNI

## Weather

Optional and off by default. Turn it on in Settings and search for your city. [Weather data by Open-Meteo.com](https://open-meteo.com/) (CC BY 4.0); the free API is for non-commercial use and needs no key. The city you type and its coordinates are sent to Open-Meteo.

## Settings backup

Save settings and Restore settings use `Download/tv-home-data/`, which stays after a reinstall. Allow storage access when asked, or with ADB (needed again after a reinstall):

    adb shell appops set com.tudorioan1.tvhome MANAGE_EXTERNAL_STORAGE allow

## Your own wallpapers

Replace the pictures in `app/src/main/assets/wallpapers/` with your own (JPG or PNG, ideally 1920x1080), then rebuild the APK and choose Wallpaper > Shuffle. Only publish pictures you have the right to share.

## Dock

Press **+** at the end of the dock to add an app, or hold OK on any app and choose Add to dock / Remove from dock. The Home and Apps buttons are at the top; press OK to switch pages.

## Notifications

A bell appears when there are notifications; it keeps the last four, stored only on the TV. Grant access in Settings > Notification access, or with ADB:

    adb shell cmd notification allow_listener com.tudorioan1.tvhome/com.tudorioan1.tvhome.Notifications

Some TVs do not support notification listeners.


## More options

The settings menu also offers top bar opacity, clock seconds, a RAM and storage line, and many other settings. The "+" button appears in the dock only while it has a free place.

## Save and restore settings

Settings > Save settings writes `Download/tvhome-settings.json` on the TV, which stays after a reinstall. Restore settings reads it back. Android asks for storage access; if the TV has no screen for it:

    adb shell appops set com.tudorioan1.tvhome MANAGE_EXTERNAL_STORAGE allow

The file holds your app order, hidden apps and weather location.


The file holds your app order, hidden apps and weather location.
