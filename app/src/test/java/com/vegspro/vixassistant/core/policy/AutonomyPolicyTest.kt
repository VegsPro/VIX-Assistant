package com.vegspro.vixassistant.core.policy

import org.junit.Assert.assertEquals
import org.junit.Test

class AutonomyPolicyTest {
    @Test fun highAutonomyAllowsRoutineActions() {
        val policy = AutonomyPolicy(AutonomySettings(mode = AutonomyMode.HIGH, enabledTools = setOf("android.local_command")))
        assertEquals(PolicyDecision.ALLOW, policy.decide(ActionCategory.NAVIGATE_OR_OPEN_APP, "android.local_command", true))
    }

    @Test fun highAutonomyRequiresApprovalForDestructiveActions() {
        val policy = AutonomyPolicy(AutonomySettings(mode = AutonomyMode.HIGH, enabledTools = setOf("android.workspace")))
        assertEquals(PolicyDecision.REQUIRE_APPROVAL, policy.decide(ActionCategory.DELETE_OR_BULK_MODIFY, "android.workspace", true))
    }

    @Test fun highlyDestructiveActionCanBeBlockedButNeverAutoAllowed() {
        val blocked = AutonomyPolicy(AutonomySettings(mode = AutonomyMode.HIGH, categoryOverrides = mapOf(ActionCategory.HIGHLY_DESTRUCTIVE to ActionPolicy.BLOCK), enabledTools = setOf("android.termux")))
        assertEquals(PolicyDecision.BLOCK, blocked.decide(ActionCategory.HIGHLY_DESTRUCTIVE, "android.termux", true))
        val allowedOverride = AutonomyPolicy(AutonomySettings(mode = AutonomyMode.HIGH, categoryOverrides = mapOf(ActionCategory.HIGHLY_DESTRUCTIVE to ActionPolicy.ALLOW_AUTOMATICALLY), enabledTools = setOf("android.termux")))
        assertEquals(PolicyDecision.REQUIRE_APPROVAL, allowedOverride.decide(ActionCategory.HIGHLY_DESTRUCTIVE, "android.termux", true))
    }

    @Test fun termuxAlwaysRequiresApprovalEvenWithUnknownAutoOverride() {
        val policy = AutonomyPolicy(AutonomySettings(mode = AutonomyMode.HIGH, categoryOverrides = mapOf(ActionCategory.UNKNOWN to ActionPolicy.ALLOW_AUTOMATICALLY), enabledTools = setOf("android.termux")))
        assertEquals(PolicyDecision.REQUIRE_APPROVAL, policy.decide(ActionCategory.UNKNOWN, "android.termux", true))
    }

    @Test fun disabledToolIsBlockedRegardlessOfMode() {
        val policy = AutonomyPolicy(AutonomySettings(mode = AutonomyMode.HIGH, enabledTools = emptySet()))
        assertEquals(PolicyDecision.BLOCK, policy.decide(ActionCategory.READ_LOCAL_DATA, "android.notifications", true))
    }
}
