package com.airplaymonitor.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.airplaymonitor.app.R
import com.airplaymonitor.app.protocol.AirPlayServer
import com.airplaymonitor.app.ui.DisplayActivity
import com.airplaymonitor.app.ui.MainActivity
import com.airplaymonitor.app.video.VideoFrameBus
import timber.log.Timber

class AirPlayReceiverService : Service() {

    private var airPlayServer: AirPlayServer? = null
    private var advertiser: AirPlayAdvertiser? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var isConnected = false
    private var isStreaming = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var reannounceRunnable: Runnable? = null

    companion object {
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "airplay_service_channel"
        private const val REANNOUNCE_MS = 60_000L

        const val ACTION_STATUS = "com.airplaymonitor.app.STATUS"
        const val EXTRA_RUNNING = "running"
        const val EXTRA_CONNECTED = "connected"
        const val EXTRA_STREAMING = "streaming"
        const val EXTRA_MESSAGE = "message"
        const val EXTRA_IP = "ip"
        const val EXTRA_DISCOVERY = "discovery"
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

        Thread({
            try {
                startAirPlay()
            } catch (e: Exception) {
                Timber.e(e, "Failed to start AirPlay")
                updateNotification("Failed: ${e.message}")
                broadcastStatus("Error: ${e.message}", discovery = e.message ?: "error")
            }
        }, "AirPlayStart").start()

        return START_STICKY
    }

    private fun startAirPlay() {
        if (airPlayServer?.isRunning() == true) {
            Timber.w("AirPlay already running")
            publishReadyStatus()
            return
        }

        com.airplaymonitor.app.protocol.DeviceIdentity.init(this)

        airPlayServer = AirPlayServer(
            port = AirPlayServer.DEFAULT_PORT,
            deviceName = AirPlayAdvertiser.SERVICE_NAME
        ).apply {
            setConnectionCallback { connected ->
                isConnected = connected
                val msg = if (connected) "Mac connected" else "Waiting for Mac…"
                updateNotification(msg)
                publishReadyStatus(msg)
            }
            setStreamingStartedCallback {
                isStreaming = true
                updateNotification("Receiving screen")
                publishReadyStatus("Streaming from Mac")
                startActivity(
                    Intent(this@AirPlayReceiverService, DisplayActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                )
            }
            start()
        }
        Timber.i("AirPlay server listening on ${AirPlayServer.DEFAULT_PORT}")

        // Advertise from this foreground service (not a separate background service)
        advertiser = AirPlayAdvertiser(this)
        val ok = advertiser?.start() == true
        if (!ok) {
            updateNotification("Server up, but discovery failed")
            broadcastStatus(
                "Server running, discovery failed — check Wi‑Fi",
                discovery = advertiser?.lastStatus ?: "failed",
                ip = advertiser?.localIp
            )
        } else {
            updateNotification("Discoverable as ${AirPlayAdvertiser.SERVICE_NAME}")
            publishReadyStatus("Discoverable as ${AirPlayAdvertiser.SERVICE_NAME}")
            scheduleReannounce()
        }
    }

    private fun scheduleReannounce() {
        reannounceRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable = object : Runnable {
            override fun run() {
                if (airPlayServer?.isRunning() != true) return
                try {
                    Timber.i("Re-announcing AirPlay mDNS")
                    advertiser?.stop()
                    advertiser = AirPlayAdvertiser(this@AirPlayReceiverService)
                    advertiser?.start()
                    publishReadyStatus()
                } catch (e: Exception) {
                    Timber.w(e, "Re-announce failed")
                }
                mainHandler.postDelayed(this, REANNOUNCE_MS)
            }
        }
        reannounceRunnable = runnable
        mainHandler.postDelayed(runnable, REANNOUNCE_MS)
    }

    private fun publishReadyStatus(message: String? = null) {
        val discovery = advertiser?.lastStatus ?: "n/a"
        val ip = advertiser?.localIp
        val msg = message
            ?: if (isConnected) "Mac connected"
            else "Waiting for Mac — look for “${AirPlayAdvertiser.SERVICE_NAME}”"
        broadcastStatus(msg, discovery = discovery, ip = ip)
    }

    override fun onDestroy() {
        super.onDestroy()
        Timber.i("AirPlayReceiverService onDestroy")
        reannounceRunnable?.let { mainHandler.removeCallbacks(it) }
        reannounceRunnable = null
        try {
            advertiser?.stop()
            advertiser = null
            airPlayServer?.stop()
            airPlayServer = null
            VideoFrameBus.stop()
        } catch (e: Exception) {
            Timber.e(e, "Cleanup error")
        }
        releaseWakeLock()
        broadcastStatus("Stopped", running = false, discovery = "stopped")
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
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, createNotification(text))
    }

    private fun broadcastStatus(
        message: String,
        running: Boolean = true,
        discovery: String = advertiser?.lastStatus ?: "",
        ip: String? = advertiser?.localIp
    ) {
        sendBroadcast(Intent(ACTION_STATUS).apply {
            setPackage(packageName)
            putExtra(EXTRA_RUNNING, running)
            putExtra(EXTRA_CONNECTED, isConnected)
            putExtra(EXTRA_STREAMING, isStreaming)
            putExtra(EXTRA_MESSAGE, message)
            putExtra(EXTRA_DISCOVERY, discovery)
            putExtra(EXTRA_IP, ip)
        })
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AirPlayMonitor:Receiver").apply {
            setReferenceCounted(false)
            acquire(6 * 60 * 60 * 1000L)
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
