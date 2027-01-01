package com.vegspro.vixassistant

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.graphics.drawable.ColorDrawable
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator

/**
 * Native process-entry splash. Kept outside Compose so it is visible before MainActivity
 * performs its startup work and cannot be hidden behind the Compose view hierarchy.
 */
class StartupSplashActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var textureView: TextureView? = null
    private var player: MediaPlayer? = null
    private var videoSurface: Surface? = null
    private var handedOff = false

    private val hardTimeout = Runnable {
        Log.e(TAG, "Splash timed out before video completion")
        openMain()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        hideSystemUi()

        val texture = TextureView(this).apply {
            isOpaque = true
            setBackgroundColor(Color.BLACK)
        }
        textureView = texture
        setContentView(texture)
        handler.postDelayed(hardTimeout, HARD_TIMEOUT_MS)

        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                // Wait for the splash view to enter a visible frame before playback.
                texture.post {
                    texture.postOnAnimation {
                        if (!handedOff && texture.isAttachedToWindow && texture.width > 0 && texture.height > 0) {
                            startVideo(surfaceTexture, texture.width, texture.height)
                        }
                    }
                }
            }

            override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                player?.let { applyVideoTransform(width, height, it.videoWidth, it.videoHeight) }
            }

            override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                releasePlayer()
                return true
            }

            override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
        }
    }

    private fun startVideo(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
        if (player != null || handedOff) return
        val surface = Surface(surfaceTexture)
        videoSurface = surface
        val media = MediaPlayer()
        player = media

        try {
            resources.openRawResourceFd(R.raw.vix_kitten_intro).use { descriptor ->
                media.setDataSource(descriptor.fileDescriptor, descriptor.startOffset, descriptor.length)
            }
            media.setSurface(surface)
            media.setVolume(0f, 0f)
            media.isLooping = false
            media.setOnPreparedListener { prepared ->
                Log.i(TAG, "Video prepared: ${prepared.videoWidth}x${prepared.videoHeight}, ${prepared.duration}ms")
                textureView?.let { applyVideoTransform(it.width, it.height, prepared.videoWidth, prepared.videoHeight) }
                prepared.start()

                val exitDuration = EXIT_DURATION_MS
                val exitDelay = (prepared.duration.toLong() - exitDuration).coerceAtLeast(0L)
                handler.postDelayed({
                    val view = textureView ?: return@postDelayed
                    if (!handedOff && view.width > 0) {
                        view.animate()
                            .translationX(view.width.toFloat() * 1.18f)
                            .setDuration(exitDuration)
                            .setInterpolator(LinearInterpolator())
                            .start()
                    }
                }, exitDelay)
            }
            media.setOnCompletionListener {
                Log.i(TAG, "Video completed")
                openMain()
            }
            media.setOnErrorListener { _, what, extra ->
                Log.e(TAG, "Video playback error: what=$what extra=$extra")
                openMain()
                true
            }
            media.prepareAsync()
        } catch (error: Exception) {
            Log.e(TAG, "Unable to prepare bundled splash video", error)
            openMain()
        }
    }

    private fun applyVideoTransform(viewWidth: Int, viewHeight: Int, videoWidth: Int, videoHeight: Int) {
        if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) return
        // Center-crop while preserving the original video aspect ratio.
        val scale = maxOf(viewWidth.toFloat() / videoWidth, viewHeight.toFloat() / videoHeight)
        val drawnWidth = videoWidth * scale
        val drawnHeight = videoHeight * scale
        textureView?.setTransform(Matrix().apply {
            setScale(drawnWidth / viewWidth, drawnHeight / viewHeight)
            postTranslate((viewWidth - drawnWidth) / 2f, (viewHeight - drawnHeight) / 2f)
        })
    }

    private fun hideSystemUi() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )
    }

    private fun openMain() {
        if (handedOff) return
        handedOff = true
        handler.removeCallbacksAndMessages(null)
        startActivity(Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        })
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, R.anim.splash_exit_right)
    }

    private fun releasePlayer() {
        player?.let { media -> runCatching { media.setSurface(null); media.release() } }
        player = null
        videoSurface?.release()
        videoSurface = null
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        releasePlayer()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "VIX-StartupSplash"
        const val EXIT_DURATION_MS = 430L
        const val HARD_TIMEOUT_MS = 12_000L
    }
}
