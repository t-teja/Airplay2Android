package com.airplaymonitor.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.airplaymonitor.app.R
import com.airplaymonitor.app.protocol.AirPlayServer
import com.airplaymonitor.app.ui.DisplayActivity
import com.airplaymonitor.app.ui.MainActivity
import com.airplaymonitor.app.video.VideoFrameBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Foreground service that hosts the AirPlay receiver and mDNS advertisement.
 */
class AirPlayReceiverService : Service() {

    private var airPlayServer: AirPlayServer? = null
    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private var wakeLock: PowerManager.WakeLock? = null
    private var isConnected = false
    private var isStreaming = false

    companion object {
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "airplay_service_channel"
        const val ACTION_STATUS = "com.airplaymonitor.app.STATUS"
        const val EXTRA_RUNNING = "running"
        const val EXTRA_CONNECTED = "connected"
        const val EXTRA_STREAMING = "streaming"
        const val EXTRA_MESSAGE = "message"
    }

    override fun onCreate() {
        super.onCreate()
        Timber.i("AirPlayReceiverService onCreate")
        createNotificationChannel()
        acquireWakeLock()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Timber.i("AirPlayReceiverService onStartCommand")

        val notification = createNotification("Starting AirPlay receiver…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        Thread {
            try {
                startAirPlay()
            } catch (e: Exception) {
                Timber.e(e, "Failed to start AirPlay")
                updateNotification("Failed to start: ${e.message}")
                broadcastStatus("Error: ${e.message}")
            }
        }.start()

        return START_STICKY
    }

    private fun startAirPlay() {
        if (airPlayServer?.isRunning() == true) {
            Timber.w("AirPlay already running")
            return
        }

        airPlayServer = AirPlayServer(
            port = AirPlayServer.DEFAULT_PORT,
            deviceName = "AirPlay Monitor"
        ).apply {
            setConnectionCallback { connected ->
                isConnected = connected
                val msg = if (connected) "Mac connected" else "Waiting for Mac…"
                updateNotification(msg)
                broadcastStatus(msg)
                Timber.i(msg)
            }
            setStreamingStartedCallback {
                isStreaming = true
                updateNotification("Receiving screen — open display")
                broadcastStatus("Streaming")
                // Launch fullscreen display activity
                val displayIntent = Intent(this@AirPlayReceiverService, DisplayActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                startActivity(displayIntent)
            }
            start()
        }

        // Start mDNS advertisement
        startService(Intent(this, NetworkDiscoveryService::class.java))

        updateNotification("Discoverable as “AirPlay Monitor” on port 7000")
        broadcastStatus("Running — select AirPlay Monitor on your Mac")
        Timber.i("AirPlay stack started")
    }

    override fun onDestroy() {
        super.onDestroy()
        Timber.i("AirPlayReceiverService onDestroy")
        try {
            airPlayServer?.stop()
            airPlayServer = null
            stopService(Intent(this, NetworkDiscoveryService::class.java))
            VideoFrameBus.stop()
        } catch (e: Exception) {
            Timber.e(e, "Cleanup error")
        }
        releaseWakeLock()
        broadcastStatus("Stopped", running = false)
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
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun createNotification(text: String): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("AirPlay Monitor")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_airplay_notification)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, createNotification(text))
    }

    private fun broadcastStatus(message: String, running: Boolean = true) {
        sendBroadcast(Intent(ACTION_STATUS).apply {
            setPackage(packageName)
            putExtra(EXTRA_RUNNING, running)
            putExtra(EXTRA_CONNECTED, isConnected)
            putExtra(EXTRA_STREAMING, isStreaming)
            putExtra(EXTRA_MESSAGE, message)
        })
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AirPlayMonitor:Receiver").apply {
            setReferenceCounted(false)
            acquire(6 * 60 * 60 * 1000L) // 6 hours max
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        wakeLock = null
    }
}
