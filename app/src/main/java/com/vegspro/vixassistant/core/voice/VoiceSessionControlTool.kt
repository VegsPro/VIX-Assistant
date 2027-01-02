package com.vegspro.vixassistant.core.voice

import android.content.Context
import com.vegspro.vixassistant.core.agent.AssistantTool
import com.vegspro.vixassistant.core.agent.ToolResult

/**
 * Explicit model-selected control for ending a live voice conversation.
 * The microphone remains active until the assistant finishes its spoken reply.
 */
class VoiceSessionControlTool(context: Context) : AssistantTool {
    private val preferences = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override val id: String = "voice.stop_listening"
    override fun isAvailable(): Boolean = true

    override fun execute(input: String): ToolResult {
        preferences.edit().putBoolean(KEY_STOP_AFTER_REPLY, true).apply()
        return ToolResult(true, "Пользовательский голосовой сеанс будет завершён после текущего ответа. Не запускай новый захват микрофона.")
    }

    override fun verify(input: String, result: ToolResult): Boolean = result.success

    companion object {
        const val PREFS = "vix_voice_session_control"
        const val KEY_STOP_AFTER_REPLY = "stop_after_reply"
    }
}
