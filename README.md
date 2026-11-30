# Samio

A lightweight, text-first Home screen for Android. Samio keeps your favourite apps and everyday tools easy to reach, without making icons or visual effects the focus.

- **Package:** `com.samiiino.samio`
- **Requires:** Android 8.0 (API 26) or later
- **License:** [MIT](LICENSE)

## Features

- **Home screen:** time, date, useful information and up to six favourite app slots.
- **App drawer:** alphabetical browsing, favourites, folders, hidden apps and compatible icon packs.
- **Personalisation:** themes, accent colours, wallpaper, fonts and text size.
- **Built-in tools:**
  - **Notes** with Markdown, search, pinning and import/export
  - **Calendar** with a monthly view, daily agenda, local tasks, reminders and optional device calendar events
  - **Books** reader
  - **Calculator** (scientific) and **Unit Converter**
- **Extras:** optional weather, music controls, notification dots, widgets, shortcuts and gestures.

## Privacy

- No account is required.
- No advertising or analytics SDKs.
- Notes, reminders and preferences are stored locally on your device.
- Weather is optional and uses the [Open-Meteo](https://open-meteo.com/) service only when enabled.
- Permissions and special access are requested only for the features that need them.

## Install

Download the latest APK from the [Releases page](https://github.com/samiiino/Samio/releases/latest). Samio is distributed as a direct APK. See [APK_SAFETY.md](APK_SAFETY.md) for how to verify your download.

Then open Samio and set it as your default Home app when prompted.

## Build from source

Requirements: JDK 17+ and the Android SDK (platform 36).

```bash
git clone https://github.com/samiiino/Samio.git
cd Samio

# Debug build
./gradlew assembleDebug

# Unit tests
./gradlew testDebugUnitTest
```

The debug APK is written to `app/build/outputs/apk/debug/`.

## Project structure

```
app/src/main/java/com/samiiino/samio/   Kotlin / Jetpack Compose source
app/src/test/java/com/samiiino/samio/   Unit tests
app/src/debug/java/com/samiiino/samio/  Debug-only developer previews
.github/workflows/                      CI: APK builds, releases, GitHub Pages
docs/                                   Project website
fastlane/metadata/                      Store listing text and changelogs
third_party/                            Third-party asset notices
```

## Third-party notices

Samio bundles open-source fonts (OFL-1.1) and Material Symbols icons (Apache-2.0). Licenses are in `app/src/main/assets/licenses/` and `third_party/`.

## License

Samio is released under the [MIT License](LICENSE).
