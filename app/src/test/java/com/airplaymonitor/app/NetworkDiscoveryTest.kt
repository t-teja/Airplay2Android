package com.airplaymonitor.app

import org.junit.Test
import org.junit.Assert.*

/**
 * Basic unit tests for AirPlay Monitor functionality
 */
class NetworkDiscoveryTest {
    
    @Test
    fun testServiceTypeFormat() {
        val serviceType = "_airplay._tcp.local."
        assertTrue("Service type should end with .local.", serviceType.endsWith(".local."))
        assertTrue("Service type should contain _airplay", serviceType.contains("_airplay"))
        assertTrue("Service type should contain _tcp", serviceType.contains("_tcp"))
    }
    
    @Test
    fun testPortRange() {
        val airplayPort = 7000
        assertTrue("AirPlay port should be in valid range", airplayPort in 1024..65535)
    }
    
    @Test
    fun testDeviceIdFormat() {
        val deviceId = "58:55:CA:FF:EE:01"
        val parts = deviceId.split(":")
        assertEquals("Device ID should have 6 parts", 6, parts.size)
        parts.forEach { part ->
            assertEquals("Each part should be 2 characters", 2, part.length)
            assertTrue("Each part should be hex", part.matches(Regex("[0-9A-F]{2}")))
        }
    }
}
