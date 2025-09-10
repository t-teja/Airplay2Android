package com.airplaymonitor.app.ui

import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import com.airplaymonitor.app.databinding.ActivityDisplayBinding
import com.airplaymonitor.app.video.VideoRenderer
import timber.log.Timber

class DisplayActivity : AppCompatActivity() {
    
    private lateinit var binding: ActivityDisplayBinding
    private var videoRenderer: VideoRenderer? = null
    private var isFullscreen = false
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        binding = ActivityDisplayBinding.inflate(layoutInflater)
        setContentView(binding.root)
        
        setupFullscreenMode()
        setupVideoRenderer()
        setupControls()
    }
    
    private fun setupFullscreenMode() {
        // Hide system UI for immersive experience
        window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        or View.SYSTEM_UI_FLAG_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                )
        
        // Keep screen on
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        
        supportActionBar?.hide()
    }
    
    private fun setupVideoRenderer() {
        videoRenderer = VideoRenderer(this).apply {
            initializeWithSurfaceView(binding.surfaceView)
            
            setOnSurfaceReadyCallback { surface ->
                Timber.d("Display surface ready for rendering")
            }
        }
    }
    
    private fun setupControls() {
        binding.apply {
            btnToggleFullscreen.setOnClickListener {
                toggleFullscreen()
            }
            
            btnClose.setOnClickListener {
                finish()
            }
            
            // Hide controls initially
            controlsLayout.visibility = View.GONE
            
            // Show controls on tap
            surfaceView.setOnClickListener {
                toggleControls()
            }
        }
    }
    
    private fun toggleFullscreen() {
        isFullscreen = !isFullscreen
        
        if (isFullscreen) {
            binding.controlsLayout.visibility = View.GONE
        } else {
            binding.controlsLayout.visibility = View.VISIBLE
        }
    }
    
    private fun toggleControls() {
        binding.controlsLayout.visibility = if (binding.controlsLayout.visibility == View.VISIBLE) {
            View.GONE
        } else {
            View.VISIBLE
        }
    }
    
    override fun onDestroy() {
        super.onDestroy()
        videoRenderer?.cleanup()
    }
    
    fun renderVideoFrame(frameData: ByteArray) {
        videoRenderer?.renderFrame(frameData)
    }
}
