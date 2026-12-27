# Hörraum 1.1 verification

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
