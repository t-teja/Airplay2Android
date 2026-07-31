package com.airplaymonitor.app.viewmodel

import android.content.Context
import android.net.wifi.WifiManager
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import timber.log.Timber

class MainViewModel : ViewModel() {

    private val _serviceStatus = MutableLiveData(false)
    val serviceStatus: LiveData<Boolean> = _serviceStatus

    private val _connectionInfo = MutableLiveData("Not connected")
    val connectionInfo: LiveData<String> = _connectionInfo

    private val _deviceName = MutableLiveData("AirPlay Monitor")
    val deviceName: LiveData<String> = _deviceName

    fun initializeServices(context: Context) {
        val ip = getDeviceIpAddress(context)
        updateConnectionInfo(
            "Ready\nDevice IP: $ip\nAirPlay port: 7000\nTap Start or wait for auto-start"
        )
    }

    fun setServiceRunning(isRunning: Boolean) {
        _serviceStatus.value = isRunning
    }

    fun updateConnectionInfo(info: String) {
        _connectionInfo.value = info
        Timber.d("Status: $info")
    }

    fun setDeviceName(name: String) {
        _deviceName.value = name
    }

    private fun getDeviceIpAddress(context: Context): String {
        return try {
            val wifiManager =
                context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val ipInt = wifiManager.connectionInfo.ipAddress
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
            Timber.e(e, "IP lookup failed")
            "Unknown"
        }
    }
}
