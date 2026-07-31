package com.airplaymonitor.app.protocol

import com.airplaymonitor.app.video.VideoFrameBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.DataInputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * TCP server that accepts the AirPlay mirror video connection and parses
 * 128-byte framed H.264 payloads (payload type 0 = VCL, type 1 = SPS/PPS).
 */
class MirrorStreamServer(
    private val decryptor: MirrorAesDecryptor
) {
    private var serverSocket: ServerSocket? = null
    private val running = AtomicBoolean(false)
    private var acceptJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private val boundPort = AtomicInteger(0)

    private var lastWidth = 1920
    private var lastHeight = 1080

    fun start(): Int {
        if (running.get()) return boundPort.get()
        serverSocket = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress("0.0.0.0", 0))
        }
        boundPort.set(serverSocket!!.localPort)
        running.set(true)
        Timber.i("Mirror stream server listening on port ${boundPort.get()}")

        acceptJob = scope.launch {
            while (running.get()) {
                try {
                    val client = serverSocket?.accept() ?: break
                    Timber.i("Mirror client connected from ${client.remoteSocketAddress}")
                    launch { handleClient(client) }
                } catch (e: Exception) {
                    if (running.get()) Timber.e(e, "Mirror accept error")
                }
            }
        }
        return boundPort.get()
    }

    fun stop() {
        running.set(false)
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        acceptJob?.cancel()
        VideoFrameBus.stop()
        Timber.i("Mirror stream server stopped")
    }

    fun getPort(): Int = boundPort.get()

    private fun handleClient(socket: Socket) {
        try {
            socket.tcpNoDelay = true
            socket.keepAlive = true
            val input = DataInputStream(socket.getInputStream())
            val header = ByteArray(128)

            while (running.get() && !socket.isClosed) {
                // Read 128-byte header
                input.readFully(header)
                val payloadSize = readIntLE(header, 0)
                val payloadType = readShortLE(header, 4).toInt() and 0xFF
                // val payloadOption = readShortLE(header, 6)

                if (payloadSize <= 0 || payloadSize > 8 * 1024 * 1024) {
                    Timber.e("Invalid payload size: $payloadSize")
                    break
                }

                val payload = ByteArray(payloadSize)
                input.readFully(payload)

                when (payloadType) {
                    0 -> handleVideoPayload(header, payload)
                    1 -> handleCodecPayload(header, payload)
                    else -> Timber.d("Unknown mirror payload type=$payloadType size=$payloadSize")
                }
            }
        } catch (e: Exception) {
            Timber.w(e, "Mirror client disconnected")
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun handleVideoPayload(header: ByteArray, payload: ByteArray) {
        val pts = readLongLE(header, 8)
        val decrypted = if (decryptor.isReady()) decryptor.decrypt(payload) else payload

        // Convert length-prefixed NALs to Annex-B start codes
        val annexB = lengthPrefixedToAnnexB(decrypted)
        VideoFrameBus.publish(
            VideoFrameBus.Frame(
                data = annexB,
                isConfig = false,
                width = lastWidth,
                height = lastHeight,
                ptsUs = pts
            )
        )
    }

    private fun handleCodecPayload(header: ByteArray, payload: ByteArray) {
        // Dimensions from header floats (big-endian IEEE754 at fixed offsets)
        try {
            val widthSource = readFloatLE(header, 40)
            val heightSource = readFloatLE(header, 44)
            val width = readFloatLE(header, 56)
            val height = readFloatLE(header, 60)
            if (width > 1 && height > 1) {
                lastWidth = width.toInt()
                lastHeight = height.toInt()
            } else if (widthSource > 1 && heightSource > 1) {
                lastWidth = widthSource.toInt()
                lastHeight = heightSource.toInt()
            }
            Timber.i("Codec config: ${lastWidth}x${lastHeight}")
        } catch (e: Exception) {
            Timber.w(e, "Failed to parse dimensions from codec payload")
        }

        // SPS/PPS are unencrypted AVCDecoderConfigurationRecord-like structure
        if (payload.size < 11) return
        val spsSize = ((payload[6].toInt() and 0xFF) shl 8) or (payload[7].toInt() and 0xFF)
        if (spsSize <= 0 || 8 + spsSize >= payload.size) return
        val sps = payload.copyOfRange(8, 8 + spsSize)
        val ppsCountIndex = 8 + spsSize
        if (ppsCountIndex + 3 >= payload.size) return
        val ppsSize = ((payload[ppsCountIndex + 1].toInt() and 0xFF) shl 8) or
                (payload[ppsCountIndex + 2].toInt() and 0xFF)
        val ppsStart = ppsCountIndex + 3
        if (ppsSize <= 0 || ppsStart + ppsSize > payload.size) return
        val pps = payload.copyOfRange(ppsStart, ppsStart + ppsSize)

        val annexB = ByteArray(4 + sps.size + 4 + pps.size)
        annexB[0] = 0; annexB[1] = 0; annexB[2] = 0; annexB[3] = 1
        System.arraycopy(sps, 0, annexB, 4, sps.size)
        val o = 4 + sps.size
        annexB[o] = 0; annexB[o + 1] = 0; annexB[o + 2] = 0; annexB[o + 3] = 1
        System.arraycopy(pps, 0, annexB, o + 4, pps.size)

        VideoFrameBus.publish(
            VideoFrameBus.Frame(
                data = annexB,
                isConfig = true,
                width = lastWidth,
                height = lastHeight,
                ptsUs = 0
            )
        )
    }

    private fun lengthPrefixedToAnnexB(data: ByteArray): ByteArray {
        val out = data.copyOf()
        var offset = 0
        while (offset + 4 <= out.size) {
            val naluSize = ((out[offset].toInt() and 0xFF) shl 24) or
                    ((out[offset + 1].toInt() and 0xFF) shl 16) or
                    ((out[offset + 2].toInt() and 0xFF) shl 8) or
                    (out[offset + 3].toInt() and 0xFF)
            if (naluSize <= 0 || offset + 4 + naluSize > out.size) break
            out[offset] = 0
            out[offset + 1] = 0
            out[offset + 2] = 0
            out[offset + 3] = 1
            offset += 4 + naluSize
        }
        return out
    }

    private fun readIntLE(b: ByteArray, off: Int): Int =
        ByteBuffer.wrap(b, off, 4).order(ByteOrder.LITTLE_ENDIAN).int

    private fun readShortLE(b: ByteArray, off: Int): Short =
        ByteBuffer.wrap(b, off, 2).order(ByteOrder.LITTLE_ENDIAN).short

    private fun readLongLE(b: ByteArray, off: Int): Long =
        ByteBuffer.wrap(b, off, 8).order(ByteOrder.LITTLE_ENDIAN).long

    private fun readFloatLE(b: ByteArray, off: Int): Float =
        ByteBuffer.wrap(b, off, 4).order(ByteOrder.LITTLE_ENDIAN).float
}
