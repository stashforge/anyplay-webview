import java.security.MessageDigest

plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "dev.anyplay.webview"
    compileSdk = 37
    buildToolsVersion = "35.0.0"
    defaultConfig {
        applicationId = "dev.anyplay.webview"
        minSdk = 28
        targetSdk = 35
        versionCode = 90
        versionName = "0.2.0-nightly.80"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    // Development targets the Redmi. Keep release ABI coverage independent.
    buildTypes.getByName("debug") {
        if (providers.gradleProperty("anyplayUniversal").orNull != "true") {
            ndk.abiFilters.add("arm64-v8a")
        }
    }
    packaging.jniLibs.useLegacyPackaging = true
    buildFeatures { aidl = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("anyplay.previews", providers.gradleProperty("anyplayPreviews").orNull ?: "false")
            }
        }
    }
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/notices"))
}
val copyNotices by tasks.registering(Copy::class) {
    from(rootProject.file("THIRD_PARTY_NOTICES.md"))
    into(layout.buildDirectory.dir("generated/notices"))
}
tasks.named("preBuild") { dependsOn(copyNotices) }
// Keep the per-instance Android bridge. The 1.0 bridge links LIBAVCODEC_62,
// matching REX's FFmpeg 8 libraries. Never mix in 1.1's LIBAVCODEC_63 bridge.
fun pinnedMpvArchive(path: String, sha256: String): File {
    val file = rootProject.file(".gradle/mpv/" + path.substringAfterLast('/'))
    if (!file.exists()) {
        check(!gradle.startParameter.isOffline) { "Run once online to cache ${file.name}" }
        file.parentFile.mkdirs()
        val tmp = File.createTempFile("download", ".aar", file.parentFile)
        try {
            uri(path).toURL().openStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
            check(tmp.renameTo(file))
        } finally { tmp.delete() }
    }
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(65536)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            digest.update(buffer,0,n)
        }
    }
    check(digest.digest().joinToString("") { "%02x".format(it) } == sha256) {
        "Unexpected checksum for $file"
    }
    return file
}
val engine = pinnedMpvArchive(
        "https://mpvrex.github.io/mpvRex-libmpv/com/github/sfsakhawat999/mpvRex-libmpv/v0.1.0/mpvRex-libmpv-v0.1.0.aar",
        "42ed7d422403add93f1b85ad631892ee821f8d52ca2be565d78b73dcc4e39c9e")
// Extract the subtitle fallback explicitly. The native AAR only carries JNI libraries.
copyNotices.configure {
    from(zipTree(engine)) {
        include("assets/subfont.ttf")
        eachFile { path = "subfont.ttf" }
        includeEmptyDirs = false
    }
    doLast {
        check(destinationDir.resolve("subfont.ttf").length() == 14_700_060L) { "Missing subtitle font" }
    }
}
val playerRuntime by tasks.registering(Zip::class) {
    archiveFileName.set("anyplay-mpv.aar")
    destinationDirectory.set(layout.buildDirectory.dir("generated/mpv"))
    val bridge = pinnedMpvArchive(
        "https://repo.maven.apache.org/maven2/dev/jdtech/mpv/libmpv/1.0.0/libmpv-1.0.0.aar",
        "df146592480fc8418415a06b1f1a1d6318b0088e21f52254b0e9a82b61ca8fa2")
    from(zipTree(bridge)) { exclude("jni/**"); include("classes.jar","AndroidManifest.xml","R.txt","proguard.txt","META-INF/**") }
    from(zipTree(bridge)) { include("jni/*/libplayer.so") }
    from(zipTree(engine)) { include("jni/*/*.so"); exclude("jni/*/libplayer.so") }
}
dependencies {
    implementation(files(playerRuntime))
    implementation("androidx.webkit:webkit:1.12.0")
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("com.google.code.gson:gson:2.12.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.robolectric:robolectric:4.14.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
