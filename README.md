# Hörraum

A German-language Android podcast player with a curated F.A.Z. catalogue, Material Glass controls, local queues, downloads and timed transcripts.

**Start with [plan.md](plan.md)** for the subscription research and listening guide. Public podcasts play in Hörraum. Choose FAZ+ to open an official show page and use your existing subscription in the browser. Account credentials stay with FAZ.NET.

## Screenshots

[View all 10 Android screenshots and the design review](docs/screenshots/README.md) · [Leave feedback by screen number](https://github.com/INDAR-Beurre/hoerraum/issues/new?title=H%C3%B6rraum%20%E2%80%93%20screen%20)

| 01 · Heute | 07 · Player | 10 · Dark mode |
| --- | --- | --- |
| [<img src="docs/screenshots/01-heute.png" alt="Frankfurt skyline, featured episode and podcast covers" width="232">](docs/screenshots/01-heute.png) | [<img src="docs/screenshots/07-player.png" alt="Playback at 00:50 with skip controls and a three-line title" width="232">](docs/screenshots/07-player.png) | [<img src="docs/screenshots/10-dunkel.png" alt="Paused mini-player above the bottom navigation on Heute" width="232">](docs/screenshots/10-dunkel.png) |

## Build locally

Use JDK 17 or 21 with the Android SDK, SDK Platform 37.2 and Build Tools 37.0.0. The Gradle wrapper is included. Set ANDROID_HOME or specify sdk.dir in a local.properties file.

```sh
./gradlew testDebugUnitTest assembleDebug
./gradlew installDebug
```

The app runs from Android 8 (API 26). The debug APK is written to app/build/outputs/apk/debug. The optimized local build uses the machine’s debug signing identity for sideloading. Use a private release signing configuration before public distribution. Never commit signing material.

## Verification

Run the following on a disposable Android emulator. Connected tests can remove the app and its local data when finished.

```sh
./gradlew connectedDebugAndroidTest
./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.speech=true -Pandroid.testInstrumentationRunnerArguments.network=true
```

The second command includes the optional German speech test, which downloads a checksum-pinned 47 MB model. It also checks a public Frühdenker episode and its captions using the offline cache. The short German speech sample was synthesized with eSpeak NG. It is included only in the test APK. The regular unit suite uses local fixtures and needs no account or live RSS connection.

## Source map

| Path under app/src/main/java/de/hoerraum | Role |
| --- | --- |
| Feeds.kt and Archive.kt | Publisher catalogue, bounded RSS and WebVTT parsing, local cache and audio downloads |
| Library.kt and PlaybackService.kt | Listening state, Media3 session, audio focus and saved position |
| MainActivity.kt and Hoerraum.kt | Browser handoff, Android share handling, navigation and glass layers |
| Today.kt, Browse.kt, Components.kt | Show pages, discovery, search, FAZ+ and library |
| PlayerPage.kt, Panels.kt and Captions.kt | Playback, queue, bookmarks, settings and transcript reader |
| ai/ | Local speech model, decoder, timed segments and VTT export |

See the [component notices](licenses/NOTICE.txt) and [illustration details](docs/illustration.md).

The [verification log](docs/verification.md) records which checks ran on the delivered APK.
