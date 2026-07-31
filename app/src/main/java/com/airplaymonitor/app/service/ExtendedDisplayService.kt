package com.airplaymonitor.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.SurfaceView
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.airplaymonitor.app.R
import com.airplaymonitor.app.ui.MainActivity
import com.airplaymonitor.app.video.VideoRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import timber.log.Timber

class ExtendedDisplayService : Service() {
    
    private var windowManager: WindowManager? = null
    private var overlayView: SurfaceView? = null
    private var videoRenderer: VideoRenderer? = null
    
    private var virtualDisplay: VirtualDisplay? = null
    private var mediaProjection: MediaProjection? = null
    private var mediaProjectionManager: MediaProjectionManager? = null
    
    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    
    companion object {
        private const val NOTIFICATION_ID = 1002
        private const val CHANNEL_ID = "extended_display_channel"
        private const val VIRTUAL_DISPLAY_NAME = "AirPlay Extended Display"
        
        // Default display dimensions
        private const val DEFAULT_WIDTH = 1920
        private const val DEFAULT_HEIGHT = 1080
        private const val DEFAULT_DPI = 160
    }
    
    override fun onCreate() {
        super.onCreate()
        Timber.d("ExtendedDisplayService created")

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        mediaProjectionManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager

        createNotificationChannel()
        // Don't setup overlay window here - do it after startForeground() in onStartCommand
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Timber.d("ExtendedDisplayService onStartCommand called")

        try {
            // CRITICAL: Call startForeground() immediately to avoid crash
            Timber.d("Calling startForeground() immediately...")
            startForeground(NOTIFICATION_ID, createNotification())
            Timber.d("startForeground() completed successfully")

            // Setup overlay window in a separate thread to avoid blocking
            Thread {
                try {
                    Timber.d("Setting up overlay window in background thread...")
                    setupOverlayWindow()
                    Timber.d("Overlay window setup completed")
                } catch (e: Exception) {
                    Timber.e(e, "Failed to setup overlay window, but service will continue")
                }
            }.start()

        } catch (e: Exception) {
            Timber.e(e, "Critical error in onStartCommand")
            // Even if there's an error, try to call startForeground to prevent crash
            try {
                startForeground(NOTIFICATION_ID, createBasicNotification())
            } catch (e2: Exception) {
                Timber.e(e2, "Failed to start foreground service")
            }
        }

        return START_STICKY
    }
    
    override fun onDestroy() {
        super.onDestroy()
        Timber.d("ExtendedDisplayService destroyed")
        
        cleanup()
    }
    
    override fun onBind(intent: Intent?): IBinder? = null
    
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Extended Display Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Extended display functionality for AirPlay"
                setShowBadge(false)
            }
            
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }
    
    private fun createNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Extended Display Active")
            .setContentText("Android device acting as extended display")
            .setSmallIcon(R.drawable.ic_airplay_notification)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun createBasicNotification(): Notification {
        // Minimal notification for emergency fallback
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Extended Display")
            .setContentText("Service running")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .build()
    }
    
    private fun setupOverlayWindow() {
        try {
            // Create overlay surface view
            overlayView = SurfaceView(this).apply {
                setZOrderOnTop(true)
                holder.setFormat(PixelFormat.TRANSLUCENT)
            }
            
            // Setup window layout parameters
            val layoutParams = WindowManager.LayoutParams().apply {
                type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }
                
                flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                
                format = PixelFormat.TRANSLUCENT
                width = DEFAULT_WIDTH / 2  // Start with half size
                height = DEFAULT_HEIGHT / 2
                gravity = Gravity.TOP or Gravity.START
                x = 100
                y = 100
            }
            
            // Add overlay to window manager
            windowManager?.addView(overlayView, layoutParams)
            
            // Initialize video renderer
            videoRenderer = VideoRenderer(this).apply {
                overlayView?.let { surfaceView ->
                    initializeWithSurfaceView(surfaceView)
                }
                
                setOnSurfaceReadyCallback { surface ->
                    Timber.d("Extended display surface ready")
                    // Surface is ready for rendering
                }
            }
            
            Timber.i("Extended display overlay window created")
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to setup overlay window")
        }
    }
    
    fun renderVideoFrame(frameData: ByteArray) {
        videoRenderer?.renderFrame(frameData)
    }
    
    fun updateDisplaySize(width: Int, height: Int) {
        try {
            overlayView?.let { view ->
                val layoutParams = view.layoutParams as WindowManager.LayoutParams
                layoutParams.width = width / 2  // Scale down for overlay
                layoutParams.height = height / 2
                
                windowManager?.updateViewLayout(view, layoutParams)
                Timber.d("Updated display size to ${width}x${height}")
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to update display size")
        }
    }
    
    fun setFullscreen(fullscreen: Boolean) {
        try {
            overlayView?.let { view ->
                val layoutParams = view.layoutParams as WindowManager.LayoutParams
                
                if (fullscreen) {
                    layoutParams.width = WindowManager.LayoutParams.MATCH_PARENT
                    layoutParams.height = WindowManager.LayoutParams.MATCH_PARENT
                    layoutParams.x = 0
                    layoutParams.y = 0
                } else {
                    layoutParams.width = DEFAULT_WIDTH / 2
                    layoutParams.height = DEFAULT_HEIGHT / 2
                    layoutParams.x = 100
                    layoutParams.y = 100
                }
                
                windowManager?.updateViewLayout(view, layoutParams)
                Timber.d("Set fullscreen: $fullscreen")
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to set fullscreen mode")
        }
    }
    
    private fun cleanup() {
        try {
            // Clean up video renderer
            videoRenderer?.cleanup()
            videoRenderer = null
            
            // Remove overlay view
            overlayView?.let { view ->
                windowManager?.removeView(view)
            }
            overlayView = null
            
            // Clean up virtual display
            virtualDisplay?.release()
            virtualDisplay = null
            
            // Clean up media projection
            mediaProjection?.stop()
            mediaProjection = null
            
            Timber.d("Extended display service cleaned up")
            
        } catch (e: Exception) {
            Timber.e(e, "Error cleaning up extended display service")
        }
    }
}
