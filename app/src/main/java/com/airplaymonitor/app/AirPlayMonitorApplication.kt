package com.airplaymonitor.app

import android.app.Application
import com.airplaymonitor.app.protocol.DeviceIdentity
import timber.log.Timber

class AirPlayMonitorApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Always log in this early stage so connection failures are diagnosable
        Timber.plant(Timber.DebugTree())
        DeviceIdentity.init(this)
        Timber.i("AirPlay Monitor started pk=${DeviceIdentity.publicKeyHex().take(16)}…")
    }
}
