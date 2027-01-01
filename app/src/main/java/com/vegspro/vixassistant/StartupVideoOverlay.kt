package com.vegspro.vixassistant

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.view.animation.LinearInterpolator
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
 * Startup video rendered by TextureView so it stays in the Compose view hierarchy.
 * VideoView uses SurfaceView, whose separate surface can be layered behind Compose
 * on some Android/OEM builds and make the splash appear as a blank screen.
 */
@Composable
fun StartupVideoOverlay(onFinished: () -> Unit) {
    val context = LocalContext.current
    val finished = remember { AtomicBoolean(false) }
    val started = remember { AtomicBoolean(false) }
    val latestOnFinished = rememberUpdatedState(onFinished)
    val player = remember { MediaPlayer() }
    val surfaceHolder = remember { arrayOfNulls<Surface>(1) }

    fun finishOnce() {
        if (finished.compareAndSet(false, true)) {
            latestOnFinished.value.invoke()
        }
    }

    LaunchedEffect(Unit) {
        delay(12_000L)
        finishOnce()
    }

    DisposableEffect(player) {
        onDispose {
            runCatching { player.setOnPreparedListener(null) }
            runCatching { player.setOnCompletionListener(null) }
            runCatching { player.setOnErrorListener(null) }
            runCatching { player.stop() }
            runCatching { player.reset() }
            runCatching { player.release() }
            surfaceHolder[0]?.release()
            surfaceHolder[0] = null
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
                TextureView(viewContext).apply {
                    isOpaque = true
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                            surfaceTexture: SurfaceTexture,
                            width: Int,
                            height: Int
                        ) {
                            if (!started.compareAndSet(false, true)) return
                            val outputSurface = Surface(surfaceTexture)
                            surfaceHolder[0] = outputSurface

                            runCatching {
                                player.setDataSource(
                                    viewContext,
                                    Uri.parse("android.resource://${viewContext.packageName}/${R.raw.vix_kitten_intro}")
                                )
                                player.setSurface(outputSurface)
                                player.isLooping = false
                                player.setVolume(0f, 0f)
                                player.setOnPreparedListener { preparedPlayer ->
                                    if (finished.get()) return@setOnPreparedListener
                                    val exitDelay = (preparedPlayer.duration.toLong() - EXIT_DURATION_MS)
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
                                    preparedPlayer.start()
                                }
                                player.setOnCompletionListener { finishOnce() }
                                player.setOnErrorListener { _, what, extra ->
                                    Log.e(TAG, "Startup video playback failed: what=$what extra=$extra")
                                    finishOnce()
                                    true
                                }
                                player.prepareAsync()
                            }.onFailure { error ->
                                Log.e(TAG, "Could not prepare startup video", error)
                                finishOnce()
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(
                            surface: SurfaceTexture,
                            width: Int,
                            height: Int
                        ) = Unit

                        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true

                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                    }
                }
            }
        )
    }
}

private const val TAG = "VIX-StartupVideo"
private const val EXIT_DURATION_MS = 430L
