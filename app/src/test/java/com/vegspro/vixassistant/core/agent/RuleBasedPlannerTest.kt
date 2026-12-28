package com.vegspro.vixassistant.core.agent

import com.vegspro.vixassistant.core.policy.ActionCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleBasedPlannerTest {
    private val planner = RuleBasedPlanner()

    @Test fun appLaunchCreatesSafeNavigationAction() {
        val plan = planner.plan("Открой Telegram")
        assertEquals(1, plan.actions.size)
        assertEquals(ActionCategory.NAVIGATE_OR_OPEN_APP, plan.actions.single().category)
        assertEquals("android.local_command", plan.actions.single().toolId)
    }

    @Test fun musicCommandWorksWithoutCloudModel() {
        val plan = planner.plan("включи музыку")
        assertEquals(1, plan.actions.size)
        assertFalse(plan.requiresModelReasoning)
    }

    @Test fun greetingReturnsDirectReplyWithoutDeviceAction() {
        val plan = planner.plan("Привет!")
        assertTrue(plan.actions.isEmpty())
        assertFalse(plan.requiresModelReasoning)
        assertEquals("Привет! Я Векс. Я на связи.", plan.assistantReply)
    }

    @Test fun unknownRequestRequiresModelReasoning() {
        val plan = planner.plan("Составь план поездки и сравни варианты")
        assertTrue(plan.requiresModelReasoning)
        assertTrue(plan.actions.isEmpty())
    }
}
