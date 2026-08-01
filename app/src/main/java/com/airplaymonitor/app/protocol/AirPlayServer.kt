package com.airplaymonitor.app.protocol

import com.airplaymonitor.app.video.VideoFrameBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class AirPlayServer(
    private val port: Int = DEFAULT_PORT,
    private val deviceName: String = "AirPlay Monitor",
    private val deviceId: String = DEFAULT_DEVICE_ID
) {
    companion object {
        const val DEFAULT_PORT = 7000
        private const val DEFAULT_DEVICE_ID = "2D:16:1B:AF:6F:02"
        private const val SERVER_NAME = "AirTunes/220.68"
        private const val MODEL = "AppleTV3,2"
        private const val SRCVERS = "220.68"
        // Legacy feature mask (matches UxPlay TXT 0x5A7FFEE6)
        private const val FEATURES: Long = 0x5A7FFEE6L
        private const val FEATURES_HI: Long = 0x0L
        private const val PI = "2e388006-13ba-4041-9a67-25dd4a43d536"
    }

    private var serverSocket: ServerSocket? = null
    private val running = AtomicBoolean(false)
    private var serverJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO + Job())

    // Shared across connections on this receiver (same as RPiPlay global + session flow)
    private val fairPlay = FairPlaySession()
    private val pairing = PairingSession()
    private val decryptor = MirrorAesDecryptor()
    private var mirrorServer: MirrorStreamServer? = null
    private val timingSync = TimingSync()
    private var timingPort = 0

    private var onConnectionChanged: ((Boolean) -> Unit)? = null
    private var onStreamingStarted: (() -> Unit)? = null

    fun setConnectionCallback(cb: (Boolean) -> Unit) {
        onConnectionChanged = cb
    }

    fun setStreamingStartedCallback(cb: () -> Unit) {
        onStreamingStarted = cb
    }

    fun start() {
        if (running.get()) return

        FairPlayNative.isAvailable()

        serverSocket = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress("0.0.0.0", port))
        }
        running.set(true)
        Timber.i("AirPlay server listening on port $port")

        mirrorServer = MirrorStreamServer(decryptor).also { it.start() }

        serverJob = scope.launch {
            while (running.get()) {
                try {
                    val client = serverSocket?.accept() ?: break
                    launch { handleClient(client) }
                } catch (e: Exception) {
                    if (running.get()) Timber.e(e, "Accept failed")
                }
            }
        }
    }

    fun stop() {
        running.set(false)
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        mirrorServer?.stop()
        mirrorServer = null
        timingSync.stop()
        serverJob?.cancel()
        Timber.i("AirPlay server stopped")
    }

    fun isRunning(): Boolean = running.get()

    private fun handleClient(socket: Socket) {
        val clientHost = (socket.remoteSocketAddress as? InetSocketAddress)?.address
        try {
            socket.tcpNoDelay = true
            socket.keepAlive = true
            val input = BufferedInputStream(socket.getInputStream())
            val output = socket.getOutputStream()
            Timber.i("Client connected: ${socket.remoteSocketAddress}")
            onConnectionChanged?.invoke(true)

            while (running.get() && !socket.isClosed) {
                val request = readRequest(input) ?: break
                Timber.i(
                    "AirPlay ${request.method} ${request.uri} " +
                        "proto=${request.protocol} body=${request.body.size} " +
                        "cseq=${request.headers["cseq"]}"
                )
                handleRequest(request, output, clientHost)
            }
            Timber.i("Client closed: ${socket.remoteSocketAddress}")
        } catch (e: Exception) {
            Timber.w(e, "Client session ended: ${socket.remoteSocketAddress}")
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {
            }
            onConnectionChanged?.invoke(false)
        }
    }

    private data class Request(
        val method: String,
        val uri: String,
        val protocol: String,
        val headers: Map<String, String>,
        val body: ByteArray
    )

    private fun readRequest(input: InputStream): Request? {
        val first = readLine(input) ?: return null
        if (first.isEmpty()) return null
        val parts = first.split(" ", limit = 3)
        if (parts.size < 3) return null
        val method = parts[0]
        val uri = parts[1]
        val protocol = parts[2]

        val headers = LinkedHashMap<String, String>()
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val idx = line.indexOf(':')
            if (idx > 0) {
                val key = line.substring(0, idx).trim().lowercase(Locale.US)
                val value = line.substring(idx + 1).trim()
                headers[key] = value
            }
        }

        val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
        val body = if (contentLength > 0) {
            val buf = ByteArray(contentLength)
            var read = 0
            while (read < contentLength) {
                val n = input.read(buf, read, contentLength - read)
                if (n < 0) break
                read += n
            }
            buf
        } else {
            ByteArray(0)
        }

        return Request(method, uri, protocol, headers, body)
    }

    private fun readLine(input: InputStream): String? {
        val bos = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) {
                return if (bos.size() == 0) null else bos.toString(StandardCharsets.UTF_8.name())
            }
            if (b == '\n'.code) break
            if (b != '\r'.code) bos.write(b)
        }
        return bos.toString(StandardCharsets.UTF_8.name())
    }

    private fun handleRequest(
        request: Request,
        output: OutputStream,
        clientHost: java.net.InetAddress?
    ) {
        val path = request.uri.substringBefore('?').lowercase(Locale.US)
        val method = request.method.uppercase(Locale.US)
        val isRtsp = request.protocol.uppercase(Locale.US).startsWith("RTSP") ||
            request.headers.containsKey("cseq")
        val cseq = request.headers["cseq"] ?: "0"

        when {
            method == "GET" && (path == "/server-info" || path == "/info" || path.endsWith("/info")) ->
                sendServerInfo(output, isRtsp, cseq)

            method == "POST" && path.contains("fp-setup") ->
                handleFpSetup(request, output, isRtsp, cseq)

            method == "POST" && path.contains("pair-setup") ->
                handlePairSetup(request, output, isRtsp, cseq)

            method == "POST" && path.contains("pair-verify") ->
                handlePairVerify(request, output, isRtsp, cseq)

            method == "OPTIONS" ->
                sendOptions(output, isRtsp, cseq)

            method == "SETUP" || (method == "POST" && path.contains("setup") && !path.contains("pair") && !path.contains("fp")) ->
                handleSetup(request, output, isRtsp, cseq, clientHost)

            method == "RECORD" ->
                handleRecord(output, isRtsp, cseq)

            method == "TEARDOWN" || (method == "POST" && path.endsWith("/stop")) ->
                handleTeardown(output, isRtsp, cseq)

            method == "GET_PARAMETER" ->
                handleGetParameter(request, output, isRtsp, cseq)

            method == "SET_PARAMETER" ->
                handleSetParameter(request, output, isRtsp, cseq)

            method == "FLUSH" ->
                sendOk(output, isRtsp, cseq)

            method == "POST" && path.contains("feedback") ->
                sendOk(output, isRtsp, cseq)

            method == "GET" && path.contains("stream.xml") ->
                handleStreamXml(output)

            method == "POST" && path.contains("/stream") ->
                sendOk(output, isRtsp, cseq)

            method == "GET" && (path == "/" || path.isEmpty()) ->
                sendText(output, 200, "OK", "text/plain", "AirPlay Monitor")

            else -> {
                Timber.w("Unhandled $method $path — replying 200")
                sendOk(output, isRtsp, cseq)
            }
        }
    }

    private fun sendServerInfo(output: OutputStream, isRtsp: Boolean, cseq: String) {
        val pkBytes = DeviceIdentity.publicKeyBytes()
        // Full legacy /info body (RPiPlay-shaped). Missing "displays" causes Mac
        // screen-mirroring sessions to abort after the first SETUP.
        val audioFormat = { type: Long ->
            BinaryPlist.dictOf(
                "type" to BinaryPlist.Value.Integer(type),
                "audioInputFormats" to BinaryPlist.Value.Integer(67108860),
                "audioOutputFormats" to BinaryPlist.Value.Integer(67108860)
            )
        }
        val audioLatency = { type: Long ->
            BinaryPlist.dictOf(
                "outputLatencyMicros" to BinaryPlist.Value.Integer(0),
                "type" to BinaryPlist.Value.Integer(type),
                "audioType" to BinaryPlist.Value.Str("default"),
                "inputLatencyMicros" to BinaryPlist.Value.Integer(0)
            )
        }
        val display = BinaryPlist.dictOf(
            "uuid" to BinaryPlist.Value.Str("e0ff8a27-6738-3d56-8a16-cc53aacee925"),
            "widthPhysical" to BinaryPlist.Value.Integer(0),
            "heightPhysical" to BinaryPlist.Value.Integer(0),
            "width" to BinaryPlist.Value.Integer(1920),
            "height" to BinaryPlist.Value.Integer(1080),
            "widthPixels" to BinaryPlist.Value.Integer(1920),
            "heightPixels" to BinaryPlist.Value.Integer(1080),
            "rotation" to BinaryPlist.Value.Bool(false),
            "refreshRate" to BinaryPlist.Value.Real(1.0 / 60.0),
            "overscanned" to BinaryPlist.Value.Bool(false),
            "features" to BinaryPlist.Value.Integer(14)
        )
        val root = BinaryPlist.dictOf(
            "deviceID" to BinaryPlist.Value.Str(deviceId),
            "features" to BinaryPlist.Value.Integer((0x1EL shl 32) or 0x5A7FFFF7L),
            "statusFlags" to BinaryPlist.Value.Integer(68),
            "model" to BinaryPlist.Value.Str(MODEL),
            "sourceVersion" to BinaryPlist.Value.Str(SRCVERS),
            "keepAliveLowPower" to BinaryPlist.Value.Bool(true),
            "keepAliveSendStatsAsBody" to BinaryPlist.Value.Bool(true),
            "name" to BinaryPlist.Value.Str(deviceName),
            "vv" to BinaryPlist.Value.Integer(2),
            "pk" to BinaryPlist.Value.Data(pkBytes),
            "pi" to BinaryPlist.Value.Str(PI),
            "macAddress" to BinaryPlist.Value.Str(deviceId),
            "audioFormats" to BinaryPlist.Value.Arr(listOf(audioFormat(100), audioFormat(101))),
            "audioLatencies" to BinaryPlist.Value.Arr(listOf(audioLatency(100), audioLatency(101))),
            "displays" to BinaryPlist.Value.Arr(listOf(display))
        )
        val body = BinaryPlist.write(root)
        sendBytes(
            output, isRtsp, 200, "OK", cseq,
            "application/x-apple-binary-plist", body
        )
        Timber.i("Sent /info (${body.size} bytes) with displays")
    }

    private fun handleFpSetup(request: Request, output: OutputStream, isRtsp: Boolean, cseq: String) {
        val body = request.body
        Timber.i("fp-setup body size=${body.size}")
        val response = when {
            body.size == 16 -> fairPlay.setup(body)
            body.size >= 164 -> fairPlay.handshake(body)
            body.size > 16 && body.size < 164 -> fairPlay.setup(body)
            else -> {
                Timber.e("Unexpected fp-setup size ${body.size}")
                null
            }
        }
        if (response != null) {
            sendBytes(output, isRtsp, 200, "OK", cseq, "application/octet-stream", response)
        } else {
            sendOk(output, isRtsp, cseq)
        }
    }

    private fun handlePairSetup(request: Request, output: OutputStream, isRtsp: Boolean, cseq: String) {
        val response = pairing.handlePairSetup(request.body)
        sendBytes(output, isRtsp, 200, "OK", cseq, "application/octet-stream", response)
    }

    private fun handlePairVerify(request: Request, output: OutputStream, isRtsp: Boolean, cseq: String) {
        val response = pairing.handlePairVerify(request.body) ?: ByteArray(0)
        sendBytes(output, isRtsp, 200, "OK", cseq, "application/octet-stream", response)

        if (pairing.isFinished()) {
            decryptor.setEcdhSecret(pairing.getEcdhSecret())
        }
    }

    private fun handleSetup(
        request: Request,
        output: OutputStream,
        isRtsp: Boolean,
        cseq: String,
        clientHost: java.net.InetAddress?
    ) {
        val contentType = request.headers["content-type"] ?: ""
        if (!contentType.contains("plist") && request.body.isEmpty()) {
            val session = UUID.randomUUID().toString().take(8)
            val headers = mutableListOf(
                "Session: $session",
                "Transport: RTP/AVP/TCP;unicast;mode=record;server_port=${mirrorServer?.getPort() ?: 7100}"
            )
            sendWithExtraHeaders(output, isRtsp, 200, "OK", cseq, headers)
            return
        }

        val root = BinaryPlist.parse(request.body)
        val dict = BinaryPlist.asDict(root)
        Timber.i("SETUP keys=${dict.keys}")

        val eiv = BinaryPlist.asData(dict["eiv"])
        val ekey = BinaryPlist.asData(dict["ekey"])
        if (eiv != null && ekey != null) {
            Timber.i("SETUP ekey=${ekey.size} eiv=${eiv.size}")
            val aesKey = fairPlay.decryptEkey(ekey)
            if (aesKey != null) {
                decryptor.setAesKey(aesKey)
                Timber.i("FairPlay AES key ready")
            } else {
                Timber.e("Failed to decrypt ekey — video may not decode")
            }
            decryptor.setEcdhSecret(pairing.getEcdhSecret())
        }

        // First SETUP (session): return eventPort=control port, timingPort=local UDP NTP
        val clientTimingPort = BinaryPlist.asLong(dict["timingPort"])?.toInt() ?: 0
        if (clientHost != null && clientTimingPort > 0 && timingPort == 0) {
            timingPort = timingSync.start(clientHost, clientTimingPort)
            Timber.i("TimingSync started localPort=$timingPort clientTimingPort=$clientTimingPort")
        }
        if (timingPort == 0) {
            timingPort = timingSync.getPort().takeIf { it > 0 } ?: findFreePort()
        }

        val resMap = LinkedHashMap<String, BinaryPlist.Value>()
        // RPiPlay: eventPort is the main RTSP port, not a separate listener
        resMap["eventPort"] = BinaryPlist.Value.Integer(DEFAULT_PORT.toLong())
        resMap["timingPort"] = BinaryPlist.Value.Integer(timingPort.toLong())

        val streamsNode = dict["streams"]
        if (streamsNode != null) {
            val streams = BinaryPlist.asArray(streamsNode)
            val resStreams = ArrayList<BinaryPlist.Value>()
            for (stream in streams) {
                val sdict = BinaryPlist.asDict(stream)
                val type = BinaryPlist.asLong(sdict["type"]) ?: 0L
                Timber.i("SETUP stream type=$type")
                when (type) {
                    110L -> {
                        val streamId = BinaryPlist.asLong(sdict["streamConnectionID"]) ?: 0L
                        decryptor.initForStream(streamId)
                        if (mirrorServer?.getPort() == 0) {
                            mirrorServer?.start()
                        }
                        val dataPort = mirrorServer?.getPort() ?: 0
                        Timber.i("Mirror streamConnectionID=$streamId dataPort=$dataPort")
                        resStreams.add(
                            BinaryPlist.dictOf(
                                "type" to BinaryPlist.Value.Integer(110),
                                "dataPort" to BinaryPlist.Value.Integer(dataPort.toLong())
                            )
                        )
                        onStreamingStarted?.invoke()
                    }
                    96L -> {
                        val aport = findFreePort()
                        val cport = findFreePort()
                        resStreams.add(
                            BinaryPlist.dictOf(
                                "type" to BinaryPlist.Value.Integer(96),
                                "dataPort" to BinaryPlist.Value.Integer(aport.toLong()),
                                "controlPort" to BinaryPlist.Value.Integer(cport.toLong())
                            )
                        )
                    }
                    else -> {
                        Timber.w("Unknown stream type $type")
                    }
                }
            }
            if (resStreams.isNotEmpty()) {
                resMap["streams"] = BinaryPlist.Value.Arr(resStreams)
            }
        }

        val body = BinaryPlist.write(BinaryPlist.Value.Dict(resMap))
        sendBytes(
            output, isRtsp, 200, "OK", cseq,
            "application/x-apple-binary-plist", body
        )
        Timber.i(
            "SETUP response eventPort=$DEFAULT_PORT timingPort=$timingPort " +
                "hasStreams=${streamsNode != null} body=${body.size}"
        )
    }

    private fun handleGetParameter(
        request: Request,
        output: OutputStream,
        isRtsp: Boolean,
        cseq: String
    ) {
        val bodyText = request.body.toString(StandardCharsets.UTF_8)
        Timber.i("GET_PARAMETER body='$bodyText'")
        // RPiPlay: volume query must return a value or the client aborts
        val responseBody = when {
            bodyText.contains("volume") -> "volume: 0.0\r\n"
            else -> "volume: 0.0\r\n"
        }
        sendBytes(
            output, isRtsp, 200, "OK", cseq,
            "text/parameters",
            responseBody.toByteArray(StandardCharsets.US_ASCII)
        )
    }

    private fun handleSetParameter(
        request: Request,
        output: OutputStream,
        isRtsp: Boolean,
        cseq: String
    ) {
        val ct = request.headers["content-type"] ?: ""
        Timber.i("SET_PARAMETER ct=$ct body=${request.body.size}")
        sendOk(output, isRtsp, cseq)
    }

    private fun handleRecord(output: OutputStream, isRtsp: Boolean, cseq: String) {
        val extras = listOf(
            "Audio-Latency: 11025",
            "Audio-Jack-Status: connected; type=analog"
        )
        sendWithExtraHeaders(output, isRtsp, 200, "OK", cseq, extras)
        Timber.i("RECORD — mirroring active")
        onStreamingStarted?.invoke()
    }

    private fun handleTeardown(output: OutputStream, isRtsp: Boolean, cseq: String) {
        sendOk(output, isRtsp, cseq)
        VideoFrameBus.stop()
    }

    private fun handleStreamXml(output: OutputStream) {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0">
            <dict>
                <key>height</key><integer>1080</integer>
                <key>width</key><integer>1920</integer>
                <key>overscanned</key><false/>
                <key>refreshRate</key><real>0.016666666666666666</real>
                <key>version</key><string>$SRCVERS</string>
            </dict>
            </plist>
        """.trimIndent()
        sendText(output, 200, "OK", "text/x-apple-plist+xml", xml)
    }

    private fun sendOptions(output: OutputStream, isRtsp: Boolean, cseq: String) {
        val extras = listOf(
            "Public: ANNOUNCE, SETUP, RECORD, PAUSE, FLUSH, TEARDOWN, OPTIONS, GET_PARAMETER, SET_PARAMETER, POST, GET"
        )
        sendWithExtraHeaders(output, isRtsp, 200, "OK", cseq, extras)
    }

    private fun sendOk(output: OutputStream, isRtsp: Boolean, cseq: String) {
        sendBytes(output, isRtsp, 200, "OK", cseq, null, ByteArray(0))
    }

    private fun sendText(
        output: OutputStream,
        code: Int,
        status: String,
        contentType: String,
        body: String
    ) {
        sendBytes(output, false, code, status, "0", contentType, body.toByteArray(StandardCharsets.UTF_8))
    }

    private fun sendBytes(
        output: OutputStream,
        isRtsp: Boolean,
        code: Int,
        status: String,
        cseq: String,
        contentType: String?,
        body: ByteArray
    ) {
        // Prefer RTSP framing — Apple AirPlay control uses RTSP/1.0 even for POST pair-*
        val proto = if (isRtsp) "RTSP/1.0" else "HTTP/1.1"
        val sb = StringBuilder()
        sb.append("$proto $code $status\r\n")
        sb.append("Server: $SERVER_NAME\r\n")
        sb.append("CSeq: $cseq\r\n")
        if (contentType != null) sb.append("Content-Type: $contentType\r\n")
        sb.append("Content-Length: ${body.size}\r\n")
        sb.append("\r\n")
        output.write(sb.toString().toByteArray(StandardCharsets.US_ASCII))
        if (body.isNotEmpty()) output.write(body)
        output.flush()
        Timber.d("→ $proto $code ($contentType) ${body.size} bytes cseq=$cseq")
    }

    private fun sendWithExtraHeaders(
        output: OutputStream,
        isRtsp: Boolean,
        code: Int,
        status: String,
        cseq: String,
        extras: List<String>
    ) {
        val proto = if (isRtsp) "RTSP/1.0" else "HTTP/1.1"
        val sb = StringBuilder()
        sb.append("$proto $code $status\r\n")
        sb.append("Server: $SERVER_NAME\r\n")
        sb.append("CSeq: $cseq\r\n")
        extras.forEach { sb.append(it).append("\r\n") }
        sb.append("Content-Length: 0\r\n\r\n")
        output.write(sb.toString().toByteArray(StandardCharsets.US_ASCII))
        output.flush()
    }

    private fun findFreePort(): Int {
        return try {
            ServerSocket(0).use { it.localPort }
        } catch (_: Exception) {
            (40000..50000).random()
        }
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.replace(" ", "")
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}

