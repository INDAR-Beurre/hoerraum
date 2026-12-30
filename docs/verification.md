# Hörraum verification

## Hörraum 1.1

Checks run on 27 December 2026 with JDK 17 and Android SDK 37.2.

## Automated checks

The offline Gradle run passed 12 JVM tests. Eight cover the show catalogue and feed parsing, two check FAZ.NET link handling and formatting, and two check caption display. The Android SDK verified the APK alignment and v2 signature.

The original 1.0 APK passed ten JVM tests and four instrumented emulator tests, including RSS parsing, MP3 decoding, a public episode and caption download, and a short offline speech recognition check. Those instrumented tests were not rerun for 1.1.

## Release artifact

Hörraum 1.1 is package `de.hoerraum`, version code 2. The release contains a locally signed debug APK for sideloading. Its certificate matches the 1.0 APK, so it can update that installation.

SHA-256 `4a29516a2b36f9a755e899a6d3944a681c76c24d6329c6d7b93778bccaa1c0ac`

The current 1.1 APK was installed in the Android 14 x86_64 emulator. The screenshots show the search, FAZ+, library, show, episode and player screens. During later navigation checks, Android repeatedly showed a System UI “Process system isn't responding” dialog. A cold restart did not clear it. The home and transcript captures from that session were excluded from the gallery. Settings and dark-mode captures were left out because they came from an earlier app build. This prevented a fresh 1.1 transcript, settings and dark-mode walkthrough.

The emulator is not a physical-device test. Audio quality, background playback, queue transitions, lock-screen controls, browser handoff, signed-in subscriber playback and Android 8–12 behavior remain unverified.

## Feed snapshot

A separate JVM feed check at the time returned 17 shows and 447 episodes at a configured maximum of 30 per show. All returned entries had public audio URLs. Feed content and availability can change.

## Local preview after 1.1

The second design pass passed 16 JVM tests. The four additions cover edge opacity, public show selection, account link isolation and preservation of pinned items and failed feeds on refresh. The preview APK passed v2 signature and alignment checks and has the same signing certificate as 1.1. The published 1.1 release is unchanged.

SHA-256 `c8fcc3f7b4b67f0983481d685ed66d5e9991c75f44803b526edd9f9833607f6c`

The Android 14 emulator showed the home screen after the first pass, then reported an application timeout during input. The [blind review](design-review.md) includes that home capture. The second pass has no device verification or measured frame times. The publisher login page responded, but no account or protected audio was used.

## Embedded FAZ.NET preview

The local preview APK passed all 19 JVM tests. The three new tests cover first-party HTTPS navigation, rejection of foreign origins and local URL schemes, and routing a show into the FAZ+ tab. The APK passed alignment and v2 signature checks with the 1.1 signing certificate.

SHA-256 `15b0bcc0ce63ae4548710f3abeb9ed97f3f9a2071e19b667d72aad90063cd988`

An in-place install on the Android 14 emulator succeeded. The device helper reported an application timeout on the first tab press. The following Android snapshot and screenshot confirmed the live podcast catalogue had loaded. Selecting an episode showed the publisher's subscription prompt. Choosing Login loaded the publisher's sign-in page on id.faz.net within the app.

No credentials were entered. Session persistence, subscriber playback, audio quality and behavior with the screen locked remain unverified. Switching away from the tab disposes the WebView. Subscription audio is handled by the website, with no transfer to the native media session.

## Verified FAZ+ exclusive playback preview

The next local preview passed all 21 JVM tests. The two additions cover extraction of canonical FAZ+ episode links from public show pages, markup cleanup, deduplication and rejection of foreign or malformed links. The APK passed v2 signature and alignment checks with the 1.1 signing certificate.

SHA-256 `f93cd96266e850027fa32e584ab80e3dde944cef925c7d26f2cad79fa3ee79ff`

The APK was installed in place on the signed-in Android 14 emulator without clearing app data. A subscriber-only *Die VW-Story* episode, Folge 4 – Das Geflecht, which is absent from the public RSS feed, opened on FAZ.NET and played from 00:00 to 00:22 before being paused. The app now also fetches publisher-marked FAZ+ links from public show pages and lists them under “Exklusiv” on each show page. Selecting a row opens the publisher page for signed-in playback.

