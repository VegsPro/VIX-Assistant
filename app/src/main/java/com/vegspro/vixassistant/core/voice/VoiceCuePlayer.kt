package com.vegspro.vixassistant.core.voice

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri

/**
 * Plays the original bundled VIX sounds or a user-imported replacement.
 * Imported files are persisted as content URIs; tests may bypass the master switch.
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
            val player = runCatching { MediaPlayer.create(context.applicationContext, Uri.parse(uri)) }.getOrNull()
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
        val resource = when (key) {
            LISTENING -> com.vegspro.vixassistant.R.raw.vix_wake
            THINKING -> com.vegspro.vixassistant.R.raw.vix_thinking
            REASONING -> com.vegspro.vixassistant.R.raw.vix_confirmation
            else -> com.vegspro.vixassistant.R.raw.vix_confirmation
        }
        runCatching {
            MediaPlayer.create(context.applicationContext, resource)?.apply {
                setVolume(0.82f, 0.82f)
                setOnCompletionListener { it.release() }
                setOnErrorListener { player, _, _ -> player.release(); true }
                start()
            }
        }
    }
}
