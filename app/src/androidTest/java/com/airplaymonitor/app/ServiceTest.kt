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

@RunWith(AndroidJUnit4::class)
class ServiceTest {

    @get:Rule
    val serviceRule = ServiceTestRule()

    @Test
    @Throws(TimeoutException::class)
    fun networkDiscoveryServiceStarts() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(context, NetworkDiscoveryService::class.java)
        serviceRule.bindService(intent)
    }
}
