package com.airplaymonitor.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import timber.log.Timber
import java.net.InetAddress
import java.net.NetworkInterface
import javax.jmdns.JmDNS
import javax.jmdns.ServiceInfo

class NetworkDiscoveryService : Service() {

    private var jmdns: JmDNS? = null
    private var serviceInfo: ServiceInfo? = null
    private var wifiManager: WifiManager? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    
    private val serviceScope = CoroutineScope(Dispatchers.IO + Job())
    
    companion object {
        private const val SERVICE_TYPE = "_airplay._tcp.local."
        private const val SERVICE_NAME = "AirPlay Monitor"
        private const val AIRPLAY_PORT = 7100  // HTTP port for AirPlay discovery (changed from 7000)

        // AirPlay service properties that Mac expects for discovery
        private fun createServiceProperties(): Map<String, ByteArray> {
            return mapOf(
                "deviceid" to "58:55:CA:FF:EE:01".toByteArray(),
                "features" to "0x5A7FFFF7,0x1E".toByteArray(),
                "flags" to "0x244".toByteArray(),
                "model" to "AndroidAirPlay1,1".toByteArray(),
                "pi" to "b08f5a79-db29-4384-b456-a4784d9e6055".toByteArray(),
                "pk" to "99d0c7c8a9c5b2b3f2b3c7c8a9c5b2b3f2b3c7c8a9c5b2b3f2b3c7c8a9c5b2b3".toByteArray(),
                "srcvers" to "220.68".toByteArray(),
                "vv" to "2".toByteArray()
            )
        }
    }
    
    override fun onCreate() {
        super.onCreate()
        Timber.d("NetworkDiscoveryService created")

        wifiManager = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
        multicastLock = wifiManager?.createMulticastLock("AirPlayDiscovery")
    }
    
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Timber.d("NetworkDiscoveryService started")
        
        serviceScope.launch {
            startDiscovery()
        }
        
        return START_STICKY
    }
    
    override fun onDestroy() {
        super.onDestroy()
        Timber.d("NetworkDiscoveryService destroyed")
        
        serviceScope.launch {
            stopDiscovery()
        }
    }
    
    override fun onBind(intent: Intent?): IBinder? = null
    
    private suspend fun startDiscovery() {
        try {
            // Acquire multicast lock
            multicastLock?.acquire()

            // Get local IP address
            val localAddress = getLocalIpAddress()
            if (localAddress == null) {
                Timber.e("Could not determine local IP address")
                return
            }

            Timber.d("Starting AirPlay mDNS discovery on IP: ${localAddress.hostAddress}")

            // Create JmDNS instance
            jmdns = JmDNS.create(localAddress, "AirPlayMonitor")

            // Create service info with proper AirPlay properties
            serviceInfo = ServiceInfo.create(
                SERVICE_TYPE,
                SERVICE_NAME,
                AIRPLAY_PORT,
                0, // weight
                0, // priority
                createServiceProperties()
            )

            // Register the service
            jmdns?.registerService(serviceInfo)

            Timber.i("✅ AirPlay service registered successfully!")
            Timber.i("Service: $SERVICE_NAME")
            Timber.i("Type: $SERVICE_TYPE")
            Timber.i("Port: $AIRPLAY_PORT")
            Timber.i("IP: ${localAddress.hostAddress}")
            Timber.i("🔍 Your Mac should now see 'AirPlay Monitor' in the AirPlay menu")

        } catch (e: Exception) {
            Timber.e(e, "❌ Failed to start network discovery")
        }
    }
    
    private suspend fun stopDiscovery() {
        try {
            // Unregister service
            serviceInfo?.let { info ->
                jmdns?.unregisterService(info)
                Timber.d("AirPlay service unregistered")
            }

            // Close JmDNS
            jmdns?.close()
            jmdns = null
            serviceInfo = null

            // Release multicast lock
            multicastLock?.release()

            Timber.i("Network discovery stopped")

        } catch (e: Exception) {
            Timber.e(e, "Error stopping network discovery")
        }
    }
    
    private fun getLocalIpAddress(): InetAddress? {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val networkInterface = interfaces.nextElement()
                
                // Skip loopback and inactive interfaces
                if (networkInterface.isLoopback || !networkInterface.isUp) {
                    continue
                }
                
                val addresses = networkInterface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    
                    // Look for IPv4 address that's not loopback
                    if (!address.isLoopbackAddress && 
                        !address.isLinkLocalAddress && 
                        address.hostAddress?.contains(':') == false) {
                        
                        Timber.d("Found local IP: ${address.hostAddress}")
                        return address
                    }
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "Error getting local IP address")
        }
        
        return null
    }
}
