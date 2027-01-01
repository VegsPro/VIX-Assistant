package com.vegspro.vixassistant

import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import android.view.animation.LinearInterpolator
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean

/**
 * In-app startup video overlay.
 *
 * It deliberately runs inside the already-working MainActivity instead of becoming
 * the launcher Activity. This keeps app startup on the stable path while displaying
 * the bundled animation above the Compose UI.
 */
@Composable
fun StartupVideoOverlay(onFinished: () -> Unit) {
    val context = LocalContext.current
    val finished = remember { AtomicBoolean(false) }
    val latestOnFinished = rememberUpdatedState(onFinished)
    val videoView = remember { arrayOfNulls<VideoView>(1) }

    fun finishOnce() {
        if (finished.compareAndSet(false, true)) {
            latestOnFinished.value.invoke()
        }
    }

    // Never leave a black overlay on screen if the decoder or resource fails.
    LaunchedEffect(Unit) {
        delay(12_000L)
        finishOnce()
    }

    DisposableEffect(Unit) {
        onDispose {
            videoView[0]?.let { view ->
                runCatching { view.stopPlayback() }
            }
            videoView[0] = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { viewContext ->
                VideoView(viewContext).apply {
                    videoView[0] = this
                    setBackgroundColor(android.graphics.Color.BLACK)
                    isClickable = true
                    isFocusable = true

                    setOnPreparedListener { player: MediaPlayer ->
                        player.setVolume(0f, 0f)
                        player.isLooping = false

                        val exitDelay = (player.duration.toLong() - EXIT_DURATION_MS)
                            .coerceAtLeast(0L)
                        postDelayed({
                            if (isAttachedToWindow && !finished.get() && width > 0) {
                                animate()
                                    .translationX(width * 1.18f)
                                    .setDuration(EXIT_DURATION_MS)
                                    .setInterpolator(LinearInterpolator())
                                    .start()
                            }
                        }, exitDelay)

                        start()
                    }

                    setOnCompletionListener {
                        finishOnce()
                    }

                    setOnErrorListener { _, what, extra ->
                        Log.e(TAG, "Startup video playback failed: what=$what extra=$extra")
                        finishOnce()
                        true
                    }

                    setVideoURI(
                        Uri.parse("android.resource://${viewContext.packageName}/${R.raw.vix_kitten_intro}")
                    )
                }
            }
        )
    }
}

private const val TAG = "VIX-StartupVideo"
private const val EXIT_DURATION_MS = 430L
