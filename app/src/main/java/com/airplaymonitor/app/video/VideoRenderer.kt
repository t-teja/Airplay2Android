package com.airplaymonitor.app.video

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import timber.log.Timber

class VideoRenderer(private val context: Context) {
    
    private var surfaceView: SurfaceView? = null
    private var textureView: TextureView? = null
    private var surface: Surface? = null
    
    private var videoDecoder: VideoDecoder? = null
    private var isInitialized = false
    
    private var onSurfaceReadyCallback: ((Surface) -> Unit)? = null
    
    fun initializeWithSurfaceView(surfaceView: SurfaceView) {
        this.surfaceView = surfaceView
        
        surfaceView.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                surface = holder.surface
                initializeDecoder()
                Timber.d("SurfaceView surface created")
            }
            
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                Timber.d("SurfaceView surface changed: ${width}x${height}")
                reinitializeDecoder(width, height)
            }
            
            override fun surfaceDestroyed(holder: SurfaceHolder) {
                Timber.d("SurfaceView surface destroyed")
                cleanup()
            }
        })
    }
    
    fun initializeWithTextureView(textureView: TextureView) {
        this.textureView = textureView
        
        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                surface = Surface(surfaceTexture)
                initializeDecoder()
                Timber.d("TextureView surface available: ${width}x${height}")
            }
            
            override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                Timber.d("TextureView surface size changed: ${width}x${height}")
                reinitializeDecoder(width, height)
            }
            
            override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                Timber.d("TextureView surface destroyed")
                cleanup()
                return true
            }
            
            override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) {
                // Frame updated
            }
        }
    }
    
    private fun initializeDecoder() {
        val currentSurface = surface ?: return
        
        if (isInitialized) {
            return
        }
        
        try {
            videoDecoder = VideoDecoder().apply {
                initialize(currentSurface)
                setOnFrameDecodedCallback {
                    // Frame decoded and rendered
                }
            }
            
            isInitialized = true
            onSurfaceReadyCallback?.invoke(currentSurface)
            
            Timber.i("Video renderer initialized")
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to initialize video renderer")
        }
    }
    
    private fun reinitializeDecoder(width: Int, height: Int) {
        cleanup()
        
        val currentSurface = surface ?: return
        
        try {
            videoDecoder = VideoDecoder().apply {
                initialize(currentSurface, width, height)
                setOnFrameDecodedCallback {
                    // Frame decoded and rendered
                }
            }
            
            isInitialized = true
            onSurfaceReadyCallback?.invoke(currentSurface)
            
            Timber.i("Video renderer reinitialized for ${width}x${height}")
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to reinitialize video renderer")
        }
    }
    
    fun renderFrame(frameData: ByteArray) {
        if (!isInitialized) {
            Timber.w("Video renderer not initialized")
            return
        }
        
        videoDecoder?.decodeFrame(frameData)
    }
    
    fun cleanup() {
        isInitialized = false
        
        videoDecoder?.stop()
        videoDecoder = null
        
        surface?.release()
        surface = null
        
        Timber.d("Video renderer cleaned up")
    }
    
    fun setOnSurfaceReadyCallback(callback: (Surface) -> Unit) {
        onSurfaceReadyCallback = callback
    }
    
    fun isReady(): Boolean = isInitialized && surface != null
}
