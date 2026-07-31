package com.airplaymonitor.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkDiscoveryTest {

    @Test
    fun serviceTypeFormat() {
        val serviceType = "_airplay._tcp.local."
        assertTrue(serviceType.endsWith(".local."))
        assertTrue(serviceType.contains("_airplay"))
        assertTrue(serviceType.contains("_tcp"))
    }

    @Test
    fun airplayPortInValidRange() {
        assertTrue(7000 in 1024..65535)
    }

    @Test
    fun deviceIdFormat() {
        val deviceId = "2D:16:1B:AF:6F:02"
        val parts = deviceId.split(":")
        assertEquals(6, parts.size)
        parts.forEach { part ->
            assertEquals(2, part.length)
            assertTrue(part.matches(Regex("[0-9A-F]{2}")))
        }
    }
}
