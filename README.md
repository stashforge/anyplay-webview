# Anyplay for Android

**0.2.0-nightly.80 · Android 9+ · ARM64 debug build · Player API 6**

Browse local video folders and play files with the embedded mpv player. Pair
with the [Anyplay CLI for Termux](https://github.com/stashforge/anyplay/tree/nightly)
to play episodes from the terminal and use isolated WebView sessions for
supported providers. Local playback works without Termux or pairing.

This branch contains development source. The [0.1.9 preview](https://github.com/stashforge/anyplay-webview/releases/tag/v0.1.9-preview)
only provides the earlier WebView integration. For the current player, follow
[Build and test](#build-and-test). The app retains the package name
`dev.anyplay.webview`. Android requires matching signing certificates for an
in-place update. Keep your signing key and back up settings before changing builds.

## Watch a video

- Allow access to the videos you want to browse. Add folders in library
  settings or open a folder temporarily. Use the floating play menu to open
  a file, a link or recent playback.
- Tap the title for **Now playing**. Switch between list and grid to see
  watched episodes and resume progress when the CLI supplies a queue.
- Tap the quality label to see available mirrors. The active mirror starts
  expanded. Open more groups to compare resolutions without closing the first.
- Use the audio and subtitle panels to select tracks and adjust timing.
  **Settings → Subtitles** previews plain text at the player scale. Styled
  tracks and mpv configuration can override the preview.
- Tap rotation for a temporary change. Hold it for session options including
  matching the video, portrait or landscape lock, and free rotation.
- Open **Player options → Playback information** to inspect transport,
  buffering and timing. Direct playback and proxy playback depend on the source.

## Pair with Termux

Install the [nightly CLI](https://github.com/stashforge/anyplay/tree/nightly#termux)
on the same device. Use your installed executable name for the commands below.

1. Open the app and run `anyplay companion pair` in Termux.
2. Go to **Connections → Pairing & clients → Pair new client**.
3. Choose **WebView + player**, **WebView only** or **Player only**. Grant
   access only to clients you trust. Copy the temporary code.
4. Paste the code at the hidden terminal prompt. Check the saved scope with
   `anyplay companion status`.

With player access, try `anyplay history --player companion`. Leave Termux
running for queue changes and streams using the CLI proxy. If Android blocks
background startup, open Anyplay and retry. Use `anyplay companion release`
to free playback control and `anyplay companion stop` to stop the service.
To remove access, revoke the client under **Pairing & clients**, then run
`anyplay companion unpair` to forget its local credential.

## Provider Support

| Provider | Companion Path | Verified |
| --- | --- | --- |
| Senshi | Local JavaScript runtime with CLI-validated HTTP requests | Sub/Dub source resolution, video/audio and subtitles |
| AnimePahe | Isolated website session and conditional verification window | Search, title details, episodes, quality mirrors and HLS audio/video |
| Kwik | Isolated website session when ordinary HTTP is challenged | AnimePahe's direct-HLS extraction path; form-POST fallback not live-verified |

Normal HTTP is attempted first. Saved WebView state is reused when needed.
If verification does not complete quietly, the existing website session can be
shown for user interaction. Cloudflare acceptance is not guaranteed on every
site/device; this is not a universal verification bypass.

Protected incognito website fallback is not supported in this preview. Linux
uses Anyplay's separate desktop browser integration, not this Android app.

## Privacy And Security

- Control listens only on `127.0.0.1:18765`; authenticated requests and responses
  use signatures and replay protection after explicit one-time pairing.
- Provider profiles keep cookies separate. No personal browser profile is read,
  no global cookie clearing is performed, and website cookies are not exported
  to the CLI.
- Website jobs accept only fixed approved HTTPS destinations, not caller-supplied
  website scripts. Captured website content remains untrusted provider input.
- No broad native JavaScript interface, file/shell bridge, WebView debugging,
  boot autostart or TLS verification bypass is provided.
- Jobs, queues, response sizes and service lifetime are bounded. Cancellation
  stops owned work; an idle service stops automatically.
- WebView settings and host checks are not an OS network sandbox. WebRTC,
  subresource redirects, compromised devices and manufacturer restrictions
  remain limitations.

Pairing data and website state are private app/client data, not repository or
release assets. App updates using the same signing identity preserve that data.

## Build and test

Install JDK 17 and Android SDK Platform 37 / Build Tools 35.0.0. Set
`ANDROID_HOME` to your SDK, or put its path in an untracked `local.properties`.
The first build downloads pinned player dependencies and verifies their checksums. The Gradle wrapper pins Gradle 8.11.1 and checks its distribution checksum.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

```sh
./gradlew :app:assembleDebugAndroidTest
```

The second command builds instrumentation tests; it does not install or execute
them. Device tests require a connected device and a separate explicit test run.
The optional `build-local.sh` helper supports an isolated toolchain via
`ANYPLAY_ANDROID_TOOLS`; it is not required for normal builds.

The default debug build targets `arm64-v8a`. Run `./gradlew :app:testDebugUnitTest -PanyplayPreviews=true --tests '*.UiPreviewTest.captionSize*'`
to render subtitle samples without installing an APK. Output goes to
`app/build/outputs/ui-previews/`.

See [nightly changes](docs/PLAYER-NIGHTLY.md), [release readiness](docs/RELEASING.md)
and [third-party notices](THIRD_PARTY_NOTICES.md). The Python diagnostics
under `client/` import the CLI's transport implementation.
