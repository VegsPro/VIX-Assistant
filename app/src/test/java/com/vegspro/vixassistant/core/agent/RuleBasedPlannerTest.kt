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

    @Test fun savedMusicAppPhraseUsesLocalMusicLauncher() {
        listOf("открой моё музыкальное приложение", "запусти моё музыкальное приложение").forEach { command ->
            val plan = planner.plan(command)
            assertEquals(command, "android.local_command", plan.actions.single().toolId)
            assertFalse(command, plan.requiresModelReasoning)
        }
    }

    @Test fun mediaTransportCommandsAreRoutedLocally() {
        val expected = mapOf(
            "поставь музыку на паузу" to "pause",
            "останови музыку" to "stop",
            "выключи музыку" to "stop",
            "прекрати воспроизведение" to "stop",
            "следующий трек" to "next",
            "предыдущую песню" to "previous",
            "продолжи музыку" to "play"
        )
        expected.forEach { (command, operation) ->
            val plan = planner.plan(command)
            assertEquals(command, "android.media_controls", plan.actions.single().toolId)
            assertEquals(command, operation, org.json.JSONObject(plan.actions.single().input).getString("operation"))
            assertFalse(command, plan.requiresModelReasoning)
        }
    }

    @Test fun recentNotificationPhrasesUseThreeItemOneMinuteScope() {
        listOf(
            "что мне пришло",
            "что мне пришло за последнюю минуту",
            "что пришло",
            "что нового",
            "прочитай последние уведомления"
        ).forEach { command ->
            val plan = planner.plan(command)
            assertEquals(command, "android.notifications", plan.actions.single().toolId)
            assertEquals(command, "recent", org.json.JSONObject(plan.actions.single().input).getString("scope"))
            assertEquals(command, 3, org.json.JSONObject(plan.actions.single().input).getInt("limit"))
            assertFalse(command, plan.requiresModelReasoning)
        }
    }

    @Test fun generalNotificationRequestsReadEverythingCurrentlyInShade() {
        listOf("прочитай уведомления", "покажи уведомления", "какие уведомления у меня есть", "сколько у меня уведомлений").forEach { command ->
            val plan = planner.plan(command)
            assertEquals(command, "android.notifications", plan.actions.single().toolId)
            assertEquals(command, "active", org.json.JSONObject(plan.actions.single().input).getString("scope"))
            assertFalse(command, plan.requiresModelReasoning)
        }
    }

    @Test fun appLaunchWithPlayRequestUsesMultiStepPlanner() {
        val plan = planner.plan("Открой KION и нажми плей")
        assertTrue(plan.requiresModelReasoning)
        assertTrue(plan.actions.isEmpty())
    }

    @Test fun greetingReturnsDirectReplyWithoutDeviceAction() {
        val plan = planner.plan("Привет!")
        assertTrue(plan.actions.isEmpty())
        assertFalse(plan.requiresModelReasoning)
        assertEquals("Привет! Я Векс. Я на связи.", plan.assistantReply)
    }

    @Test fun alarmStopwatchBatteryAndLockCommandsUseLocalExecutor() {
        listOf("Поставь будильник на 7:30", "запусти секундомер", "сколько батареи", "заблокируй телефон").forEach { command ->
            val plan = planner.plan(command)
            assertEquals(command, "android.local_command", plan.actions.single().toolId)
            assertFalse(plan.requiresModelReasoning)
        }
    }

    @Test fun smsIsClassifiedAsExternalAction() {
        val plan = planner.plan("Напиши SMS на номер +431234567, текст Привет")
        assertEquals(ActionCategory.SEND_OR_PUBLISH_EXTERNALLY, plan.actions.single().category)
    }

    @Test fun screenshotUsesAccessibilityTool() {
        val plan = planner.plan("Сделай скриншот")
        assertEquals("android.screen_accessibility", plan.actions.single().toolId)
        assertFalse(plan.requiresModelReasoning)
    }

    @Test fun volumeCommandsUseLocalExecutor() {
        listOf("громкость на 40%", "включи звук").forEach { command ->
            val plan = planner.plan(command)
            assertEquals("android.local_command", plan.actions.single().toolId)
        }
    }

    @Test fun emailCompositionRequiresExternalSendApproval() {
        val plan = planner.plan("Напиши письмо на test@example.com тема Встреча текст Давай встретимся завтра")
        assertEquals(ActionCategory.SEND_OR_PUBLISH_EXTERNALLY, plan.actions.single().category)
    }

    @Test fun mapNavigationIsClassifiedAsNavigation() {
        val plan = planner.plan("Построй маршрут до вокзала")
        assertEquals(ActionCategory.NAVIGATE_OR_OPEN_APP, plan.actions.single().category)
    }

    @Test fun unknownRequestRequiresModelReasoning() {
        val plan = planner.plan("Составь план поездки и сравни варианты")
        assertTrue(plan.requiresModelReasoning)
        assertTrue(plan.actions.isEmpty())
    }
}
