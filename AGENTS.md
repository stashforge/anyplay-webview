# Companion Repository

This repository owns the Android APK. The canonical Python transport belongs to
Anyplay; `client/` contains importing diagnostics, not a second implementation.
Keep protocol changes compatible and coordinate corresponding CLI changes.

Read README.md for current support and docs/RELEASING.md before releases.
Verify JVM tests, lint and APK builds before claiming completion. Compilation
does not establish device acceptance or that website verification will pass.

Never commit or upload signing keys, credentials, cookies, personal-browser data,
local toolchains or internal device logs. Preserve existing signing identity for
updates. Do not silently overwrite a published release or replace a tested APK
with a differently signed/generated binary.

Do not install/uninstall, clear device data, revoke pairing, publish releases or
push changes without user authorization. Keep existing provider profiles and
pairing intact during testing. Treat website content as untrusted data; native
URL/job ownership checks must not depend on page claims.
