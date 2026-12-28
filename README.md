# Hörraum

A German-language Android podcast player with a curated F.A.Z. catalogue, a compact Material Glass interface, local queues and timed transcripts.

[Hörraum 1.3.2 release](https://github.com/INDAR-Beurre/hoerraum/releases/tag/v1.3.2) · [Screenshot gallery](docs/screenshots/README.md)

| Suche | FAZ+ | Player |
| --- | --- | --- |
| [<img src="docs/screenshots/02-suche.png" alt="Podcast search and cover grid" width="232">](docs/screenshots/02-suche.png) | [<img src="docs/screenshots/03-faz-plus.png" alt="FAZ+ listening links" width="232">](docs/screenshots/03-faz-plus.png) | [<img src="docs/screenshots/07-player.png" alt="Full player controls" width="232">](docs/screenshots/07-player.png) |

[Listening and FAZ+ sign-in](plan.md) · [Blind design review](docs/design-review.md)

Tap a public episode to play it in Hörraum. Sign in through the account icon on **FAZ+**. Hörraum loads the catalogue automatically. Tap a title to start listening or bookmark it for later under **Mediathek → Gemerkt**. You can leave the app or lock the screen while the episode plays. The screenshots above are from version 1.1.

## Build locally

Use JDK 17 or 21 with the Android SDK, SDK Platform 37.2 and Build Tools 37.0.0. Set `ANDROID_HOME` or specify `sdk.dir` in `local.properties`.

```sh
./gradlew testDebugUnitTest assembleDebug
./gradlew installDebug
```

The app supports Android 8 (API 26) and later. The GitHub APK uses the non-debuggable `sideload` build, signed with the same local debug certificate as previous releases in this private repository. Never commit signing material.

## Source map

| Path under `app/src/main/java/de/hoerraum` | Role |
| --- | --- |
| Feeds.kt, PublisherCatalog.kt and Archive.kt | RSS, public FAZ+ episode links, WebVTT, local cache and audio downloads |
| Library.kt and PlaybackService.kt | Listening state and Android media session |
| MainActivity.kt, Hoerraum.kt and PublisherPlayer.kt | Navigation, integrated FAZ.NET player and player transitions |
| Today.kt, Browse.kt, Components.kt | Home, discovery, search and library |
| PlayerPage.kt, Panels.kt and Captions.kt | Player, queue, settings and transcript |
| glass/, ui/ and motion/ | Material Glass controls, surfaces and motion |

See [component notices](licenses/NOTICE.txt) and [Frankfurt illustration details](docs/illustration.md). The [verification log](docs/verification.md) lists the checks performed for the releases.
