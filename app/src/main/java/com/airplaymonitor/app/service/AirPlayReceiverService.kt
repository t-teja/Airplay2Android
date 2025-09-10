package com.airplaymonitor.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.airplaymonitor.app.R
import com.airplaymonitor.app.connection.ConnectionManager
import com.airplaymonitor.app.performance.BufferManager
import com.airplaymonitor.app.performance.PerformanceMonitor
import com.airplaymonitor.app.protocol.RTSPServer
import com.airplaymonitor.app.protocol.AirPlayHTTPServer
import com.airplaymonitor.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import timber.log.Timber

class AirPlayReceiverService : Service() {

    private var rtspServer: RTSPServer? = null
    private var httpServer: AirPlayHTTPServer? = null
    private val serviceScope = CoroutineScope(Dispatchers.IO + Job())

    private var connectionManager: ConnectionManager? = null
    private var performanceMonitor: PerformanceMonitor? = null
    private var bufferManager: BufferManager? = null

    private var onVideoDataCallback: ((ByteArray) -> Unit)? = null
    private var isConnected = false
    private var currentPairingPin: String? = null
    
    companion object {
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "airplay_service_channel"
        private const val HTTP_PORT = 7100  // AirPlay HTTP server (changed from 7000 to avoid conflicts)
        private const val RTSP_PORT = 7101  // RTSP server (changed from 7001)
    }
    
    override fun onCreate() {
        super.onCreate()
        Timber.d("AirPlayReceiverService created")

        createNotificationChannel()
        initializeManagers()
        setupServers()
    }
    
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Timber.d("🚀 AirPlayReceiverService started")

        startForeground(NOTIFICATION_ID, createNotification())

        // Start servers directly (no longer async)
        try {
            startServers()
            Timber.i("✅ All servers started successfully in onStartCommand")
        } catch (e: Exception) {
            Timber.e(e, "❌ Failed to start servers in onStartCommand")
        }

        return START_STICKY
    }
    
    override fun onDestroy() {
        super.onDestroy()
        Timber.d("🛑 AirPlayReceiverService destroyed")

        try {
            stopServers()
            connectionManager?.stopMonitoring()
            performanceMonitor?.stopMonitoring()
            bufferManager?.stopProcessing()
            Timber.i("✅ Service cleanup completed")
        } catch (e: Exception) {
            Timber.e(e, "❌ Error during service cleanup")
        }

        serviceScope.cancel()
    }
    
    override fun onBind(intent: Intent?): IBinder? = null
    
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_description)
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
        
        val statusText = if (isConnected) {
            "Connected - Receiving AirPlay stream"
        } else {
            getString(R.string.service_running_text)
        }
        
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.service_running_title))
            .setContentText(statusText)
            .setSmallIcon(R.drawable.ic_airplay_notification)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }
    
    private fun setupServers() {
        // Setup HTTP server for AirPlay initial connection
        httpServer = AirPlayHTTPServer()

        // Setup RTSP server for video streaming
        rtspServer = RTSPServer(RTSP_PORT).apply {
            setConnectionCallback { connected ->
                isConnected = connected
                updateNotification()

                if (connected) {
                    Timber.i("AirPlay client connected")
                    // Start extended display service
                    startExtendedDisplayService()
                } else {
                    Timber.i("AirPlay client disconnected")
                    // Stop extended display service
                    stopExtendedDisplayService()
                }
            }

            setVideoStreamCallback { videoData ->
                Timber.d("Received video data: ${videoData.size} bytes")
                onVideoDataCallback?.invoke(videoData)
            }
        }
    }
    
    private fun startServers() {
        try {
            Timber.i("🚀 Starting AirPlay servers...")

            // Start HTTP server first
            Timber.d("Starting HTTP server...")
            httpServer?.start()
            Timber.i("✅ AirPlay HTTP server started on port $HTTP_PORT")

            // Start RTSP server
            Timber.d("Starting RTSP server...")
            rtspServer?.start()
            Timber.i("✅ RTSP server started on port $RTSP_PORT")

            Timber.i("🎉 All AirPlay servers started successfully!")

        } catch (e: Exception) {
            Timber.e(e, "❌ Failed to start AirPlay servers")
            Timber.e("Error details: ${e.message}")
        }
    }

    private fun stopServers() {
        try {
            httpServer?.stop()
            httpServer = null
            Timber.i("HTTP server stopped")

            rtspServer?.stop()
            rtspServer = null
            Timber.i("RTSP server stopped")
        } catch (e: Exception) {
            Timber.e(e, "Error stopping AirPlay servers")
        }
    }
    
    private fun startExtendedDisplayService() {
        val intent = Intent(this, ExtendedDisplayService::class.java)
        startForegroundService(intent)
    }
    
    private fun stopExtendedDisplayService() {
        val intent = Intent(this, ExtendedDisplayService::class.java)
        stopService(intent)
    }
    
    private fun updateNotification() {
        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.notify(NOTIFICATION_ID, createNotification())
    }
    
    private fun initializeManagers() {
        // Initialize connection manager
        connectionManager = ConnectionManager(this).apply {
            setConnectionCallbacks(
                onLost = {
                    Timber.w("Network connection lost")
                    // Handle connection loss
                },
                onRestored = {
                    Timber.i("Network connection restored")
                    // Handle connection restoration
                }
            )
            startMonitoring()
        }

        // Initialize performance monitor
        performanceMonitor = PerformanceMonitor(this).apply {
            startMonitoring()
        }

        // Initialize buffer manager
        bufferManager = BufferManager().apply {
            setOnFrameAvailableCallback { frame ->
                // Process buffered frame
                onVideoDataCallback?.invoke(frame.data)
                performanceMonitor?.recordFrame()
            }
            startProcessing()
        }
    }

    fun setVideoDataCallback(callback: (ByteArray) -> Unit) {
        onVideoDataCallback = callback
    }
}