The public show-page reader sends no cookies or authorization header. Account state remains in app-private WebView storage, with backup and WebView debugging disabled. No cookies, account details, signed-in screenshots or stream URLs were exported. A local credential-pattern scan of Git history, working files, the source archive and APK entries found only the pre-existing invalid-URL rejection test fixture.

Subscriber audio still runs inside the publisher's WebView and requires the final play control on that page. It does not use the native Media3 queue, offline downloads, background playback or transcripts. Physical-device audio, lock-screen behavior and long-session stability remain unverified. The emulator helper did not move the publisher show page with synthetic swipes during this check, so direct episode links and the native list were used to reach exclusive episodes.

## Hörraum 1.2 release

The release APK declares versionName 1.2 and versionCode 3. All 21 JVM tests pass. The APK passed v2 signature and alignment checks with the same signing certificate as versions 1.0 and 1.1.

SHA-256 `deb5d128722556234e9e98a60c9fb23b6b8118e31c9f4433b2fc595d71bf7703`

The APK installed in place on the Android 14 emulator and the package manager reported version 1.2. After the emulator cold boot, Android showed a System UI “isn't responding” dialog. Choosing Wait brought Hörraum to the foreground. This is an emulator stability limitation, not a physical-device result.

Version 1.2 packages the verified embedded FAZ.NET playback, the native FAZ+ exclusive-episode list, the scroll-edge fade correction and the reduced blur sampling. The release was checked without exporting cookies, account details, signed-in screenshots or audio stream URLs.

## Hörraum 1.3 release

Version 1.3 declares version code 4. The non-debuggable sideload APK passed Android SDK v2 signature verification, zip alignment and release lint. The APK uses the same local certificate as earlier private sideload releases.

SHA-256 `e109e657ba24f3174f7934df27d8470170334cdb3305d4b1998feb71f10c6c83`

The offline JVM suite passed 20 tests. The 1.3 APK installed over 1.2 on the Android 14 emulator. The home play button opened the native player, pause responded, and the home feed scrolled with the mini-player visible. The FAZ+ tab loaded its catalogue automatically and an episode opened in Chrome. No physical-device frame timings or subscriber lock-screen playback were verified. Public and imported audio use the Media3 service. FAZ+ background behavior and lock-screen controls depend on the external player.

The local export scan checked Git history, tracked and untracked source files, the source archive and APK entries. It found no credentials or account storage. The scan's only review item is the existing synthetic invalid-URL fixture used to verify rejected links.


## Hörraum 1.3.1 release

Version 1.3.1 declares version code 5. The sideload APK uses the same signing certificate as earlier builds and passed v2 signature verification, zip alignment and release checks. All 24 JVM tests passed.

The Android 14 emulator updated over 1.3 without clearing app data. The previous in-app FAZ+ session reached a subscriber-only *Die VW-Story* episode. Selecting the episode started playback, the publisher clock advanced, the FAZ+ mini-player remained available while browsing the home feed, and pause worked from both the mini-player and the publisher page. Saving and removing the episode under Mediathek → Gemerkt updated across the library and show pages. The compact loading state returned to the library after playback started, and the close control released it.

Playback still uses the publisher's WebView and its controls. The verified flow does not establish subscriber download or lock-screen playback. No cookies, sign-in details, signed-in screenshots or media addresses were exported. The repository was not changed or published for this preview.


## Hörraum advanced FAZ+ automation

The integrated player now selects the matching FAZ Podcast control after the article loads, polls the publisher's own audio element for playing state, elapsed position and duration, and mirrors that state in Hörraum's mini-player. It retries transient page changes and returns to the full page when FAZ requires an account, consent or another user action. It does not read credentials, cookies, audio source URLs or page text.

Spotify was evaluated as a playback bridge. Spotify's official Android App Remote controls the installed Spotify app, while its Web Playback SDK streams Spotify content under Spotify's player and developer-policy restrictions. Neither API provides a supported way to import or re-stream FAZ+ subscriber audio in Hörraum.

## Hörraum 1.3.2

The non-debuggable sideload APK (version code 6) passed release lint, APK v2 signature verification and alignment checks. Its certificate matches 1.3.1. All 26 JVM tests passed, including returning to the selected episode after sign-in and ignoring playback commands on account pages.

The Android 14 emulator retained its existing FAZ+ subscription session across an in-place install. A single tap in Hörraum started a subscriber episode absent from its public RSS feed. The embedded player returned to the mini-player without a website tap. Cold startup was slow on the emulator, taking about 45 seconds. No credentials were entered during this test.

