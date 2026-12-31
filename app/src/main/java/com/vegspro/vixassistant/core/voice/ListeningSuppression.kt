package com.vegspro.vixassistant.core.voice

import android.content.Context
import android.media.AudioManager

/**
 * Coordinates background wake listening with foreground app use and media playback.
 * Foreground package is supplied by VIX's enabled accessibility service.
 */
object ListeningSuppression {
    private const val PREFS = "vix_listening_guard"
    private const val KEY_FOREGROUND = "foreground_package"
    private const val KEY_BLOCKED = "blocked_packages"
    private val DEFAULT_BLOCKED_PACKAGES = setOf(
        "com.spotify.music",
        "com.google.android.youtube",
        "com.google.android.apps.youtube.music",
        "com.google.android.music",
        "com.netflix.mediaclient",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "tv.twitch.android.app"
    )

    fun updateForegroundPackage(context: Context, packageName: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_FOREGROUND, packageName.orEmpty()).apply()
    }

    fun setBlockedPackages(context: Context, packages: Set<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putStringSet(KEY_BLOCKED, packages).apply()
    }

    fun blockedPackages(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_BLOCKED, emptySet())?.toSet() ?: emptySet()

    fun isForegroundAppBlocked(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val foreground = prefs.getString(KEY_FOREGROUND, "").orEmpty()
        if (foreground.isBlank() || foreground == context.packageName) return false
        return foreground in DEFAULT_BLOCKED_PACKAGES ||
            prefs.getStringSet(KEY_BLOCKED, emptySet())?.contains(foreground) == true
    }

    /** Uses the public SDK API instead of hidden playback-configuration state. */
    fun isOtherAppPlayingAudio(context: Context): Boolean {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return runCatching { audio.isMusicActive }.getOrDefault(false)
    }

    fun shouldPause(context: Context): Boolean =
        isForegroundAppBlocked(context) || isOtherAppPlayingAudio(context)
}
