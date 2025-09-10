package com.airplaymonitor.app

import android.app.Application
import timber.log.Timber

class AirPlayMonitorApplication : Application() {
    
    override fun onCreate() {
        super.onCreate()
        
        // Initialize logging
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
        
        Timber.d("AirPlay Monitor Application started")
    }
}
