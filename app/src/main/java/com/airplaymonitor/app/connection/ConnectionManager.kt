package com.airplaymonitor.app.connection

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresPermission
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicBoolean

class ConnectionManager(private val context: Context) {
    
    private val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    
    private val managerScope = CoroutineScope(Dispatchers.IO + Job())
    
    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState
    
    private val _networkInfo = MutableStateFlow<NetworkInfo?>(null)
    val networkInfo: StateFlow<NetworkInfo?> = _networkInfo
    
    private val isMonitoring = AtomicBoolean(false)
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    
    private var onConnectionLostCallback: (() -> Unit)? = null
    private var onConnectionRestoredCallback: (() -> Unit)? = null
    
    enum class ConnectionState {
        DISCONNECTED,
        CONNECTING,
        CONNECTED,
        ERROR,
        RECONNECTING
    }
    
    data class NetworkInfo(
        val ssid: String?,
        val ipAddress: String?,
        val signalStrength: Int,
        val isWifi: Boolean,
        val isMetered: Boolean
    )
    
    @androidx.annotation.RequiresPermission(android.Manifest.permission.ACCESS_NETWORK_STATE)
    fun startMonitoring() {
        if (isMonitoring.get()) {
            return
        }
        
        isMonitoring.set(true)
        
        // Register network callback
        val networkRequest = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        
        networkCallback = @androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.LOLLIPOP)
        object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                super.onAvailable(network)
                Timber.d("Network available: $network")
                updateNetworkInfo()
                
                if (_connectionState.value == ConnectionState.RECONNECTING) {
                    _connectionState.value = ConnectionState.CONNECTED
                    onConnectionRestoredCallback?.invoke()
                }
            }
            
            override fun onLost(network: Network) {
                super.onLost(network)
                Timber.w("Network lost: $network")
                _connectionState.value = ConnectionState.RECONNECTING
                onConnectionLostCallback?.invoke()
                
                // Start reconnection attempts
                startReconnectionAttempts()
            }
            
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                super.onCapabilitiesChanged(network, networkCapabilities)
                updateNetworkInfo()
            }
        }
        
        connectivityManager.registerNetworkCallback(networkRequest, networkCallback!!)
        
        // Initial network info update
        updateNetworkInfo()
        
        Timber.i("Connection monitoring started")
    }
    
    @androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.LOLLIPOP)
    fun stopMonitoring() {
        if (!isMonitoring.get()) {
            return
        }
        
        isMonitoring.set(false)
        
        networkCallback?.let { callback ->
            connectivityManager.unregisterNetworkCallback(callback)
        }
        networkCallback = null
        
        _connectionState.value = ConnectionState.DISCONNECTED
        _networkInfo.value = null
        
        Timber.i("Connection monitoring stopped")
    }
    
    private fun updateNetworkInfo() {
        managerScope.launch {
            try {
                val activeNetwork = connectivityManager.activeNetwork
                val networkCapabilities = connectivityManager.getNetworkCapabilities(activeNetwork)
                
                if (activeNetwork != null && networkCapabilities != null) {
                    val isWifi = networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    val isMetered = !networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                    
                    val wifiInfo = if (isWifi && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        // For Android 10+, use NetworkCapabilities to get WiFi info
                        null // We'll get SSID differently
                    } else if (isWifi) {
                        @Suppress("DEPRECATION")
                        wifiManager.connectionInfo
                    } else null
                    
                    val networkInfo = NetworkInfo(
                        ssid = wifiInfo?.ssid?.removeSurrounding("\""),
                        ipAddress = getIpAddress(),
                        signalStrength = wifiInfo?.rssi ?: 0,
                        isWifi = isWifi,
                        isMetered = isMetered
                    )
                    
                    _networkInfo.value = networkInfo
                    
                    if (_connectionState.value != ConnectionState.CONNECTED) {
                        _connectionState.value = ConnectionState.CONNECTED
                    }
                    
                    Timber.d("Network info updated: $networkInfo")
                    
                } else {
                    _networkInfo.value = null
                    _connectionState.value = ConnectionState.DISCONNECTED
                }
                
            } catch (e: Exception) {
                Timber.e(e, "Error updating network info")
                _connectionState.value = ConnectionState.ERROR
            }
        }
    }
    
    private fun startReconnectionAttempts() {
        managerScope.launch @androidx.annotation.RequiresPermission(android.Manifest.permission.ACCESS_NETWORK_STATE) {
            var attempts = 0
            val maxAttempts = 10
            val baseDelay = 2000L // 2 seconds
            
            while (attempts < maxAttempts && _connectionState.value == ConnectionState.RECONNECTING) {
                attempts++
                
                Timber.d("Reconnection attempt $attempts/$maxAttempts")
                
                // Check if network is available again
                val activeNetwork = connectivityManager.activeNetwork
                if (activeNetwork != null) {
                    updateNetworkInfo()
                    break
                }
                
                // Exponential backoff
                val delayTime = baseDelay * (1 shl (attempts - 1))
                delay(delayTime.coerceAtMost(30000L)) // Max 30 seconds
            }
            
            if (attempts >= maxAttempts && _connectionState.value == ConnectionState.RECONNECTING) {
                _connectionState.value = ConnectionState.ERROR
                Timber.e("Failed to reconnect after $maxAttempts attempts")
            }
        }
    }
    
    private fun getIpAddress(): String? {
        try {
            // Try modern approach first (works on all Android versions)
            val networkInterfaces = NetworkInterface.getNetworkInterfaces()
            for (networkInterface in networkInterfaces) {
                if (!networkInterface.isLoopback && networkInterface.isUp) {
                    val addresses = networkInterface.inetAddresses
                    for (address in addresses) {
                        if (!address.isLoopbackAddress && address.hostAddress?.contains(':') == false) {
                            return address.hostAddress
                        }
                    }
                }
            }

            // Fallback to deprecated WiFi API for older devices
            @Suppress("DEPRECATION")
            val wifiInfo = wifiManager.connectionInfo
            @Suppress("DEPRECATION")
            val ipInt = wifiInfo.ipAddress

            return if (ipInt != 0) {
                String.format(
                    "%d.%d.%d.%d",
                    ipInt and 0xff,
                    ipInt shr 8 and 0xff,
                    ipInt shr 16 and 0xff,
                    ipInt shr 24 and 0xff
                )
            } else {
                null
            }
        } catch (e: Exception) {
            Timber.e(e, "Error getting IP address")
            return null
        }
    }
    
    fun setConnectionCallbacks(
        onLost: (() -> Unit)? = null,
        onRestored: (() -> Unit)? = null
    ) {
        onConnectionLostCallback = onLost
        onConnectionRestoredCallback = onRestored
    }
    
    fun isConnected(): Boolean {
        return _connectionState.value == ConnectionState.CONNECTED
    }
    
    fun isWifiConnected(): Boolean {
        return _networkInfo.value?.isWifi == true && isConnected()
    }
}
