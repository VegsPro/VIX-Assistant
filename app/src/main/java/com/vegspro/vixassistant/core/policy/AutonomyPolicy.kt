package com.vegspro.vixassistant.core.policy

/**
 * User-configurable autonomy policy.
 *
 * This class makes a policy decision only. Android permissions and tool-level
 * capability checks must be performed separately before an action is executed.
 */
enum class AutonomyMode {
    LOW,
    BALANCED,
    HIGH,
    CUSTOM
}

enum class ActionCategory {
    READ_LOCAL_DATA,
    NAVIGATE_OR_OPEN_APP,
    CREATE_OR_EDIT_LOCAL,
    REVERSIBLE_SETTING,
    DELETE_OR_BULK_MODIFY,
    SEND_OR_PUBLISH_EXTERNALLY,
    PAYMENT_OR_PURCHASE,
    SECURITY_OR_PERMISSION_CHANGE,
    HIGHLY_DESTRUCTIVE,
    UNKNOWN
}

enum class ActionPolicy {
    ALLOW_AUTOMATICALLY,
    ASK_EVERY_TIME,
    BLOCK
}

enum class PolicyDecision {
    ALLOW,
    REQUIRE_APPROVAL,
    BLOCK
}

data class AutonomySettings(
    val mode: AutonomyMode = AutonomyMode.HIGH,
    val categoryOverrides: Map<ActionCategory, ActionPolicy> = emptyMap(),
    val enabledTools: Set<String> = emptySet(),
    val maxPlanSteps: Int = 20,
    val maxRetriesPerStep: Int = 2,
    val requireVerification: Boolean = true
) {
    init {
        require(maxPlanSteps in 1..100)
        require(maxRetriesPerStep in 0..10)
    }
}

class AutonomyPolicy(
    private val settings: AutonomySettings
) {
    fun decide(
        category: ActionCategory,
        toolId: String,
        toolIsAvailable: Boolean
    ): PolicyDecision {
        if (!toolIsAvailable || toolId !in settings.enabledTools) {
            return PolicyDecision.BLOCK
        }

        // Shell execution and arbitrary screen taps always require explicit approval.
        if (toolId == "android.termux" || (toolId == "android.screen_accessibility" && category == ActionCategory.UNKNOWN)) {
            return if (settings.categoryOverrides[category] == ActionPolicy.BLOCK) PolicyDecision.BLOCK else PolicyDecision.REQUIRE_APPROVAL
        }

        // Catastrophic actions always require a fresh, explicit confirmation.
        if (category == ActionCategory.HIGHLY_DESTRUCTIVE) {
            return if (settings.categoryOverrides[category] == ActionPolicy.BLOCK) PolicyDecision.BLOCK else PolicyDecision.REQUIRE_APPROVAL
        }

        val policy = settings.categoryOverrides[category] ?: defaultPolicy(category)
        return when (policy) {
            ActionPolicy.ALLOW_AUTOMATICALLY -> PolicyDecision.ALLOW
            ActionPolicy.ASK_EVERY_TIME -> PolicyDecision.REQUIRE_APPROVAL
            ActionPolicy.BLOCK -> PolicyDecision.BLOCK
        }
    }

    private fun defaultPolicy(category: ActionCategory): ActionPolicy {
        return when (settings.mode) {
            AutonomyMode.LOW -> ActionPolicy.ASK_EVERY_TIME
            AutonomyMode.BALANCED -> when (category) {
                ActionCategory.READ_LOCAL_DATA,
                ActionCategory.NAVIGATE_OR_OPEN_APP,
                ActionCategory.CREATE_OR_EDIT_LOCAL,
                ActionCategory.REVERSIBLE_SETTING -> ActionPolicy.ALLOW_AUTOMATICALLY
                else -> ActionPolicy.ASK_EVERY_TIME
            }
            AutonomyMode.HIGH -> when (category) {
                ActionCategory.READ_LOCAL_DATA,
                ActionCategory.NAVIGATE_OR_OPEN_APP,
                ActionCategory.CREATE_OR_EDIT_LOCAL,
                ActionCategory.REVERSIBLE_SETTING -> ActionPolicy.ALLOW_AUTOMATICALLY
                ActionCategory.DELETE_OR_BULK_MODIFY,
                ActionCategory.SEND_OR_PUBLISH_EXTERNALLY,
                ActionCategory.PAYMENT_OR_PURCHASE,
                ActionCategory.SECURITY_OR_PERMISSION_CHANGE,
                ActionCategory.HIGHLY_DESTRUCTIVE,
                ActionCategory.UNKNOWN -> ActionPolicy.ASK_EVERY_TIME
            }
            AutonomyMode.CUSTOM -> ActionPolicy.ASK_EVERY_TIME
        }
    }
}
