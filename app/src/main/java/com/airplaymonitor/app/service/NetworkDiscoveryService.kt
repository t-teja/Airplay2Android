package com.airplaymonitor.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber
import java.net.InetAddress
import java.net.NetworkInterface
import javax.jmdns.JmDNS
import javax.jmdns.ServiceInfo

/**
 * Advertises _airplay._tcp and _raop._tcp via JmDNS so macOS can discover this receiver.
 */
class NetworkDiscoveryService : Service() {

    private var jmdns: JmDNS? = null
    private var airplayInfo: ServiceInfo? = null
    private var raopInfo: ServiceInfo? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private val serviceScope = CoroutineScope(Dispatchers.IO + Job())

    companion object {
        private const val AIRPLAY_TYPE = "_airplay._tcp.local."
        private const val RAOP_TYPE = "_raop._tcp.local."
        private const val SERVICE_NAME = "AirPlay Monitor"
        private const val PORT = 7000
        private const val DEVICE_ID = "2D161BAF6F02" // no colons for RAOP name
        private const val DEVICE_ID_COLON = "2D:16:1B:AF:6F:02"
        private const val PK = "b07727d6f6cd6e08b58ede525ec3cdeaa252ad9f683feb212ef8a205246554e7"
        private const val PI = "2e388006-13ba-4041-9a67-25dd4a43d536"
        private const val FEATURES = "0x5A7FFFF7"
        private const val SRCVERS = "220.68"
        private const val MODEL = "AppleTV3,2"
    }

    override fun onCreate() {
        super.onCreate()
        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        multicastLock = wifi.createMulticastLock("AirPlayDiscovery").apply {
            setReferenceCounted(true)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        serviceScope.launch { startDiscovery() }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.launch { stopDiscovery() }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private suspend fun startDiscovery() {
        try {
            try {
                multicastLock?.acquire()
            } catch (e: Exception) {
                Timber.w(e, "Multicast lock failed")
            }

            val address = getLocalIpAddress() ?: run {
                Timber.e("No local IP for mDNS")
                return
            }
            Timber.i("mDNS binding to ${address.hostAddress}")

            jmdns = JmDNS.create(address, "AirPlayMonitor")
            delay(500)

            val airplayTxt = mapOf(
                "deviceid" to DEVICE_ID_COLON,
                "features" to FEATURES,
                "flags" to "0x4",
                "model" to MODEL,
                "pk" to PK,
                "pi" to PI,
                "srcvers" to SRCVERS,
                "vv" to "2",
                "pw" to "false"
            )

            airplayInfo = ServiceInfo.create(
                AIRPLAY_TYPE,
                SERVICE_NAME,
                PORT,
                0, 0,
                airplayTxt
            )
            jmdns?.registerService(airplayInfo)
            Timber.i("Registered $AIRPLAY_TYPE $SERVICE_NAME:$PORT")

            // RAOP (AirTunes) service — required by many clients for legacy mirror path
            val raopName = "$DEVICE_ID@$SERVICE_NAME"
            val raopTxt = mapOf(
                "txtvers" to "1",
                "ch" to "2",
                "cn" to "0,1,2,3",
                "da" to "true",
                "et" to "0,3,5",
                "md" to "0,1,2",
                "pw" to "false",
                "sv" to "false",
                "sr" to "44100",
                "ss" to "16",
                "tp" to "UDP",
                "vn" to "65537",
                "vs" to SRCVERS,
                "am" to MODEL,
                "sf" to "0x4",
                "ft" to FEATURES,
                "pk" to PK,
                "vv" to "2"
            )
            raopInfo = ServiceInfo.create(
                RAOP_TYPE,
                raopName,
                PORT,
                0, 0,
                raopTxt
            )
            jmdns?.registerService(raopInfo)
            Timber.i("Registered $RAOP_TYPE $raopName:$PORT")

            Timber.i("Mac should now list “$SERVICE_NAME” under Screen Mirroring")
        } catch (e: Exception) {
            Timber.e(e, "mDNS registration failed")
        }
    }

    private fun stopDiscovery() {
        try {
            airplayInfo?.let { jmdns?.unregisterService(it) }
            raopInfo?.let { jmdns?.unregisterService(it) }
            jmdns?.close()
        } catch (e: Exception) {
            Timber.w(e, "mDNS stop error")
        }
        jmdns = null
        airplayInfo = null
        raopInfo = null
        try {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        } catch (_: Exception) {
        }
    }

    private fun getLocalIpAddress(): InetAddress? {
        try {
            val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val ipInt = wifi.connectionInfo?.ipAddress ?: 0
            if (ipInt != 0) {
                val bytes = byteArrayOf(
                    (ipInt and 0xFF).toByte(),
                    (ipInt shr 8 and 0xFF).toByte(),
                    (ipInt shr 16 and 0xFF).toByte(),
                    (ipInt shr 24 and 0xFF).toByte()
                )
                return InetAddress.getByAddress(bytes)
            }
        } catch (e: Exception) {
            Timber.w(e, "WiFi IP failed")
        }

        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr.hostAddress?.contains(':') == false) {
                        return addr
                    }
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "Interface scan failed")
        }
        return null
    }
}
