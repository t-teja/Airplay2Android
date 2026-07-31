package com.airplaymonitor.app.ui

import android.os.Bundle
import android.view.SurfaceHolder
import android.view.View
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.airplaymonitor.app.databinding.ActivityDisplayBinding
import com.airplaymonitor.app.video.VideoDecoder
import com.airplaymonitor.app.video.VideoFrameBus
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Fullscreen activity that renders the AirPlay mirror H.264 stream.
 */
class DisplayActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDisplayBinding
    private var videoDecoder: VideoDecoder? = null
    private var frameJob: Job? = null
    private var surfaceReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDisplayBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupFullscreen()
        setupSurface()
        setupControls()
        observeFrames()
    }

    private fun setupFullscreen() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
        supportActionBar?.hide()
    }

    private fun setupSurface() {
        binding.surfaceView.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                Timber.i("Display surface created")
                surfaceReady = true
                videoDecoder = VideoDecoder().also {
                    val (w, h) = VideoFrameBus.resolution.value
                    it.initialize(holder.surface, w, h)
                }
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                Timber.d("Surface changed ${width}x${height}")
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                surfaceReady = false
                videoDecoder?.stop()
                videoDecoder = null
            }
        })
    }

    private fun setupControls() {
        binding.controlsLayout.visibility = View.GONE
        binding.surfaceView.setOnClickListener {
            binding.controlsLayout.visibility =
                if (binding.controlsLayout.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        binding.btnClose.setOnClickListener { finish() }
        binding.btnToggleFullscreen.setOnClickListener {
            binding.controlsLayout.visibility = View.GONE
        }
    }

    private fun observeFrames() {
        frameJob = lifecycleScope.launch {
            VideoFrameBus.frames.collectLatest { frame ->
                if (!surfaceReady) return@collectLatest
                if (frame.width > 0 && frame.height > 0) {
                    videoDecoder?.updateSize(frame.width, frame.height)
                }
                videoDecoder?.decodeFrame(frame.data, frame.isConfig, frame.ptsUs)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        frameJob?.cancel()
        videoDecoder?.stop()
        videoDecoder = null
    }
}
