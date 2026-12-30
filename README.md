# Hörraum

Kostenlose Android-App für F.A.Z.-Podcasts, FAZ+ und eigene RSS-Feeds. Ohne eigenes Konto und ohne eigenen Server.

<a href="https://indar-beurre.github.io/hoerraum/#film-ton"><img src="docs/hoerraum-showcase.webp" alt="Hörraum in 30 seconds: the home page, the glass player, the seek bar, a colour for every show, Voice Boost and the library" width="100%"></a>
<p align="center"><a href="https://indar-beurre.github.io/hoerraum/#film-ton">▶ Mit Ton ansehen · Watch with sound</a></p>

**[APK herunterladen](https://github.com/INDAR-Beurre/hoerraum/releases/latest)** · Android 8 oder neuer

- Neue Folgen auf einen Blick, einzeln oder alle zusammen zum Offline-Hören
- Shownotes und Transkripte zum Mitlesen, soweit die Sendung sie anbietet
- Voice Boost, Tempo, Schlaftimer, Zeitmarken und Warteschlange
- FAZ+ mit deinem bestehenden Abo, direkt über FAZ.NET
- Abos, Downloads und Verlauf bleiben auf deinem Gerät

Hörraum ist ein unabhängiges Projekt ohne Verbindung zur F.A.Z. Fehler und Wünsche gern als [Issue](https://github.com/INDAR-Beurre/hoerraum/issues).

---

A German-language Android podcast player with your own RSS subscriptions, a curated F.A.Z. catalogue, an adjustable liquid glass interface, local queues and timed transcripts.

**[Website](https://indar-beurre.github.io/hoerraum/)** · [Hörraum 2.5 release](https://github.com/INDAR-Beurre/hoerraum/releases/tag/v2.5) · [Screenshot gallery](docs/screenshots/README.md)

| Heute | Suche | Player |
| --- | --- | --- |
| [<img src="docs/screenshots/01-heute.png" alt="Hörraum home with the latest episode" width="232">](docs/screenshots/01-heute.png) | [<img src="docs/screenshots/02-suche.png" alt="Podcast search and cover grid" width="232">](docs/screenshots/02-suche.png) | [<img src="docs/screenshots/07-player.png" alt="Player with speed, sleep timer and transcript controls" width="232">](docs/screenshots/07-player.png) |

[Listening and FAZ+ sign-in](plan.md) · [Blind design review](docs/design-review.md)

**Heute** puts your current episode, show covers and latest releases first. Tap the cover to play or pause, or hold an episode in the list for details. Save, play and skip controls give short visual feedback.

Pull down on **Heute** or **FAZ+** to check for shows and episodes. **Einstellungen → Folgen aktualisieren** runs the same refresh. Hörraum keeps cached episodes available if a source is offline.

## Glass

The player controls, tab bar and mini player are liquid glass: they bend and blur what lies behind them, and the skip buttons melt out of the play button when playback pauses. **Einstellungen → Glas** adjusts opacity, refraction, blur and colour fringe with a live preview, or switches the effect off. Refraction needs Android 13. Earlier versions show a painted surface.

With Liquid Glass on, sheets, dialogs and the buttons at the top of a page are glass too, and the handle of a held slider becomes a lens. Switched off, they are the plain surfaces of earlier versions. **Wackeln der Regler** on the same page sets how far a held slider gives way up and down.

## Colours

**Einstellungen → Farben** has three sources. **Cover** gives every show, card and player the colour of its own artwork, including your RSS subscriptions. **Telefon** uses the system palette on Android 12 and later. **Eigene** uses a colour you pick. The last two keep one colour throughout the app. A show without artwork gets a fixed colour and its initials.

## Vibration

Sliders, tabs, switches and buttons can be felt. **Einstellungen → Vibration** switches this off or sets it to soft, medium or strong. The strength is only shown on phones whose motor can play composed effects. Other phones use their own click. The system setting for touch vibration still applies.

The mini player grows into the full player under your finger and can be caught at any point. On wide or low screens the tab bar becomes a side rail, and the player puts the cover beside the controls. The large controls sit either as glass over the lower edge of the cover or as solid keys under the bar: **Einstellungen → Player** switches between **Glas** and **Klassisch**. Tap or pull the grip at the top to fold the player away.

## Add a podcast by RSS

Open **Mediathek → RSS-Feed**, paste a public or personal HTTPS podcast feed and tap **Abonnieren**. The same action is available under **Abos**. Hörraum opens the show and checks it alongside the catalogue when you refresh. Hörraum takes the first 30 distinct playable entries and sorts them by date. Saved and downloaded episodes stay available when you remove the subscription via **Abonniert**.

Use the podcast’s RSS URL with HTTPS audio enclosures. A [personal Podigee feed](https://hilfe.podigee.com/article/408-welche-podcast-apps-unterstutzen-geschutzte-podcasts) includes an access token. Keep it private. The entry field masks the link. Feed hosts and their media providers receive the requests directly from your device. Feed addresses are stored in the app’s local library. FAZ+ sign-in is separate.

## Downloads and show notes

Tap the download arrow in the episode list or player. **Alle herunterladen** on a show page queues the episodes currently listed with an RSS audio file, including any labelled previews. Already downloaded or queued episodes are skipped. A batch can use mobile data. Android runs up to two transfers at a time and waits for connectivity. Use **Mediathek → Downloads** to check progress, cancel a transfer, retry a failed request or remove a local file. Finished audio and available timed captions stay in app storage.

On **Heute**, **Alle herunterladen** includes the featured episode and every playable episode currently shown below it, including entries outside the viewport. It respects the heard filter and skips local imports, previews, downloaded files and active transfers. The button is enabled by default and can be hidden with **Einstellungen → Download-Knopf auf Heute**. Hiding it does not cancel a running batch. The confirmation states how many episodes will be loaded and warns about mobile data and storage.

Removing a download deletes its audio, saved timed captions and all temporary or interrupted transfer files for that episode. It also evicts an episode-specific cover from the image cache. Shared show artwork, feed and shownotes metadata, listening history, bookmarks and progress remain. If the episode is playing, Hörraum pauses, releases the local file and keeps the playback position without starting a mobile stream.

An FAZ+ listing can offer a matching public RSS edition. Hörraum asks before downloading that edition because the edit can differ. The publisher player handles web-only subscriber audio online. To use a podcast subscription that includes a personal RSS link, add the link separately.

Open **Shownotes** from the player or hold an episode and choose **Shownotes**. The reader uses the extended RSS text when available, otherwise the description or summary. Tap a timestamp at the start of a line to jump to that point. Text stays available offline. External HTTPS links open on request.

## Voice Boost

Tap the playback speed in the player or use **Einstellungen → Voice Boost**. The switch is off by default and remembers your choice. It works during native playback of streams, downloads and imported audio. Hearing the original mix again takes one tap.

Voice Boost reduces low rumble, emphasizes speech frequencies, evens out voice levels and softens peaks. In stereo it also attenuates the side channel so centered voices stand out. The result depends on the mix. It cannot isolate a voice from music already mixed into the same channel. The filter runs locally and leaves the original audio intact. The separate FAZ+ web player uses its own audio output.

## Swipe gestures and automatic updates

Swipe an episode right to mark it heard and left to mark it unheard. Tap **Rückgängig** to restore its previous status, including automatic marks. Open **Einstellungen → Wischgesten** to assign either direction independently, including bookmark, queue or no action, or to turn gestures off. Episode details keep every action available as a button. **Gehörte auf Heute ausblenden** hides completed episodes from the public home feed.

By default, **Einstellungen → Ältere automatisch als gehört** marks older episodes as heard, except those you have already started. The rule follows each podcast as episodes arrive. Public feeds and the separate FAZ+ listings each keep their two newest entries open. Trailers, imported audio and unrelated saved links are excluded. Swiping an older episode back to unheard overrides the rule. Turning it off removes automatic marks while preserving playback history and manual choices.

After the first launch, Android's job scheduler checks the catalogue, public FAZ+ listings and personal RSS feeds about every four hours with a connection, even with the app closed. Android can delay the job to save power. After a system force-stop, open Hörraum again to resume. The job fetches metadata only and never opens the signed-in browser. While the app is open, it checks when you return to it and then about every 15 minutes. Pull to refresh works at any time.

A new episode of a show you subscribed to is announced with a notification if the app is not on screen. Other shows stay silent. Tap the notification to open the show. Android 13 and later ask for permission first. **Einstellungen → Neue Folgen melden** switches this off.

## Listening with FAZ+

Sign in through the account icon on **FAZ+**, then tap **Angemeldet**. Hörraum checks whether the integrated browser can open a podcast page that requires a subscription. If FAZ shows a signed-in account without access, Hörraum displays **Kein FAZ+ Abonnement**. A missing sign-in or an inconclusive check gets a separate message. A check mark indicates FAZ+ access for that session. The check cannot identify your billing plan. The integrated browser keeps the session on your device for as long as FAZ allows. Tap a listed episode to play it. Tap the mini-player for playback controls, swipe down from the header to minimize it, or bookmark the episode under **Mediathek → Gemerkt**.

In the full FAZ+ player, tap the speed to choose 0.75× through 2× where the publisher supports it, or the moon to set a sleep timer. **Transkript** appears when a matching full episode has public timed captions. Search the text or tap a line to seek. Timing may vary between edits.

The app checks for stale feeds while open and remembers listening positions locally when the publisher provides a seekable timeline. FAZ handles authentication, consent and subscriber audio. If the session expires or the publisher requires a new decision, its page appears inside Hörraum. Closing the player or terminating the app stops web playback.

Hörraum is an independent client and has no affiliation with F.A.Z.

## Build locally

Use JDK 17 or 21 with the Android SDK, SDK Platform 37.2 and Build Tools 37.0.0. Set `ANDROID_HOME` or specify `sdk.dir` in `local.properties`.

```sh
./gradlew testDebugUnitTest assembleDebug
node app/src/test/js/check-access.cjs
node app/src/test/js/check-speed.cjs
./gradlew installDebug
```

The app supports Android 8 (API 26) and later. The GitHub APK uses the non-debuggable `sideload` build, signed with the original local debug certificate for in-place updates. Never commit signing material.

## Source map

| Path under `app/src/main/java/de/hoerraum` | Role |
| --- | --- |
| Feeds.kt, Rss.kt, ShowDirectory.kt, PublisherCatalog.kt and Archive.kt | RSS, public FAZ+ episode links, WebVTT, local cache and audio downloads |
| Library.kt, ListeningState.kt, PlaybackService.kt, VoiceBoost.kt and VoiceBoostProcessor.kt | Listening state, Android media session and speech enhancement |
| Downloads.kt, OfflineControls.kt, ShowNotes.kt and ListeningMotion.kt | Background downloads, offline reader and listening feedback |
| CatalogRefresh.kt and News.kt | Periodic background refresh, cache handoff and notifications for subscribed shows |
| MainActivity.kt, Hoerraum.kt, PlayerMotion.kt, Subscription.kt and PublisherPlayer.kt | Navigation, integrated FAZ.NET player and player transitions |
| Today.kt, Browse.kt, PushPage.kt, Components.kt | Home, discovery, search and library |
| PlayerPage.kt, PlayerStage.kt, QueuePanel.kt, SettingsPanel.kt, Panels.kt and Captions.kt | Player, queue, settings and transcript |
| glass/, ui/ and motion/ | Glass shader, controls, surfaces and motion |

See [component notices](licenses/NOTICE.txt) and [Frankfurt illustration details](docs/illustration.md). The [verification log](docs/verification.md) lists the checks performed for the releases.

## License

Hörraum's own code is available under the [Apache License 2.0](LICENSE). Bundled components keep the licenses listed in the [component notices](licenses/NOTICE.txt). The license does not cover F.A.Z. names, podcast titles, covers, audio or transcripts, including covers visible in the screenshots. Those belong to their respective owners.
