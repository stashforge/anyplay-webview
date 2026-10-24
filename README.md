# Anyplay WebView

Android WebView companion for [Anyplay](https://github.com/stashforge/anyplay),
used by the CLI running in Termux. It supplies a local JavaScript runtime and
isolated website sessions when a provider needs a real browser.

**Development preview:** the APK is available, but it requires a
companion-enabled Anyplay build. The public Anyplay release does not yet include
the client used for these tests. Installing this APK alone will not add provider
support to an older CLI.

## Download

Get the APK and `SHA256SUMS` from [Releases](https://github.com/stashforge/anyplay-webview/releases).
The first preview is **0.1.9**, Android versionCode **10**.

- Android 9 or newer, with an up-to-date Android System WebView.
- Termux with a companion-enabled Anyplay installation and Python 3.10 or newer.
- Isolated website profiles require WebView's native multi-profile support;
  unsupported devices fail explicitly rather than sharing provider state.
- Tested on Android 10. Other Android versions and manufacturer background
  restrictions may behave differently.

This preview is a **debug/development APK**, not a production-hardened release.
The release uses the same signing identity as the tested installation. Future
updates must retain that identity; a differently signed build cannot update it.

## Install And Pair

1. Download and open the APK on Android. Allow installation from the app opening
   it if Android asks. To update an existing installation, choose **Update**;
   do not uninstall or clear app data just to update.
2. In Termux, use the Python environment containing your companion-enabled
   Anyplay installation:

   ```sh
   python -m media_cli.services.android_webview.client pair
   ```

3. The command opens **Anyplay WebView**. Tap **Pair**, then **Copy code**.
   Return to Termux and paste the temporary code at the hidden prompt.
   Successful pairing reports `{"paired": true}` without printing the credential.

Pairing is normally needed only once. The CLI reuses the saved credential and
starts the bounded companion service when necessary. Do not pair an untrusted
client: pairing authorizes it to submit runtime jobs.

The dedicated `anyplay companion pair` and `anyplay companion status` commands
are planned, not available in this preview. No separately downloaded pairing
script is required when using the packaged module above. With pipx, use the
Python interpreter inside Anyplay's pipx environment rather than system Python.

For diagnostics, the same module supports `start`, `health`, `smoke` and
`shutdown`. If Android refuses background startup, open the companion manually
and retry. If an installer does not appear, keep Termux visible while opening
the APK.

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

## Build And Test

Install JDK 17 and Android SDK Platform 35 / Build Tools 35.0.0. Set
`ANDROID_HOME` to your SDK, or put its path in an untracked `local.properties`.
The Gradle wrapper pins Gradle 8.11.1 and checks its distribution checksum.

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

Latest verification: **63 JVM tests pass**, lint has **0 errors / 17 warnings**,
and both APK assemblies pass. Instrumentation was compiled, not executed.
Phone checks cover AnimePahe restart reuse/cancellation recovery and Senshi
Sub/Dub source resolution. The user confirmed AnimePahe playback working.

Python files under `client/` are developer diagnostics that import Anyplay's
canonical client; they are not a second maintained transport implementation.

See [release procedure](docs/RELEASING.md) and
[third-party notices](THIRD_PARTY_NOTICES.md).
