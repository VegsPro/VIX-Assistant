package com.vegspro.vixassistant.core.agent

import com.vegspro.vixassistant.core.policy.ActionCategory
import com.vegspro.vixassistant.core.policy.AutonomyMode
import com.vegspro.vixassistant.core.policy.AutonomyPolicy
import com.vegspro.vixassistant.core.policy.AutonomySettings
import com.vegspro.vixassistant.core.policy.PolicyDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentRuntimeTest {
    private class FakeTool : AssistantTool {
        override val id = "fake"
        var executions = 0
        override fun isAvailable() = true
        override fun execute(input: String): ToolResult {
            executions++
            return ToolResult(true, "done")
        }
        override fun verify(input: String, result: ToolResult) = result.success
    }

    @Test fun declinedApprovalPreventsExecution() {
        val tool = FakeTool()
        val policy = AutonomyPolicy(AutonomySettings(mode = AutonomyMode.HIGH, enabledTools = setOf("fake")))
        val coordinator = TaskCoordinator(ToolRegistry(listOf(tool)), policy, ActionApproval { false })
        val result = coordinator.run(
            AgentTask("1", "delete something"),
            TaskPlan(listOf(PlannedAction("fake", "x", ActionCategory.DELETE_OR_BULK_MODIFY, "Dangerous")))
        )
        assertEquals(0, tool.executions)
        assertFalse(result.last().success)
    }

    @Test fun verifiedToolActionCompletes() {
        val tool = FakeTool()
        val policy = AutonomyPolicy(AutonomySettings(mode = AutonomyMode.HIGH, enabledTools = setOf("fake")))
        val coordinator = TaskCoordinator(ToolRegistry(listOf(tool)), policy, ActionApproval { true })
        val result = coordinator.run(
            AgentTask("2", "read"),
            TaskPlan(listOf(PlannedAction("fake", "x", ActionCategory.READ_LOCAL_DATA, "Read")))
        )
        assertEquals(1, tool.executions)
        assertTrue(result.single().success)
    }

    @Test fun retrySafeToolRetriesOnlyWithinConfiguredLimit() {
        val tool = object : AssistantTool {
            override val id = "retry"
            var attempts = 0
            override fun isAvailable() = true
            override fun execute(input: String): ToolResult {
                attempts++
                return ToolResult(attempts >= 3, if (attempts >= 3) "ok" else "temporary error")
            }
            override fun canRetry(input: String) = true
        }
        val policy = AutonomyPolicy(AutonomySettings(mode = AutonomyMode.HIGH, enabledTools = setOf("retry")))
        val coordinator = TaskCoordinator(ToolRegistry(listOf(tool)), policy, ActionApproval { true }, maxRetriesPerStep = 2)
        val result = coordinator.run(AgentTask("4", "retry"), TaskPlan(listOf(PlannedAction("retry", "x", ActionCategory.READ_LOCAL_DATA, "Read"))))
        assertEquals(3, tool.attempts)
        assertTrue(result.single().success)
    }

    @Test fun planLengthIsBounded() {
        val tool = FakeTool()
        val policy = AutonomyPolicy(AutonomySettings(mode = AutonomyMode.HIGH, enabledTools = setOf("fake")))
        val coordinator = TaskCoordinator(ToolRegistry(listOf(tool)), policy, ActionApproval { true }, maxActions = 1)
        val actions = listOf(
            PlannedAction("fake", "1", ActionCategory.READ_LOCAL_DATA, "One"),
            PlannedAction("fake", "2", ActionCategory.READ_LOCAL_DATA, "Two")
        )
        coordinator.run(AgentTask("3", "two"), TaskPlan(actions))
        assertEquals(1, tool.executions)
    }
}
