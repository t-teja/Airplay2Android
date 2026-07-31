package com.airplaymonitor.app.video

import android.content.Context
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import timber.log.Timber

/**
 * Thin SurfaceView wrapper around [VideoDecoder] for overlay use.
 */
class VideoRenderer(private val context: Context) {

    private var surfaceView: SurfaceView? = null
    private var surface: Surface? = null
    private var videoDecoder: VideoDecoder? = null
    private var isInitialized = false
    private var onSurfaceReadyCallback: ((Surface) -> Unit)? = null

    fun initializeWithSurfaceView(surfaceView: SurfaceView) {
        this.surfaceView = surfaceView
        surfaceView.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                surface = holder.surface
                initializeDecoder(1920, 1080)
                Timber.d("SurfaceView created")
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                reinitializeDecoder(width, height)
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                cleanup()
            }
        })
    }

    private fun initializeDecoder(width: Int, height: Int) {
        val currentSurface = surface ?: return
        if (isInitialized) return
        try {
            videoDecoder = VideoDecoder().apply {
                initialize(currentSurface, width, height)
            }
            isInitialized = true
            onSurfaceReadyCallback?.invoke(currentSurface)
        } catch (e: Exception) {
            Timber.e(e, "Failed to init video renderer")
        }
    }

    private fun reinitializeDecoder(width: Int, height: Int) {
        cleanup()
        surface = surfaceView?.holder?.surface
        initializeDecoder(width.coerceAtLeast(1), height.coerceAtLeast(1))
    }

    fun renderFrame(frameData: ByteArray, isConfig: Boolean = false) {
        if (!isInitialized) return
        videoDecoder?.decodeFrame(frameData, isConfig)
    }

    fun cleanup() {
        isInitialized = false
        videoDecoder?.stop()
        videoDecoder = null
        surface = null
    }

    fun setOnSurfaceReadyCallback(callback: (Surface) -> Unit) {
        onSurfaceReadyCallback = callback
    }

    fun isReady(): Boolean = isInitialized && surface != null
}
