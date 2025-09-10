package com.airplaymonitor.app.viewmodel

import android.content.Context
import android.net.wifi.WifiManager
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import timber.log.Timber

class MainViewModel : ViewModel() {
    
    private val _serviceStatus = MutableLiveData<Boolean>(false)
    val serviceStatus: LiveData<Boolean> = _serviceStatus
    
    private val _connectionInfo = MutableLiveData<String>("Not connected")
    val connectionInfo: LiveData<String> = _connectionInfo
    
    private val _deviceName = MutableLiveData<String>("Android AirPlay Monitor")
    val deviceName: LiveData<String> = _deviceName
    
    fun initializeServices(context: Context) {
        Timber.d("Initializing AirPlay services")
        val ipAddress = getDeviceIpAddress(context)
        updateConnectionInfo("Services initialized\nDevice IP: $ipAddress\nHTTP Port: 7100 (AirPlay)\nRTSP Port: 7101 (Video)\nWaiting for connections...")
    }
    
    fun setServiceRunning(isRunning: Boolean) {
        _serviceStatus.value = isRunning
        if (isRunning) {
            updateConnectionInfo("AirPlay service started, discoverable on network")
        } else {
            updateConnectionInfo("AirPlay service stopped")
        }
    }
    
    fun updateConnectionInfo(info: String) {
        _connectionInfo.value = info
        Timber.d("Connection info updated: $info")
    }
    
    fun setDeviceName(name: String) {
        _deviceName.value = name
        Timber.d("Device name set to: $name")
    }

    private fun getDeviceIpAddress(context: Context): String {
        return try {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val wifiInfo = wifiManager.connectionInfo
            val ipInt = wifiInfo.ipAddress

            if (ipInt != 0) {
                String.format(
                    "%d.%d.%d.%d",
                    ipInt and 0xff,
                    ipInt shr 8 and 0xff,
                    ipInt shr 16 and 0xff,
                    ipInt shr 24 and 0xff
                )
            } else {
                "Unknown"
            }
        } catch (e: Exception) {
            Timber.e(e, "Error getting IP address")
            "Unknown"
        }
    }
}
