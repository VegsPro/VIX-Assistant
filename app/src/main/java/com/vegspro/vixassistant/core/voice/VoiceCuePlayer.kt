package com.vegspro.vixassistant.core.voice

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.net.Uri

/**
 * Small background-safe cue player. User imports are persisted as content URIs;
 * built-in cues use Android's bundled notification tone generator.
 */
object VoiceCuePlayer {
    const val LISTENING = "listening"
    const val THINKING = "thinking"
    const val REASONING = "reasoning"
    const val SPEAKING = "speaking"
    val keys = listOf(LISTENING, THINKING, REASONING, SPEAKING)

    fun setImported(context: Context, key: String, uri: Uri?) {
        context.getSharedPreferences("vix_voice_cues", Context.MODE_PRIVATE).edit()
            .putString("uri_$key", uri?.toString()).apply()
    }

    fun imported(context: Context, key: String): String? =
        context.getSharedPreferences("vix_voice_cues", Context.MODE_PRIVATE).getString("uri_$key", null)

    fun play(context: Context, key: String) {
        if (!VoiceInteractionSettings(context).soundCues || key !in keys) return
        val uri = imported(context, key)
        if (!uri.isNullOrBlank()) {
            runCatching {
                val player = MediaPlayer.create(context.applicationContext, Uri.parse(uri)) ?: return
                player.setOnCompletionListener { it.release() }
                player.setOnErrorListener { mp, _, _ -> mp.release(); true }
                player.start()
            }.onFailure { playBuiltIn(key) }
        } else playBuiltIn(key)
    }

    private fun playBuiltIn(key: String) {
        val tone = when (key) {
            LISTENING -> ToneGenerator.TONE_PROP_ACK
            THINKING -> ToneGenerator.TONE_PROP_BEEP
            REASONING -> ToneGenerator.TONE_PROP_PROMPT
            else -> ToneGenerator.TONE_PROP_NACK
        }
        runCatching {
            val generator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 58)
            generator.startTone(tone, 180)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ generator.release() }, 350)
        }
    }
}
