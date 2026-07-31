package com.airplaymonitor.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.IBinder
import timber.log.Timber

class SimpleNetworkDiscoveryService : Service() {

    private var nsdManager: NsdManager? = null
    private var serviceInfo: NsdServiceInfo? = null
    private var isRegistered = false

    companion object {
        private const val SERVICE_TYPE = "_airplay._tcp"
        private const val SERVICE_NAME = "AirPlay Monitor"
        private const val AIRPLAY_PORT = 7000  // CRITICAL: Working app uses 7000!
    }

    override fun onCreate() {
        super.onCreate()
        Timber.i("🔄 SimpleNetworkDiscoveryService created")
        nsdManager = getSystemService(Context.NSD_SERVICE) as NsdManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Timber.i("🚀 SimpleNetworkDiscoveryService started")
        startDiscovery()
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        Timber.i("🛑 SimpleNetworkDiscoveryService destroyed")
        stopDiscovery()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startDiscovery() {
        try {
            Timber.i("🔄 Starting simple mDNS discovery...")

            serviceInfo = NsdServiceInfo().apply {
                serviceName = SERVICE_NAME
                serviceType = SERVICE_TYPE
                port = AIRPLAY_PORT
                
                // Add basic TXT records
                setAttribute("deviceid", "58:55:CA:FF:EE:01")
                setAttribute("features", "0x39f7")
                setAttribute("flags", "0x244")
                setAttribute("model", "AppleTV2,1")
                setAttribute("protovers", "1.0")
                setAttribute("srcvers", "220.68")
                setAttribute("pw", "false")
            }

            val registrationListener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                    isRegistered = true
                    Timber.i("✅ AirPlay service registered successfully!")
                    Timber.i("📱 Service: ${serviceInfo.serviceName}")
                    Timber.i("🔗 Type: ${serviceInfo.serviceType}")
                    Timber.i("🔌 Port: ${serviceInfo.port}")
                    Timber.i("🔍 Your Mac should now see '${serviceInfo.serviceName}' in AirPlay menu")
                }

                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    isRegistered = false
                    Timber.e("❌ Service registration failed with error code: $errorCode")
                }

                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                    isRegistered = false
                    Timber.i("📤 Service unregistered: ${serviceInfo.serviceName}")
                }

                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    Timber.e("❌ Service unregistration failed with error code: $errorCode")
                }
            }

            nsdManager?.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, registrationListener)
            Timber.d("🔄 Registration request sent...")

        } catch (e: Exception) {
            Timber.e(e, "❌ Failed to start simple discovery")
        }
    }

    private fun stopDiscovery() {
        try {
            if (isRegistered && serviceInfo != null) {
                nsdManager?.unregisterService(object : NsdManager.RegistrationListener {
                    override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {}
                    override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                    override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                        Timber.i("✅ Service unregistered successfully")
                    }
                    override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        Timber.e("❌ Failed to unregister service: $errorCode")
                    }
                })
                isRegistered = false
            }
        } catch (e: Exception) {
            Timber.e(e, "Error stopping simple discovery")
        }
    }
}
