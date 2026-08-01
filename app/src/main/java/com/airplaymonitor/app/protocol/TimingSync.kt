package com.airplaymonitor.app.protocol

import timber.log.Timber
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * AirPlay timing: we open a local UDP port and periodically send NTP-style
 * probes to the client's timingPort (same as RPiPlay raop_ntp).
 */
class TimingSync {

    private var socket: DatagramSocket? = null
    private var thread: Thread? = null
    private val running = AtomicBoolean(false)
    private val localPort = AtomicInteger(0)

    fun start(clientHost: InetAddress, clientTimingPort: Int): Int {
        stop()
        socket = DatagramSocket(InetSocketAddress("0.0.0.0", 0)).apply {
            soTimeout = 500
            reuseAddress = true
        }
        localPort.set(socket!!.localPort)
        running.set(true)

        thread = Thread({
            val request = ByteArray(32)
            request[0] = 0x80.toByte()
            request[1] = 0xd2.toByte()
            request[2] = 0x00
            request[3] = 0x07
            val response = ByteArray(128)
            val remote = InetSocketAddress(clientHost, clientTimingPort)
            Timber.i("TimingSync local=${localPort.get()} → ${clientHost.hostAddress}:$clientTimingPort")

            while (running.get()) {
                try {
                    putNtpTimestamp(request, 24, System.nanoTime() / 1000)
                    socket?.send(DatagramPacket(request, request.size, remote))
                    val pkt = DatagramPacket(response, response.size)
                    try {
                        socket?.receive(pkt)
                        Timber.d("Timing response ${pkt.length} bytes")
                    } catch (_: Exception) {
                        // timeout is fine
                    }
                } catch (e: Exception) {
                    if (running.get()) Timber.w(e, "TimingSync error")
                }
                try {
                    Thread.sleep(3000)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }, "AirPlayTiming").also { it.isDaemon = true; it.start() }

        return localPort.get()
    }

    fun getPort(): Int = localPort.get()

    fun stop() {
        running.set(false)
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        socket = null
        thread?.interrupt()
        thread = null
    }

    private fun putNtpTimestamp(buf: ByteArray, offset: Int, micros: Long) {
        // Simplified: put microsecond-ish timestamp as 64-bit BE (good enough for session keep-alive)
        val bb = ByteBuffer.wrap(buf, offset, 8)
        bb.putLong(micros)
    }
}
