# Release Procedure

## Nightly.80 readiness

The nightly branch contains the ARM64 debug player (version code 90, player API 6).
Before distributing a player APK, finish native dependency notices and the
corresponding source package. Verify clean installation and upgrades, pairing,
local and remote playback, and rotation on devices. Keep credentials, signing
keys, logs and local build outputs out of source control.

## Historical WebView preview

- App ID: `dev.anyplay.webview`.
- Version: `0.1.9`, versionCode `10`.
- Git tag: `v0.1.9-preview`.
- Asset: `anyplay-webview-0.1.9-preview.apk`, plus `SHA256SUMS`.
- Mark the release as a pre-release and identify the APK as a debug/development
  build. Do not describe it as a hardened production build.

The initial APK is the exact v10 binary tested on the phone, not a new CI build.
Its SHA-256 is:

```text
2b452f4564f34f08c4e27577304c76f2d5e7f120cfcd03b288c5ac2d61ce7035
```

The public signing certificate SHA-256 fingerprint (not the private key) is:

```text
d9bcd5c0916271dc4b5bc52ffaea8609ce10413d82ea5b59f6f1afe3f8fe6d0e
```

## Before Publishing

1. Run JVM tests, lint and both APK assemblies. Check the APK's actual package,
   versionCode, versionName and signing certificate rather than relying only on
   Gradle source values.
2. Verify source and APK correspondence. Any runtime change requires a rebuilt
   APK and appropriate device checks before publication.
3. Verify signing certificate continuity against the previous public APK. Keep
   the signing key private and backed up separately; never commit/upload a
   keystore, password, pairing credential, provider cookie or local toolchain.
4. Record tests and honest limitations. This preview needs a companion-enabled
   CLI; do not imply that an older public CLI supports it.
5. Tag the reviewed commit, upload the APK/checksum and inspect the resulting
   GitHub release assets. Do not overwrite an existing published version silently.

## Future Signing

Android accepts an update only if its package/signing identity is compatible.
An automatically generated debug key on another machine or CI runner will not
necessarily match this preview. Do not publish such an APK as an update.

A production signing strategy, secure backup and any migration from the current
development certificate must be decided before a stable release. Changing the
certificate can require reinstalling and pairing again; do not silently reset
working installations.
