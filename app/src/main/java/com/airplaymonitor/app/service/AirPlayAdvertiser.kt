package com.airplaymonitor.app.service

import android.content.Context
import android.net.wifi.WifiManager
import timber.log.Timber
import com.airplaymonitor.app.protocol.DeviceIdentity
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import javax.jmdns.JmDNS
import javax.jmdns.ServiceInfo

/**
 * Advertises this device as a legacy AirPlay / RAOP receiver (UxPlay-compatible TXT).
 * Full AirPlay 2 TXT would make modern macOS use an encrypted protocol we do not implement.
 */
class AirPlayAdvertiser(private val context: Context) {

    companion object {
        const val SERVICE_NAME = "AirPlay Monitor"
        const val PORT = 7000

        private const val AIRPLAY_TYPE_JMDNS = "_airplay._tcp.local."
        private const val RAOP_TYPE_JMDNS = "_raop._tcp.local."

        private const val DEVICE_ID = "2D:16:1B:AF:6F:02"
        private const val DEVICE_ID_PLAIN = "2D161BAF6F02"
        private const val PI = "2e388006-13ba-4041-9a67-25dd4a43d536"
        // Legacy feature bits used by UxPlay/RPiPlay (mirror + audio, not full AP2)
        private const val FEATURES = "0x5A7FFEE6"
        private const val SRCVERS = "220.68"
        private const val MODEL = "AppleTV3,2"
        private const val FLAGS = "0x4"
    }

    private var jmdns: JmDNS? = null
    private var airplayInfo: ServiceInfo? = null
    private var raopInfo: ServiceInfo? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private val running = AtomicBoolean(false)

    @Volatile
    var lastStatus: String = "Not started"
        private set

    @Volatile
    var localIp: String? = null
        private set

    fun start(): Boolean {
        if (!running.compareAndSet(false, true)) {
            Timber.w("Advertiser already running")
            return true
        }

        return try {
            acquireMulticastLock()
            val address = resolveWifiIpv4()
            if (address == null) {
                lastStatus = "No Wi‑Fi IPv4 address"
                Timber.e(lastStatus)
                running.set(false)
                return false
            }
            localIp = address.hostAddress
            Timber.i("Advertising AirPlay on ${address.hostAddress}:$PORT")

            startJmDNS(address)

            lastStatus = "Advertised as “$SERVICE_NAME” at ${address.hostAddress}:$PORT"
            Timber.i(lastStatus)
            true
        } catch (e: Exception) {
            lastStatus = "Advertise failed: ${e.message}"
            Timber.e(e, lastStatus)
            running.set(false)
            stopInternal()
            false
        }
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        stopInternal()
        lastStatus = "Stopped"
    }

    private fun stopInternal() {
        try {
            airplayInfo?.let { jmdns?.unregisterService(it) }
            raopInfo?.let { jmdns?.unregisterService(it) }
            jmdns?.unregisterAllServices()
            jmdns?.close()
        } catch (e: Exception) {
            Timber.w(e, "JmDNS stop error")
        }
        jmdns = null
        airplayInfo = null
        raopInfo = null
        releaseMulticastLock()
    }

    private fun startJmDNS(address: InetAddress) {
        DeviceIdentity.init(context)
        val pk = DeviceIdentity.publicKeyHex()
        jmdns = JmDNS.create(address, "AirPlayMonitor")

        // TXT aligned with UxPlay legacy mirror receiver (not full AirPlay 2)
        val airplayTxt = mapOf(
            "deviceid" to DEVICE_ID,
            "features" to FEATURES,
            "flags" to FLAGS,
            "model" to MODEL,
            "pk" to pk,
            "pi" to PI,
            "srcvers" to SRCVERS,
            "vv" to "2",
            "pw" to "false"
        )
        airplayInfo = ServiceInfo.create(
            AIRPLAY_TYPE_JMDNS,
            SERVICE_NAME,
            PORT,
            0,
            0,
            airplayTxt
        )
        jmdns?.registerService(airplayInfo)
        Timber.i("JmDNS registered $AIRPLAY_TYPE_JMDNS $SERVICE_NAME pk=${pk.take(16)}…")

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
            "sf" to FLAGS,
            "ft" to FEATURES,
            "pk" to pk,
            "vv" to "2"
        )
        val raopName = "$DEVICE_ID_PLAIN@$SERVICE_NAME"
        raopInfo = ServiceInfo.create(
            RAOP_TYPE_JMDNS,
            raopName,
            PORT,
            0,
            0,
            raopTxt
        )
        jmdns?.registerService(raopInfo)
        Timber.i("JmDNS registered $RAOP_TYPE_JMDNS $raopName")
    }

    private fun acquireMulticastLock() {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        multicastLock = wifi.createMulticastLock("AirPlayMonitorMdns").apply {
            setReferenceCounted(false)
            acquire()
        }
        Timber.i("Multicast lock acquired")
    }

    private fun releaseMulticastLock() {
        try {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        } catch (_: Exception) {
        }
        multicastLock = null
    }

    private fun resolveWifiIpv4(): InetAddress? {
        // Prefer wlan* interfaces first
        try {
            for (nif in Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nif.isUp || nif.isLoopback) continue
                val name = nif.name.lowercase()
                if (!name.contains("wlan") && !name.contains("wifi") && !name.startsWith("ap")) {
                    continue
                }
                for (addr in Collections.list(nif.inetAddresses)) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        Timber.i("Using interface ${nif.name} ${addr.hostAddress}")
                        return addr
                    }
                }
            }
        } catch (e: Exception) {
            Timber.w(e, "wlan scan failed")
        }

        // WifiManager fallback
        try {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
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
            Timber.w(e, "WifiManager IP failed")
        }

        // Any non-loopback IPv4
        try {
            for (nif in Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nif.isUp || nif.isLoopback) continue
                for (addr in Collections.list(nif.inetAddresses)) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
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
