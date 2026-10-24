package dev.anyplay.webview.profiles

/** Fixed profile IDs; Senshi's mediated runtime never navigates a real site. */
object ProbeProfiles {
    const val RUNTIME_SUFFIX = "native_profile_probe_v1"
    fun nativeName(profile: String): String = when (profile) {
        "probe" -> "anyplay_probe_default"
        "probe_a" -> "anyplay_probe_a"
        "probe_b" -> "anyplay_probe_b"
        "senshi" -> "anyplay_senshi"
        "animepahe" -> "anyplay_animepahe"
        "kwik" -> "anyplay_kwik"
        else -> throw IllegalArgumentException("Unknown offline profile")
    }
    fun storageEnabled(profile: String): Boolean {
        nativeName(profile)
        return profile in setOf("probe_a", "probe_b") || profile in SitePolicy.profiles
    }
}

class WorkerProfile {
    private var initialized = false
    fun connect(profile: String, initialize: (String) -> Unit) {
        ProbeProfiles.nativeName(profile)
        if (!initialized) {
            initialize(ProbeProfiles.RUNTIME_SUFFIX)
            initialized = true
        }
    }
    fun forJob(profile: String, nativeSupported: Boolean): String? {
        check(initialized)
        val name = ProbeProfiles.nativeName(profile)
        if (nativeSupported) return name
        if (profile == "probe") return null
        throw UnsupportedOperationException("Native profiles unavailable")
    }
}