After Home, the launcher was foregrounded and the same audio track continued. With the display asleep and the Android swipe keyguard confirmed locked, its 44.1 kHz output advanced by 2,665,934 frames over one minute. After unlock, the episode clock had advanced. Pausing in the mini-player held the position steady and resuming advanced it again. The test checked Android audio counters and player position, without recording the audio or exporting WebView data. Physical devices, long-term battery management and a new sign-in were not tested.

SHA-256 `d56a8555076af6c3c0417b5efa4233ed0a25b82fdcab84885b51794e860c058f`


## Hörraum 1.3.3 optimization patch

Version 1.3.3 declares version code 7. The sideload APK passed the 20-test JVM suite, release lint, APK v2 signature verification and zip alignment. It keeps the 1.3.2 signing certificate so it updates in place.

SHA-256 d56c103bde0ed89665141c5dd539712fb6d763524fe76f53a55eb7a6af16524b

The patch uses an on-disk public FAZ+ catalogue cache, bounded catalogue concurrency, incremental canonical-link parsing, event-driven native player position updates and a slower hidden-WebView poll interval. The integrated FAZ.NET WebView remains the only subscriber playback surface. A clean in-place install on the Android 14 emulator retained the library and opened the home feed, native player and FAZ+ sign-in page. Native playback opened, minimized and returned to the feed.

The previously documented v1.3.2 lock-screen run remains the background-playback verification for the embedded FAZ+ session. This patch does not extract subscriber audio, cookies, credentials or signed stream URLs. A foreground media service mirrors the publisher page state while the app process and WebView session remain alive. Android may stop protected web media when the process or WebView is killed, and physical-device battery behavior remains untested.

The export scan checked Git history, tracked and untracked source files, the source archive and APK entries. It found no credentials or account storage.

## Hörraum 1.4.0

Version code 8 passed 32 JVM tests and release lint. The Android SDK verified the APK's v2 signature and alignment. The non-debuggable sideload build uses the same local debug certificate as 1.3.3 for in-place updates.

The Android 14 emulator retained the existing FAZ+ session across the update. A search result for a subscriber-only episode started playback with one tap in Hörraum. The mini-player opened the full playback controls. The app's audio output continued after Home and with the display asleep. Android reported the keyguard as unlocked during this run. A fresh sign-in, a confirmed lock on this version, physical-device performance and long-term battery behavior remain unverified.

SHA-256 `cacafb02a029f610c36b7885a6d5778e9b626eadc54661c2bd48501d676271e2`

## Hörraum 1.4.1

Version code 9 passed 40 JVM tests. Run `node app/src/test/js/check-access.cjs` from the repository root to exercise the access script against ten simulated page states.

A live directory check found 22 shows including the 17 built-in ones. The five additional feeds each returned 30 entries with audio links. On an Android 14 emulator, the first 1.4.1 build was installed over the previous version. After a pull on FAZ+, search found a newly discovered show and its episode controls.

In that build, tapping **Angemeldet** started the check and returned to the app with **Noch nicht angemeldet**. Subscriber playback also stopped at the publisher page. The later retry change is covered by unit tests. Paid and free account outcomes were tested with simulated page states only in this version. The check interprets access to a restricted podcast page. FAZ controls the session and can change the page structure. No account data or browser state is part of the release.

The final sideload build passed release lint and APK alignment checks. The v2 signature matches 1.4.0.

SHA-256 `81dc1dd47a2e56993525d791f89c47280d7633f22c4419d063c1d28b6d0c100f`

## Hörraum 1.5

Version code 10 passed 44 JVM tests, release lint, ten access fixtures and four player script fixtures. The non-debuggable sideload APK passed alignment and v2 signature verification with the same local debug certificate as 1.4.1. Removing the home illustration from Android resources reduced the APK by 2,627,888 bytes.

A live check across three shows found 90 public feed entries and 60 FAZ+ listings. The caption matcher linked 23 listings to public WebVTT tracks. The first matching track returned 333 cues. The download code followed two HTTPS redirects within the podcast CDN and read the first 4 KiB of a public MP3. These counts depend on the current feeds. Subscriber audio stayed with the publisher.

SHA-256 `5f2578843d4056cb00841fac07591ca5d778eb057733f23fce5ee6606bfe0267`

## Hörraum 1.5.1

