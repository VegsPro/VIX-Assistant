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

    @Test fun disabledToolIsBlockedRegardlessOfMode() {
        val policy = AutonomyPolicy(AutonomySettings(mode = AutonomyMode.HIGH, enabledTools = emptySet()))
        assertEquals(PolicyDecision.BLOCK, policy.decide(ActionCategory.READ_LOCAL_DATA, "android.notifications", true))
    }
}
