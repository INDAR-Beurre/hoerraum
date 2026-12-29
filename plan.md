# Hörraum

Hörraum plays public podcast feeds and supports **FAZ+ Premium** through the publisher’s integrated player.

## Personal RSS subscriptions

Choose **Mediathek → RSS-Feed hinzufügen** to add a public or personal HTTPS podcast feed. The feed address and show metadata stay in a separate local subscription list. Each refresh checks these feeds alongside the F.A.Z. catalogue. The feed and media hosts receive requests directly from the device. These requests use a separate client without the FAZ browser session. Removing a subscription stops updates and keeps saved and downloaded episodes.

## Swipe actions and heard state

Episode rows in the public feed, show pages and FAZ+ listings reveal an action while dragged horizontally and spring back after release. Each direction has an independent persisted setting for heard, unheard, bookmark, queue or no action. Queue assignment remains unavailable for FAZ+ publisher-page episodes. Heard state is stored locally, survives refresh and can optionally hide completed public episodes on Heute. The same commands stay available from the episode details sheet.

## What the subscription can do

Hörraum starts with a built-in catalogue and restores locally discovered shows. It checks the public FAZ.NET podcast directory and sends a fixed publisher query to the Apple podcast directory to discover additional public Podigee feeds. No Apple account is needed. User search terms and FAZ credentials stay out of these requests. A show must appear in a supported listing before Hörraum can discover it.

The app checks for stale feeds at startup and when it returns to the foreground. Pull down on **Heute** or **FAZ+** to refresh both public and subscriber listings immediately. If a feed fails, the previous results stay available. Search by title or show. Tap the bookmark beside an episode to save it under **Mediathek → Gemerkt**. Bookmarks are local to Hörraum.

Use the account icon on **FAZ+** to sign in with FAZ.NET inside Hörraum. Tap **Angemeldet** to check access and return to Hörraum. The app checks whether FAZ grants access to a restricted podcast page without reading account fields or payment details. The embedded browser keeps the publisher session until FAZ expires it or you sign out. Tapping a listed podcast requests playback through the selected article’s own Podcast button. With a valid FAZ+ session, you can leave the article hidden. If FAZ requires authentication or a consent decision, Hörraum shows that prompt inside the app. The app never forwards FAZ+ links to an external browser.

The mini-player uses the publisher’s own play and pause controls while you browse Hörraum. Tap its title to open the full Hörraum player. Drag down from the header to minimize it. Press Home or lock your phone to keep listening. The × closes the player and stops the episode. Android gets a media session while the publisher plays the audio. Swiping the app away, force-stopping it, or losing the WebView can interrupt playback. Web-only subscriber audio stays in the integrated player. If a separate matching public edition is available, Hörraum offers that edition for download. Personal RSS feeds with their own audio files can be added separately. Public episodes and imported audio use the native service.

### What the sign-in can return