Version code 11 passed 50 JVM tests across nine suites. The six new tests cover RSS metadata, relative media URLs, stable episode IDs, unsupported entries, response limits, URL checks, public-address filtering and duplicate show names. The ten access checks and four player script checks also passed. The non-debuggable sideload APK passed release lint, alignment and v2 signature verification with the existing local debug certificate.

On an Android 14 emulator, a public Planet Money feed from NPR subscribed through Mediathek → RSS-Feed hinzufügen. The show artwork, 30 dated episodes and an audio response of type audio/mpeg loaded. Playback advanced, continued while the app was in the background and paused from Hörraum. The subscription, listening position and episode artwork survived an app relaunch. The adaptive launcher icon rendered as a spruce circle with the lime waveform and without the old white border.

The emulator emitted repeated System UI not-responding warnings during the checks. They cleared with Wait and the app flows completed. Custom feeds must use public HTTPS addresses and playable HTTPS audio. RSS is supported, with up to 30 recent playable entries per refresh. Atom feeds are not supported. The custom RSS client rejects local and private network addresses, cleartext requests and unsafe redirects, and it has no access to FAZ browser cookies. Live download completion and removal of the test subscription were not exercised. The automated suite covers parsing and URL rules, and the app completed subscription, playback and refresh persistence on the device.

SHA-256 05f3e83d9f8a47f679e892d2efea5dc11b651f4f521baaecc6b29d9d1e987396

## Hörraum 1.6

Version code 12 passed 52 JVM tests across ten suites. The two new swipe tests cover stored action identifiers, defaults and fallback handling. The non-debuggable sideload APK passed release lint, zip alignment and v2 signature verification with the existing local debug certificate.

On the Android 14 emulator, swiping an episode right marked it as heard and swiping left returned it to unheard. Assigning the right direction to bookmarks and swiping again toggled the episode in the library. The default right/left actions were restored after the test. The swipe sheet exposes independent actions for both directions, plus disabling gestures. Episode details retain accessible buttons for the same commands.

The launcher rendered the adaptive icon as a violet circle with a white waveform and no square border. A manual update through **Einstellungen → Folgen aktualisieren** completed with the home episodes still present. Automatic refresh continues while Hörraum is active, when it returns to the foreground after the cache expires, and through pull-to-refresh. It does not run a scheduled background worker while the app is closed. Queue assignment, disabling gestures, hiding heard episodes and physical-device behavior were not separately exercised on the device; the setting and action logic is covered by the JVM tests.

SHA-256 dfe16a27bbe941b3964c3252224db442fba6737f949b7026c101f08b96714122

## Hörraum 1.6.1

Version code 13 passed 59 JVM tests, 10 JavaScript access scenarios and four playback script scenarios. Release lint reported zero errors, 37 warnings and one hint. The sideload APK passed v2 verification and 16 KB zip alignment. Its certificate matches 1.6. Android 14 installed the update in place and retained the test subscription and playback position. The release job required connectivity and had a one-hour initial delay.

For a closed-process check, a separate debug installation used a one-minute initial delay. After leaving the activity and terminating its process, Android started a new process without reopening the UI. WorkManager reported success with 22 feeds and 16 public FAZ+ listings cached. JobScheduler scheduled another run four hours later. The full interval and physical-device power management were not tested.

The emulator showed two open entries followed by heard entries in the RSS and FAZ+ lists. Disabling the rule removed the inferred marks. A left swipe on an older FAZ+ entry kept it open across a relaunch. Light and dark colors were checked and the original system theme restored. Screenshots use the separate test installation without sign-in. The local audio import now explicitly releases its metadata reader for Android 8 and 9. Those OS versions were not exercised on hardware.

SHA-256 9e9466c441dad10e6b6fe8ddb8addf8a6a40c6ba04a698ea7b064feeb8e9e6a8

## Hörraum 1.7

On 29 December 2026 the JVM suite passed 71 tests. New coverage includes tokenized feed and media URLs, rich RSS notes and fallbacks, timestamps, batch filtering, MIME types and matching an unambiguous public edition. The ten access checks and four playback script scenarios also passed.

The Android 14 emulator ran eight instrumentation tests in an isolated debug installation, including a real episode and WebVTT download, a WorkManager transfer issued twice for one episode, a cache round trip and tests of the links and seek callbacks in the notes reader. The optional speech-model test was skipped. The download queue test writes a temporary catalogue and runs only in an isolated test application with the network flag enabled.

