package com.airplaymonitor.app

import android.app.Application
import timber.log.Timber

class AirPlayMonitorApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
    }
}