The [YouTube Data API](https://developers.google.com/youtube/data/guides/authentication) lets registered clients request limited access to private data via OAuth. Some third-party music clients use a different approach. For example, [ytmusicapi](https://ytmusicapi.readthedocs.io/en/stable/) emulates requests from the YouTube Music website. Neither integration is a general way to obtain another publisher's subscriber catalogue.

For FAZ+, the publisher handles account state. Native paid episodes would need publisher authorization and a documented way to read the entitled catalogue and play it.

| Source | Playback | Listening tools |
| --- | --- | --- |
| Public podcast RSS | Hörraum’s native Media3 player | Queue, speed, sleep timer, downloads, bookmarks and available publisher transcripts |
| Subscriber-only FAZ.NET page | Integrated FAZ.NET player | Bookmarks, speed where supported, sleep timer, restart and resume on seekable episodes. Matching public captions appear when available |
| Personal audio imported with the Android file picker | Native player | Local German speech recognition, transcript search, timestamp seeking and WebVTT export |

### Evidence checked on 27 December 2026

- The [publisher’s Premium comparison](https://abo.faz.net/fazplus-premium.html) lists listening access. [FAZ+ benefits](https://abo.faz.net/faz-plus.html) include exclusive podcasts. The publisher calls the product **FAZ+ Premium**. The app checks podcast access only. Billing details remain with FAZ.
- The [F.A.Z. podcast listing](https://podcasts.apple.com/de/podcast/f-a-z-podcast-f%C3%BCr-deutschland/id1494882653) names FAZ.NET, the F.A.Z. app, Apple Podcasts and Spotify for exclusive listening. Apple Podcasts is distinct from Apple Music.
- I found **no documented consumer playback API, subscriber RSS generator or OAuth registration for an independent FAZ+ client**. This finding concerns public documentation. Private distribution agreements may exist. An active subscription confers access through supported channels. It does not supply a reusable application token.
- The public [Podcast für Deutschland feed](https://podcastfuerdeutschland.podigee.io/feed/mp3) advertises MP3 enclosures and timed transcripts. A live check of the first 30 entries per show across 17 feeds returned 447 entries, 368 with WebVTT. These counts change. The public [VW series feed](https://vw-serie.podigee.io/feed/mp3) shows why the app also needs a publisher link. The public list can omit episodes entirely.
- [F.A.Z. terms](https://agb.faz.net/agb), in particular sections I.3 and I.4, limit automated processing and reuse. The design uses podcast feeds made available to readers, displays supplied transcripts and leaves protected streams on FAZ.NET. It does not scrape the subscriber site, train models on articles or send publisher audio to a transcription provider. This is a conservative product choice.

## Delivery plan

1. **Verify the sources.** Keep a curated catalogue of publisher RSS feeds and official pages, test link handling, reject unsafe redirects and skip malformed entries. Use stable IDs so a corrected title keeps its listening position.
2. **Make everyday listening quick.** Put the current episode on Heute. Subscribers to a show can narrow that feed. Keep search available across the catalogue. Save progress, queue and time marks locally. Retain the last valid listing when a feed fails.
3. **Preserve subscription access.** Offer the FAZ+ tab from every destination. Pause native audio after Android accepts the FAZ.NET handoff. Accept only approved HTTPS article and podcast paths in saved links. Remove query strings and fragments. Never show a false “connected” badge.
4. **Support reading while listening.** Prefer timed WebVTT supplied by the show. Offer tap-to-seek and search. For recordings the listener may transcribe, install the [German Vosk model](https://alphacephei.com/vosk/models) on demand, verify its digest and decode locally. The small model is roughly 47 MB to download. Recognition may mishear proper names. Export and delete personal transcripts independently of the recording.
5. **Validate the Android experience.** Check streaming, interruption and resume, offline audio, search, sharing, dark mode and error states. Use a synthetic German speech sample to test the native decoder and model. Keep account-only acceptance checks separate from public tests.

## How to use the build

- **Heute** shows the newest edition. Tap the title to listen, hold it for details, or tap a cover to open the show. Pull down to refresh. The settings menu also provides manual refresh.
- **Suche** matches titles, shows and episode descriptions. Filter by transcript availability, short episodes or offline audio.
- **Player** opens from the mini-player above the tabs. Scrub or skip 10 seconds back and 30 seconds ahead. Change speed, skip silence, add a time mark or set a sleep timer. The queue menu can move an episode earlier or remove it.
- **Mediathek** contains saved episodes, downloads, history, time marks, followed shows and recordings. Tap a download arrow or choose **Alle herunterladen** on a show. WorkManager continues queued transfers with a connection. Completed files stay private to the app. The player and details sheet offer cached **Shownotes** with chapter links when provided.
- **Mediathek → Audio importieren → KI-Transkript** opens on-device speech recognition for a file you can process. Keep the app open until the job finishes. Removing the library entry leaves the original audio intact.

## Engineering decisions

Kotlin, Jetpack Compose and Material 3 drive the interface. [Material Glass](https://github.com/nazrielnr/material-glass/tree/1491ce5b4df338b39be09bce50bb558bb712b948) supplies the tab and rail interaction, glass control shapes and type system. Version 1.3 draws translucent fills and highlights directly and uses a gradient at scrolling edges. It no longer records the page to render live refraction.

[Media3 background playback](https://developer.android.com/media/media3/session/background-playback) runs in a media session service. The UI connects with a MediaController. The service handles audio focus, noisy-device changes and position checkpoints. Catalogue snapshots are atomically replaced in app storage. Preferences hold ordered IDs and listening settings. Artwork loads with Coil. Each feed has time and response size limits. No backend or API key is required.

The search corpus is the recent RSS catalogue and retained library items. It does not cover the complete subscriber archive. Hörraum sends playback commands to the selected episode. Download status, history and personal transcripts stay local. Browser login, cookie consent, subscription validation and exclusive playback belong to the publisher.

## Next decision for native subscriber playback

Ask F.A.Z. whether they offer a personal RSS URL or partner playback SDK for authorized subscribers. A proposed message is below. No message has been sent.

> Guten Tag, ich nutze FAZ+ Premium und möchte Ihre exklusiven Podcasts auf Android in einem unabhängigen Podcast-Player hören. Stellen Sie dafür einen persönlichen RSS-Feed, eine dokumentierte Schnittstelle oder einen autorisierten Anmeldeweg zur Verfügung? Welche Rechte gelten für Offline-Wiedergabe und vorhandene Transkripte?

If the publisher documents such a route, build a separate entitlement provider to that specification. Verify revocation, expired sessions, device limits, offline policy and transcript rights before enabling subscriber playback. Keep the browser route available. Future priorities after that are configurable archive depth, chapter markers where published, and optional Wi-Fi-only automatic downloads.

## Acceptance status

Version 1.0 passed 10 JVM tests and 4 Android 14 instrumentation tests. The [verification log](docs/verification.md) describes the checks and gaps. Native playback of protected episodes requires a supported publisher integration. Signed-in playback on FAZ.NET remains an account-holder check.

For a first listen, install the supplied APK on Android and open **Hörraum**. To verify the subscription, open **FAZ+**, sign in directly on FAZ.NET if prompted and choose a subscriber-only episode. If the site shows a purchase prompt, check the signed-in account and entitlement there. No Spotify or Apple subscription is needed to use the publisher website.