A manual emulator test downloaded an episode, started the app again in airplane mode, opened **Mediathek → Downloads**, played from the local file and read formatted show notes. A batch of 30 episodes queued in airplane mode and was cancelled. A single queued episode downloaded after reconnecting and could be removed. Swiping to mark a row heard and pressing **Rückgängig** restored its previous state. The FAZ+ list showed online-only entries and a confirmation dialog for matching public RSS editions.

The personal feed parser was tested with sample tokens. No live paid account or physical device was used. The full batch was cancelled before reconnecting to avoid fetching an entire show.

A manually added public Podigee feed with a test query parameter succeeded on retry. Its link was masked in the input field. One transfer finished with the app in the background. The isolated test installation was removed after testing.

The final build includes Voice Boost. DSP tests cover bit-exact bypass, the toggle ramp, stereo side attenuation, rumble reduction, peak limiting and contiguous processing across buffer boundaries. The Android Media3 processor tests verify seek/reset behavior, unsupported-format bypass and empty buffers at startup. A test with the bundled German speech sample centered over synthetic side-channel noise measured an increase of 10.8 dB in the center-to-side ratio. This measurement is specific to the test mix. The Android 14 player started with the filter disabled, then played with the live toggle enabled at 1× and 1.25×. The setting persisted after restarting the app.

The sideload APK, version code 15, passed v2 signature and 16 KB alignment checks. Its certificate matches 1.6.1. The emulator accepted the in-place update over the earlier local version code 14 and showed the new switch under **Einstellungen**. APK SHA-256 `2a03afbb0264cc537d03e3b7e63f35ae9be2de57827c6a6c8f6e2437511b37af`.

## Hörraum 1.7.1

Version code 16 passed 76 JVM tests, 10 JavaScript access checks and four playback script scenarios. The Android 14 emulator ran the network instrumentation suite with ten reported tests: the optional bundled speech-model test was skipped, and the other nine passed. New checks cover the Heute episode selection, active-transfer exclusion, deletion of audio, captions and interrupted parts, orphan cleanup, preservation of unrelated files and retry after a partial cleanup failure. Instrumentation also verified a real downloaded episode and timed caption pair, cancellation without leftover parts and a cache round trip that kept feed metadata after removal.

In an isolated debug installation, **Alle herunterladen** confirmed two displayed Heute episodes, queued and completed both, and then offered one remaining episode after one download was removed. Deleting the remaining episode during playback paused the player at 00:20 without starting a mobile stream; the position was unchanged four seconds later. The new setting was turned off, survived an app relaunch and was then turned back on. Turning it off hides only the button and does not cancel work already in progress.

Release lint reported zero errors, 40 warnings and one hint. The non-debuggable sideload APK passed v2 signature verification, matches the 1.7 certificate and is 16 KB zip aligned. Android installed it over the existing 1.7 package and preserved its feeds, subscriptions and playback history. The updated app opened on Heute and exposed **Alle herunterladen** without changing the existing settings. No 1.7.1 crash or ANR appeared in the emulator log. Earlier in the session, Android logged an ANR for the old 1.7 package while it was being reinstalled under host memory pressure. The separate QA package and the final 1.7.1 package opened and remained responsive.

The static website was exercised locally at 320, 390, 768 and 1440 pixels with six real Android captures. All six gallery tabs, keyboard navigation, the interactive preview, checksum copying and all three APK links worked. There was no document overflow or browser console error, and both bundled font families loaded. Public deployment checks are performed after the site commit.

No physical Android device or live paid account was used for this release. APK size: 54,565,500 bytes. APK SHA-256 `c336d337ebae3ce2f3ed673e01791899226f9ba7568be0fa66f3a6e5a60f6023`.

## Hörraum 1.9 and 2.0

Hörraum 1.9, version code 17, was a preview of 2.0. Stress tests on it found that touching the page while the player opened over it could lock every tab: Compose sends nothing to a part that is no longer placed, so the list under the finger waited for a release that never came. An interrupted swipe could also leave a page between two tabs. Both faults were reproduced on 1.9 and no longer occur with the same steps in 2.0.

Version code 18 passed 88 JVM tests, 10 JavaScript access scenarios and four playback script scenarios. The Android 14 emulator ran the network instrumentation suite in an isolated debug installation: nine tests passed and the optional speech-model test was skipped. Release lint reported zero errors, 57 warnings and six hints.

