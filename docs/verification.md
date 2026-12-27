# Verification log

Checks on 27 December 2026 used JDK 17, Android SDK 37.2 and a Google Play Android 14 x86_64 emulator.

## Podcast sources

A separate JVM run exercised the catalogue and parser against the live public feeds. All 17 returned usable entries, yielding 447 episodes at the configured per-show limit of 30. All had public audio URLs. There were 368 entries with a WebVTT track. The first sampled transcript contained 313 timestamped cues. All 17 artwork URLs returned an image and the programme pages responded to the availability check. These are point-in-time results. Entries may repeat between shows.

## Tests

- The eight feed unit tests cover the catalogue, timestamp parsing, date formats, descriptions, explicit previews, missing enclosures, stable IDs, size limits and rejected external entities.
- Two library tests cover FAZ.NET link normalization, rejection of misleading hosts and paths, and time and speed formatting.
- A device test parsed an RSS fixture with Android's SAX implementation.
- A device test decoded an MP3 and checked timestamp grouping.
- A network-enabled device test retrieved a public Frühdenker episode and its timed text, verified the local media duration, then read the captions with the network URL removed. The test deleted both temporary files.
- A device test fetched the German Vosk model, checked its digest, ran speech recognition on a short synthetic German recording, asserted the presence of expected words and valid timestamp ranges, then removed the test transcript. This smoke check does not measure recognition accuracy for a long programme.

No publisher password, subscriber cookie, paid stream or personal recording was used in testing.

## Scope and artifact

The delivered Hörraum 1.0 APK is the locally signed debug build for sideloading. Its package is de.hoerraum. The Android SDK verified the APK's v2 signature and alignment. The delivered file matched the APK installed for the four device tests byte for byte.

SHA-256 `00862a55bcdd0406bfde4de6f9f150bc61de5846f57579db1e2c99933209ad59`

All ten JVM tests and four instrumented tests passed. A follow-up walkthrough on the same Android 14 device profile used the APK with the SHA-256 above. The [screenshot gallery](screenshots/README.md) covers all four tabs, a show, episode details, the full player, timed transcript, settings and the dark mini-player. The public Frühdenker stream advanced, paused and showed the current transcript passage. The emulator displayed a System UI timeout during startup and recovered after selecting Wait.

The walkthrough covered one portrait size. Audio quality, background playback, queue transitions, lock-screen controls, browser handoff, signed-in subscriber playback and the Android 8–12 glass fallback remain unverified.

This version highlights the active passage. Use the location icon for a manual jump back to it. An experimental automatic scrolling change was excluded because a later build was interrupted by host resource pressure.
