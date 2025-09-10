package com.airplaymonitor.app

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.ServiceTestRule
import com.airplaymonitor.app.service.NetworkDiscoveryService
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeoutException

/**
 * Instrumented test for AirPlay services
 */
@RunWith(AndroidJUnit4::class)
class ServiceTest {
    
    @get:Rule
    val serviceRule = ServiceTestRule()
    
    @Test
    @Throws(TimeoutException::class)
    fun testNetworkDiscoveryServiceBinding() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val serviceIntent = Intent(context, NetworkDiscoveryService::class.java)
        
        // Test that service can be started
        val binder = serviceRule.bindService(serviceIntent)
        // Service should bind successfully (binder will be null for this service type, but no exception should be thrown)
    }
}