An installation of 1.7.1 with a bookmark, a download and a started episode was updated in place to 1.9 and then to 2.0. All three were kept and playback continued. The APK is signed with the certificate of 1.7.1 and is 16 KB zip aligned.

The settings, queue, episode and glass sheets, a dialog, the floating page buttons and a held slider, switch, segmented control and tab bar were looked at on the emulator in light and dark, with Liquid Glass on and off. The system vibration log showed the composed effects for each touch and none after **Vibration** was switched off. How they feel was not judged, as the emulator has no motor.

The release APK then took four runs of 2,200 random touches, swipes, rotations and key presses with different seeds, each followed by leaving and reopening the app several times. There was no crash and no ANR, one activity was left each time, and the tabs still responded. The app also came back after its process was killed in the background. During earlier runs on an overloaded computer Android logged ANRs for 1.9 and once for a debug build of 2.0; they did not recur with the same seed on an idle computer.

No physical Android device or live paid account was used for this release. The tools of the FAZ+ player and Android versions other than 14 were not exercised.

APK size: 44,103,855 bytes. APK SHA-256 `f42b512ffde774aa106b095c466ec9711419d7688275a49525736329b6b0eb80`.

## Hörraum 2.0.1

Version code 19 makes sliders and switches easier to feel. In 2.0 a phone whose motor cannot play composed effects got nothing while a slider was dragged; it now plays the phone's own tick.

It passed 88 JVM tests, 10 JavaScript access scenarios and four playback script scenarios. Nine network instrumentation tests passed on the Android 14 emulator and the optional speech-model test was skipped. Release lint reported zero errors, 57 warnings and six hints. The vibration log showed a click on grabbing a slider, ticks on the way and a click on letting go, and one effect per switch. The same was seen in a debug build that was told its motor cannot compose effects. The APK installed over 2.0 and took 2,200 random touches without a crash or ANR. No physical device was used.

APK size: 44,103,851 bytes. APK SHA-256 `634fcd7e1b7f711e6121fd60c54a04ef4946b01e906d7558e81b87a2eda9aadc`.

## Hörraum 2.0.2

Version code 20 announces new episodes of subscribed shows, refreshes every list when the app comes back and reworks the back gesture and the closing player.

It passed 95 JVM tests, 10 JavaScript access scenarios and four playback script scenarios. Nine network instrumentation tests passed on the Android 14 emulator and the optional speech-model test was skipped. Release lint reported zero errors, 60 warnings and six hints.

For the notifications, the newest episodes of one subscribed and one other show were removed from the cache of a debug installation. The app was swiped out of the recent apps, its process ended and the refresh job started by hand. It fetched 22 feeds and announced only the subscribed show. With **Neue Folgen melden** switched off, the same run announced nothing. The intent behind the notification opened the show page. The four-hour schedule itself was not waited for.

The back gesture was held halfway on a show page, the list of shows, a Mediathek page, the player and the settings, and the player was held at several heights, upright and sideways, in light and dark. An installation of 2.0.1 with a subscription was updated in place, kept it and asked for the notification permission. The release APK then took two runs of 2,200 random touches without a crash or ANR. No physical device was used.

APK size: 44,103,931 bytes. APK SHA-256 `2c8086d2417b612a7caefa8bf1723a0792cb5871f6e80e443a6c55ac83efe9f3`.

## Hörraum 2.5

Version code 21 takes its colours from the covers, adds a second player layout, rebuilds the Mediathek and removes the doubled mini player and the colour change while the player closes.

It passed 111 JVM tests and all ten instrumentation tests on an Android 13 emulator. Release lint reported zero errors, 65 warnings and six hints. The colour matching was run over 102 public podcast covers and found a colour for each; the JVM tests check text contrast for generated colours across all hues.

The player was held at several heights with cover and system colours, in both layouts, upright and sideways, in light and dark, with the glass effect on and off, and once with enlarged text and display size. A recording showed the cover at its full width before the page had arrived, and unchanged afterwards. An installation of 2.0.2 with a subscription and a started episode was updated in place and kept both. The release APK then took 2,200 random touches without a crash or ANR. The FAZ.NET login page opened, but no account was used, so subscriber playback was not tested. No physical device was used.

APK size: 44,153,079 bytes. APK SHA-256 `9e45ad3c43ef10f65e37781a386b5580e392f485984e1e69d19ba99c33bf362d`.

