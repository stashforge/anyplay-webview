package dev.anyplay.webview

import dev.anyplay.webview.profiles.SitePolicy
import dev.anyplay.webview.profiles.ProbeProfiles
import dev.anyplay.webview.jobs.JobRegistry
import org.junit.Assert.*
import org.junit.Test

class SitePolicyTest {
    @Test fun rejectsDuplicateUrlEvenWhenBothDestinationsAreSameOrigin() {
        assertThrows(Exception::class.java) {
            SitePolicy.request("animepahe", """{"url":"https://animepahe.pw/first","url":"https://animepahe.pw/second"}""")
        }
    }
    @Test fun fixedWebsiteProfilesAreIsolatedAndPersistent() {
        assertNotEquals(ProbeProfiles.nativeName("animepahe"), ProbeProfiles.nativeName("kwik"))
        assertNotEquals(ProbeProfiles.nativeName("animepahe"), ProbeProfiles.nativeName("senshi"))
        assertTrue(ProbeProfiles.storageEnabled("animepahe"))
        assertTrue(ProbeProfiles.storageEnabled("kwik"))
    }
    @Test fun permitsOnlyBoundedDeclarativeGetRequests() {
        assertEquals("https://animepahe.pw/api?m=search&q=oshi%20no%20ko",
            SitePolicy.request("animepahe", """{"url":"https://animepahe.pw/api?m=search&q=oshi%20no%20ko"}"""))
        for (bad in listOf("1+1", "{}", """{"url":"https://animepahe.pw/","script":"1+1"}""",
                """{"url":"https://animepahe.pw/","url":"https://kwik.cx/"}""")) {
            assertThrows(Exception::class.java) { SitePolicy.request("animepahe", bad) }
        }
    }
    @Test fun rejectsUnsafeAndCrossProviderDestinations() {
        for (url in listOf("http://animepahe.pw/", "https://animepahe.pw.evil.test/",
                "https://user:pass@animepahe.pw/", "https://animepahe.pw:444/",
                "https://animepahe.pw/#fragment", "https://127.0.0.1/", "file:///data/private",
                "https://kwik.cx/", "https://animepahe.pw/%0d%0a", "https://animepahe.pw/a\\b")) {
            assertThrows(Exception::class.java) { SitePolicy.validate("animepahe", url) }
        }
        assertThrows(Exception::class.java) { SitePolicy.validate("senshi", "https://animepahe.pw/") }
    }
    @Test fun mainFrameIsSameOriginAndResourcesAreExplicit() {
        val base = "https://animepahe.pw/"
        assertTrue(SitePolicy.navigation(base, "https://animepahe.pw/api"))
        assertFalse(SitePolicy.navigation(base, "https://animepahe.org/"))
        assertTrue(SitePolicy.resource(base, "https://challenges.cloudflare.com/turnstile/script"))
        assertFalse(SitePolicy.resource(base, "https://unrelated.test/x"))
        assertFalse(SitePolicy.resource(base, "http://challenges.cloudflare.com/"))
        assertFalse(SitePolicy.allowed(base, "https://challenges.cloudflare.com/", true))
        assertTrue(SitePolicy.allowed(base, "https://challenges.cloudflare.com/", false))
    }
    @Test fun websiteJobsNeverExecuteCallerScript() {
        val registry = JobRegistry { 0 }
        val session = registry.createSession("animepahe")
        assertThrows(Exception::class.java) { registry.submit(session, "fetch('https://evil.test')") }
        assertThrows(Exception::class.java) { registry.submit(session, """{"url":"https://animepahe.pw/"}""", mediated=true) }
        assertEquals("queued", registry.submit(session, """{"url":"https://animepahe.pw/"}""").status)
    }
    @Test fun verificationTicketsAreGenerationAndLifetimeBound() {
        var now = 0L
        val registry = JobRegistry { now }
        val sid = registry.createSession("animepahe")
        registry.submit(sid, """{"url":"https://animepahe.pw/"}""", 100)
        val job = registry.startNext()!!
        val ticket = "a".repeat(64)
        assertFalse(registry.offerVerification(job.id, job.generation+1, ticket, "animepahe.pw"))
        assertTrue(registry.offerVerification(job.id, job.generation, ticket, "animepahe.pw"))
        assertEquals(ticket, registry.verification(job.id)?.first)
        registry.cancel(job.id)
        assertNull(registry.verification(job.id))
        now = 1000
        assertFalse(registry.offerVerification(job.id, job.generation, ticket, "animepahe.pw"))
    }
}
