package com.vegspro.vixassistant.core.voice

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.net.Uri
import android.os.Handler
import android.os.Looper

/**
 * Background-safe cue player. Imported files are persisted as content URIs.
 * Test playback can explicitly bypass the automatic-cues master switch.
 */
object VoiceCuePlayer {
    const val LISTENING = "listening"
    const val THINKING = "thinking"
    const val REASONING = "reasoning"
    const val SPEAKING = "speaking"
    val keys = listOf(LISTENING, THINKING, REASONING, SPEAKING)

    fun setImported(context: Context, key: String, uri: Uri?) {
        if (key !in keys) return
        context.getSharedPreferences("vix_voice_cues", Context.MODE_PRIVATE).edit()
            .putString("uri_$key", uri?.toString()).apply()
    }

    fun imported(context: Context, key: String): String? =
        context.getSharedPreferences("vix_voice_cues", Context.MODE_PRIVATE).getString("uri_$key", null)

    fun play(context: Context, key: String, force: Boolean = false) {
        if (key !in keys) return
        if (!force && !VoiceInteractionSettings(context).soundCues) return

        val uri = imported(context, key)
        if (!uri.isNullOrBlank()) {
            val player = runCatching {
                MediaPlayer.create(context.applicationContext, Uri.parse(uri))
            }.getOrNull()
            if (player != null) {
                runCatching {
                    player.setOnCompletionListener { it.release() }
                    player.setOnErrorListener { mp, _, _ -> mp.release(); true }
                    player.start()
                }.onFailure {
                    runCatching { player.release() }
                    playBuiltIn(context, key)
                }
                return
            }
        }
        playBuiltIn(context, key)
    }

    private fun playBuiltIn(context: Context, key: String) {
        val tone = when (key) {
            LISTENING -> ToneGenerator.TONE_PROP_ACK
            THINKING -> ToneGenerator.TONE_PROP_BEEP
            REASONING -> ToneGenerator.TONE_PROP_PROMPT
            else -> ToneGenerator.TONE_PROP_NACK
        }
        runCatching {
            val generator = ToneGenerator(AudioManager.STREAM_MUSIC, 78)
            if (!generator.startTone(tone, 230)) {
                generator.release()
                return
            }
            Handler(Looper.getMainLooper()).postDelayed({ runCatching { generator.release() } }, 500L)
        }
    }
}