## Hörraum 2.5.1

Version code 22 replaces the squircle corners of cards, tiles and covers with plain, tighter ones. The cover keeps the same corners in the mini player, on its way and in the full player.

It passed 111 JVM tests. Release lint reported zero errors, 65 warnings and six hints. The main pages, both players, a sheet and the settings were checked by eye on an Android 13 emulator, Heute, the Mediathek and the glass settings also in dark mode. The instrumentation tests were not repeated. An update from 2.5 kept the current episode and its position. The release APK then took 2,200 random touches without a crash or ANR. No physical device was used.

APK size: 44,153,083 bytes. APK SHA-256 `463d7c2e8e506e5f79edf63de282a604e4b99ee0f89ec043ce84314ab9043144`.

## Hörraum 2.6

Version code 23 adds Google Cast speakers, Android Auto, buttons for speed and bookmark outside the app, ten languages, calmer animations and a lighter way of drawing for weaker phones.

It passed 136 JVM tests, 10 JavaScript access scenarios and four playback script scenarios. All 24 instrumentation tests passed on an Android 13 emulator, with the optional speech-model test and the speaker display skipped. Lint reported zero errors, 78 warnings and six hints.

The texts moved out of the code into resource files in English, German, French, Spanish, Italian, Portuguese, Dutch, Polish, Czech and Turkish. A test compares all ten for missing texts, values and plural forms. Home and library were looked at in every language, the other pages, settings and sheets in the wordiest ones. All instrumentation tests passed in German. A phone set to Japanese showed English, one with Japanese before German showed German. The translations were not reviewed by native speakers.

The car screens were checked on an Android Automotive 13 emulator with the release APK: first start with an empty library, the four tabs, a show page, playback, cover and buttons. Android Auto on a phone with a real car display was not tested.

No Cast device was available. The speaker sheet, connecting, volume and Android's own output picker were checked with simulated devices, which list and connect but play nothing. Moving the queue, position and speed is covered by tests between two local players.

Menus, sheets, pages, both players, the queue and the light and dark change were recorded in slow motion and checked picture by picture. On an emulator limited to two throttled processor cores, median shares of late frames over three launches fell from 65 to 47 per cent on Heute, 51 to 30 when changing tabs, 49 to 29 for the player and 40 to 23 for a sheet. Cold starts took as long as before. No weak phone was measured.

FAZ+ was tested with a paid account: after signing in, the app returned by itself and showed the access, an episode for subscribers played, and an expired session was noticed. No account data is part of the release.

An update from 2.5.1 kept the current episode, its position and bookmarks. A release build that came before the languages took 5,600 random touches without a crash or ANR, the published one another 2,200. Changing the language during playback kept the episode running and the open sheet in place. No physical device was used.

APK size: 44,632,029 bytes. APK SHA-256 `358175487cf8108db2ba83583c36829bb699cdae383d1574aae1b59bbb9eb889`.

## Hörraum 3.0

Version code 24 gives Android Auto its own pages with large covers, adds twenty languages, a language row in the settings and a switch for the plain car list, and divides very long German words in titles properly.

It passed 139 JVM tests, 10 JavaScript access scenarios and four playback script scenarios. Of 28 instrumentation tests on an Android 13 phone emulator, 23 passed and five were skipped because they need a speech model, a chosen episode or a person watching. The 15 car tests also passed on an Android 16 car emulator. Lint reported zero errors, 104 warnings and six hints.

The car pages were looked at in English, German and Japanese at 1280×800, 1920×720, 2560×720, 800×480, 1280×590, 1080×1920 and 768×1024. Tabs, a show page, search, the queue, the player, the way back and a lost connection were tried by hand, also with a release build. This was a simulated car. Android Auto from a phone to a real car display was not tested.

Today, the library and the settings were looked at in each of the twenty new languages. The translations were not reviewed by native speakers. Arabic and Persian are left out because the layout is not mirrored yet.

An update from 2.6 kept the current episode, its position and a bookmark. The published APK took 3,500 random touches without a crash or ANR of the app. Changing the language during playback kept the episode running. The instrumentation tests and the car check ran before the last change, which only affects how long words in titles are divided. No physical device was used.

APK size: 45,178,724 bytes. APK SHA-256 `e3e7fde9e7f9d64e8fbedfe97dbcdeb7dd8b65981be619d642b88920b325b391`.
