# Third-Party References And Dependencies

Original companion implementation; no Aniyomi application source copied.
The unattached WebView/main-executor/timeout/cleanup lifecycle was informed by
Aniyomi's Apache-2.0 CloudflareInterceptor:
https://github.com/aniyomiorg/aniyomi/blob/main/core/common/src/main/java/eu/kanade/tachiyomi/network/interceptor/CloudflareInterceptor.kt

AndroidX WebKit 1.12.0: Apache License 2.0. Android Open Source Project contributors.
https://android.googlesource.com/platform/frameworks/support/+/androidx-main/LICENSE.txt

Kotlin standard library: Apache License 2.0, JetBrains contributors.
https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt

NanoHTTPD 2.3.1: BSD 3-Clause License, NanoHTTPD contributors.
https://github.com/NanoHttpd/nanohttpd/blob/nanohttpd-project-2.3.1/LICENSE.md
Its bundled copyright/license are retained in the distribution notice below.

Gson 2.12.1: Apache License 2.0, Google Inc. and contributors.
https://github.com/google/gson/blob/gson-parent-2.12.1/LICENSE

Test/build dependencies are not runtime service APIs: JUnit, AndroidX Test,
org.json test implementation, Android Gradle Plugin and Gradle. Publisher license
metadata remains in their downloaded artifacts. SDK/JDK installation terms and
download inventory remain in the workspace-local toolchain's records.

## NanoHTTPD License

Copyright (c) 2012-2013 by Paul S. Hawke, 2001,2005-2013 by Jarno Elonen, 2010 by Konstantinos Togias
All rights reserved.

Redistribution and use in source and binary forms, with or without modification, are permitted provided that the following conditions are met:

* Redistributions of source code must retain the above copyright notice, this list of conditions and the following disclaimer.
* Redistributions in binary form must reproduce the above copyright notice, this list of conditions and the following disclaimer in the documentation and/or other materials provided with the distribution.
* Neither the name of the NanoHttpd organization nor the names of its contributors may be used to endorse or promote products derived from this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
