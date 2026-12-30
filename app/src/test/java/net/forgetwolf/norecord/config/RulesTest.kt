package net.forgetwolf.norecord.config

import org.junit.Assert.*
import org.junit.Test

class RulesTest {
    @Test fun scopeRevocationRemovesAllPoliciesWithoutChangingSavedRules() {
        val saved = RuleSnapshot(setOf("a", "removed"), setOf("b", "removed"), setOf("c", "removed"))
        assertEquals(RuleSnapshot(setOf("a"), setOf("b"), setOf("c")), saved.forScope(setOf("a", "b", "c")))
        assertTrue("removed" in saved.blockedScreenshots)
        assertEquals(RuleSnapshot(), saved.forScope(emptySet()))
    }

    @Test fun legacyCombinedRuleMigratesBothRestrictions() {
        val rules = RuleSnapshot.decode(mapOf(Rules.LEGACY_CAPTURE to setOf("app")))
        assertEquals(setOf("app"), rules.blockedProjection)
        assertEquals(setOf("app"), rules.blockedScreenshots)
    }

    @Test fun explicitEmptyNewRuleOverridesLegacyValue() {
        val rules = RuleSnapshot.decode(mapOf(Rules.LEGACY_CAPTURE to setOf("app"), Rules.PROJECTION to emptySet<String>()))
        assertTrue(rules.blockedProjection.isEmpty())
        assertEquals(setOf("app"), rules.blockedScreenshots)
    }

    @Test fun disablingProjectionKeepsOtherRulesBlocked() {
        val old = RuleSnapshot(setOf("app"), setOf("app"), setOf("app"))
        assertEquals(old.copy(blockedProjection = emptySet()), old.withRule("app", Rules.PROJECTION, false))
    }

    @Test fun screenshotOnlyRuleDoesNotBlockProjection() {
        val rules = RuleSnapshot().withRule("app", Rules.SCREENSHOT, true)
        assertEquals(RuleSnapshot(blockedScreenshots = setOf("app")), rules)
    }

    @Test fun malformedValuesDoNotEnableRules() {
        assertEquals(RuleSnapshot(), RuleSnapshot.decode(mapOf(Rules.PROJECTION to true, Rules.SCREENSHOT to "app")))
        assertEquals(setOf("app"), RuleSnapshot.decode(mapOf(Rules.SCREENSHOT to setOf("app", null, 42))).blockedScreenshots)
    }
}
