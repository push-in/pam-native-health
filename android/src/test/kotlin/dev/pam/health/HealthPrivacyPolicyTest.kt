package dev.pam.health

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthPrivacyPolicyTest {
    @Test
    fun onlyAbsoluteHttpsUrlsWithAHostAreKept() {
        assertTrue(HealthPrivacyPolicy.valid("https://example.com/privacy"))
        assertTrue(HealthPrivacyPolicy.valid("HTTPS://example.com"))
        for (url in listOf(
            "",
            "http://example.com/privacy",
            "https:///privacy",
            "javascript:alert(1)",
            "intent://example.com#Intent;scheme=https;end",
            "file:///data/data/app/secret",
            "https://example.com/" + "a".repeat(2048),
            "https://exa mple.com/",
        )) {
            assertFalse(url, HealthPrivacyPolicy.valid(url))
        }
    }
}
