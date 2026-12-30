package net.forgetwolf.norecord.config

import org.junit.Assert.*
import org.junit.Test

class RulesTest {
    @Test fun revokingScopeRemovesBothPoliciesFromPublishedRules() {
        val saved = RuleSnapshot(setOf("recorder", "removed"), setOf("reader", "removed"))
        val published = saved.forScope(setOf("android", "recorder", "reader"))
        assertEquals(setOf("recorder"), published.blockedCapture)
        assertEquals(setOf("reader"), published.systemBrightness)
        // Keep local choices for an intentional future re-selection.
        assertTrue("removed" in saved.blockedCapture)
    }

    @Test fun emptyScopeCannotPublishStaleRestrictions() {
        val saved = RuleSnapshot(setOf("app"), setOf("app"))
        assertEquals(RuleSnapshot(emptySet(), emptySet()), saved.forScope(emptySet()))
    }

    @Test fun oldOrMalformedPreferenceValuesDoNotEnableRestrictions() {
        assertEquals(RuleSnapshot(emptySet(), emptySet()), RuleSnapshot.decode(mapOf(
            Rules.CAPTURE to true, Rules.BRIGHTNESS to "app")))
        assertEquals(setOf("app"), RuleSnapshot.decode(mapOf(
            Rules.CAPTURE to setOf("app", 42, null))).blockedCapture)
    }
}
