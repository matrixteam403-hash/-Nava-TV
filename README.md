# Nava TV

[![Download APK](https://img.shields.io/badge/Download-APK-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/matrixteam403-hash/-Nava-TV/releases/latest) [![Telegram](https://img.shields.io/badge/Telegram-matrixteam403-26A5E4?style=flat-square&logo=telegram&logoColor=white)](https://t.me/matrixteam403) [![License: MIT](https://img.shields.io/badge/License-MIT-yellow?style=flat-square)](LICENSE)

Nava TV is a remote-first Android TV Home launcher. It includes an installed-app catalog, favorites, an on-screen search keyboard with an English, Russian, and **Persian** layout, light and dark appearance, a Quick Settings panel with live volume feedback and an in-launcher volume bar, and an **Apps** screen for opening, clearing, or uninstalling installed apps.

## Screenshots

![Nava TV Home with the featured app and app row](docs/images/home.webp)

| Search | Quick Settings |
| --- | --- |
| ![Search results and the on-screen keyboard](docs/images/search.webp) | ![Quick Settings with Wi-Fi, appearance, and volume controls](docs/images/quick-settings.webp) |

## Install

Download the latest `nava-tv-<version>.apk` (currently `nava-tv-1.5.0.apk`) from [GitHub Releases](https://github.com/matrixteam403-hash/-Nava-TV/releases). The APK supports Android 8.0 and newer. With ADB connected to your TV, run:

```sh
adb install -r nava-tv-1.5.0.apk
adb shell cmd package set-home-activity --user 0 tv.nava.home/.MainActivity
```

Press Home on the remote to open Nava TV. Some TV firmware restricts changing the default launcher.

## Compatibility

Tested on an **Expressluck StarSat 4K TV running Android TV 14** with a D-pad remote. The APK targets Android TV and can install on Android 8.0 or later. Other TV models and Android versions have yet to be verified.

Nava TV is a standalone launcher built after setting up [CleanYourTV](https://github.com/Gathin23/cleanyourtv) on the StarSat. It leaves app packages and debloating to the TV owner.

## Troubleshooting

- **Install fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`:** the installed copy was signed with a different key (for example a local or CI build). Remove it with `adb uninstall tv.nava.home`, then install the release APK again. Favorites and settings are stored in app preferences and are cleared by the uninstall.
- **Home does not open Nava TV:** some firmware ignores `set-home-activity`. Install a fresh copy, press Home, and pick Nava TV as the default launcher if the system asks. The manifest declares the standard `HOME` and `LEANBACK_LAUNCHER` intent filters, so the TV's launcher chooser should list it.
- **Android version:** the manifest sets `minSdkVersion` 26 (Android 8.0) and `targetSdkVersion` 34.

## Permissions and privacy

- `ACCESS_NETWORK_STATE` lets Quick Settings show whether the TV is connected by Wi-Fi or Ethernet.
- Favorites, appearance, region, and any saved playlist URL stay in local app preferences.
- Nava TV includes no analytics or telemetry and requests no internet permission. If you select a web search, YouTube search, or Google Play, Nava TV hands the request to that app. The receiving app handles the network connection.

## Build

On Linux, `build.sh` uses a JDK, Android SDK Platform 34, Android Build Tools 34.0.0, and R8 8.13.17. Set `NAVA_BUILD_TOOLS` to a directory with this layout. The default is `~/.local/share/nava-build`.

```text
jdk-21/bin/
android-34/android.jar
android-14/aapt2
android-14/apksigner
android-14/zipalign
r8.jar
```

The `android-14` directory name comes from the Linux Build Tools archive. Run `./build.sh` to produce `build/nava-tv.apk`. The build generates a local signing key in `signing/nava.keystore` on first use (a legacy `build/nava.keystore` is migrated automatically). Keep that key for future updates to your installation. A locally built APK uses your own signing key and cannot update a release signed with a different key. The same applies to CI: GitHub Actions has no release keystore, so its `nava-tv-test-apk-not-updatable` artifact is a throwaway test build that cannot update an installed Nava TV — install release APKs from GitHub Releases instead.

## License

Nava TV's source code and written documentation are available under the [MIT License](LICENSE). The wallpaper, screenshots, and third-party app marks are outside that license.
