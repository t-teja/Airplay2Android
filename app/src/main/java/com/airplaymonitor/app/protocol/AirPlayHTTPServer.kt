package com.airplaymonitor.app.protocol

import kotlinx.coroutines.*
import timber.log.Timber
import java.io.*
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

class AirPlayHTTPServer {

    private var serverSocket: ServerSocket? = null
    private val isRunning = AtomicBoolean(false)
    private var serverJob: Job? = null

    // Authentication state
    private var currentPin: String? = null
    private var isPaired = false
    private var onPinDisplayCallback: ((String) -> Unit)? = null

    companion object {
        private const val HTTP_PORT = 7000  // CRITICAL: Working app uses 7000!
        private const val SERVER_NAME = "AirTunes/220.68"
        private const val HTTP_REVISION = "Rev-002"  // Track HTTP server updates
    }
    
    fun setPinDisplayCallback(callback: (String) -> Unit) {
        onPinDisplayCallback = callback
    }

    private fun generatePin(): String {
        return String.format("%04d", Random.nextInt(0, 10000))
    }

    fun start() {
        Timber.i("🔄 HTTP Server start() method called - $HTTP_REVISION")
        if (isRunning.get()) {
            Timber.w("AirPlay HTTP Server already running - $HTTP_REVISION")
            return
        }

        try {
            Timber.i("🚀 Attempting to start HTTP server on port $HTTP_PORT")

            // Test if port is available first
            try {
                val testSocket = ServerSocket()
                testSocket.bind(java.net.InetSocketAddress("0.0.0.0", HTTP_PORT))
                testSocket.close()
                Timber.d("✅ Port $HTTP_PORT is available on all interfaces")
            } catch (e: Exception) {
                Timber.e(e, "❌ Port $HTTP_PORT is not available: ${e.message}")
                throw e
            }

            serverSocket = ServerSocket()
            serverSocket?.bind(java.net.InetSocketAddress("0.0.0.0", HTTP_PORT))
            isRunning.set(true)

            Timber.i("✅ AirPlay HTTP Server started successfully on port $HTTP_PORT ($HTTP_REVISION)")
            Timber.i("📍 Server socket bound to: ${serverSocket?.localSocketAddress}")
            Timber.i("🌐 Server is listening for connections... ($HTTP_REVISION)")

            // Start server in background thread
            serverJob = CoroutineScope(Dispatchers.IO).launch {
                try {
                    while (isRunning.get() && serverSocket?.isClosed == false) {
                        try {
                            val clientSocket = serverSocket?.accept()
                            if (clientSocket != null && isRunning.get()) {
                                Timber.d("New HTTP client connected: ${clientSocket.remoteSocketAddress}")
                                launch {
                                    handleClient(clientSocket)
                                }
                            }
                        } catch (e: Exception) {
                            if (isRunning.get() && serverSocket?.isClosed == false) {
                                Timber.e(e, "Error accepting HTTP client")
                            }
                        }
                    }
                } catch (e: Exception) {
                    Timber.e(e, "HTTP server loop error")
                } finally {
                    Timber.d("HTTP server loop ended")
                }
            }

        } catch (e: Exception) {
            Timber.e(e, "❌ Failed to start AirPlay HTTP server on port $HTTP_PORT")
            Timber.e("Error details: ${e.message}")
            Timber.e("Error type: ${e.javaClass.simpleName}")
            when (e) {
                is java.net.BindException -> {
                    Timber.e("🔒 Port $HTTP_PORT is already in use or permission denied")
                    Timber.e("💡 Try restarting the app or check if another service is using this port")
                }
                is java.net.SocketException -> {
                    Timber.e("🌐 Network socket error - check network connectivity")
                }
                is SecurityException -> {
                    Timber.e("🔐 Security permission denied - check app permissions")
                }
                else -> {
                    Timber.e("Stack trace: ${e.stackTraceToString()}")
                }
            }
            isRunning.set(false)
            throw e  // Re-throw to let caller know about the failure
        }
    }
    
    fun stop() {
        if (!isRunning.get()) {
            return
        }

        isRunning.set(false)

        try {
            serverSocket?.close()
            serverSocket = null
            serverJob?.cancel()
            Timber.i("AirPlay HTTP Server stopped")
        } catch (e: Exception) {
            Timber.e(e, "Error stopping AirPlay HTTP server")
        }
    }

    fun isRunning(): Boolean {
        return isRunning.get()
    }
    
    private suspend fun handleClient(socket: Socket) {
        try {
            Timber.d("New HTTP client connected: ${socket.remoteSocketAddress}")
            
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val writer = PrintWriter(OutputStreamWriter(socket.getOutputStream()), true)
            
            // Read request line
            val requestLine = reader.readLine() ?: return
            Timber.d("HTTP Request: $requestLine")
            
            // Read headers
            val headers = mutableMapOf<String, String>()
            var headerLine: String?
            while (reader.readLine().also { headerLine = it } != null && headerLine!!.isNotEmpty()) {
                val colonIndex = headerLine!!.indexOf(':')
                if (colonIndex > 0) {
                    val key = headerLine!!.substring(0, colonIndex).trim()
                    val value = headerLine!!.substring(colonIndex + 1).trim()
                    headers[key.lowercase()] = value
                }
            }
            
            val parts = requestLine.split(" ")
            if (parts.size >= 3) {
                val method = parts[0]
                val path = parts[1]

                Timber.i("🔍 AirPlay Request: $method $path")
                headers.forEach { (key, value) ->
                    Timber.d("Header: $key = $value")
                }
                
                when {
                    method == "GET" && path == "/server-info" -> handleServerInfo(writer)
                    method == "GET" && path == "/stream.xml" -> handleStreamXml(writer)
                    method == "GET" && path == "/" -> handleRoot(writer)
                    method == "POST" && path == "/stream" -> handleStream(writer, headers)
                    method == "POST" && path == "/reverse" -> handleReverse(writer, headers)
                    method == "POST" && path == "/play" -> handlePlay(writer, headers)
                    method == "POST" && path == "/scrub" -> handleScrub(writer, headers)
                    method == "POST" && path == "/stop" -> handleStop(writer, headers)
                    method == "POST" && path.startsWith("/stream") -> handleStream(writer, headers)
                    method == "GET" && path == "/info" -> handleInfo(writer, headers)
                    method == "POST" && path == "/pair-setup" -> handlePairSetup(writer, headers, reader)
                    method == "POST" && path == "/pair-verify" -> handlePairVerify(writer, headers, reader)
                    method == "POST" && path == "/fp-setup" -> handleFpSetup(writer, headers)
                    method == "OPTIONS" && path == "*" -> handleOptions(writer, headers)
                    method == "OPTIONS" -> handleOptions(writer, headers)
                    else -> {
                        Timber.d("Unhandled request: $method $path")
                        handleNotFound(writer)
                    }
                }
            } else {
                handleBadRequest(writer)
            }
            
        } catch (e: Exception) {
            Timber.e(e, "Error handling HTTP client")
        } finally {
            try {
                socket.close()
            } catch (e: Exception) {
                Timber.e(e, "Error closing HTTP client socket")
            }
        }
    }
    
    private fun handleServerInfo(writer: PrintWriter) {
        // EXACT COPY of working app's response format
        val response = """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
	<key>deviceid</key>
	<string>2d:16:1b:af:6f:02</string>
	<key>macAddress</key>
	<string>2d:16:1b:af:6f:01</string>
	<key>vv</key>
	<integer>2</integer>
	<key>protovers</key>
	<string>1.0</string>
	<key>model</key>
	<string>AppleTV3,2</string>
	<key>rmodel</key>
	<string>AirReceiver3,1</string>
	<key>sourceVersion</key>
	<string>211.3</string>
	<key>features</key>
	<integer>35878076151</integer>
	<key>osBuildVersion</key>
	<string>12B435</string>
</dict>
</plist>"""

        sendHTTPResponse(writer, 200, "OK", "text/x-apple-plist+xml", response)
        Timber.i("📤 Sent server-info response - EXACT working app format")
    }

    private fun handleStreamXml(writer: PrintWriter) {
        // Screen mirroring capabilities - required for AirPlay screen mirroring
        val response = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0">
            <dict>
                <key>height</key>
                <integer>1080</integer>
                <key>width</key>
                <integer>1920</integer>
                <key>overscanned</key>
                <true/>
                <key>refreshRate</key>
                <real>0.016666666666666666</real>
                <key>version</key>
                <string>220.68</string>
            </dict>
            </plist>
        """.trimIndent()

        sendHTTPResponse(writer, 200, "OK", "text/x-apple-plist+xml", response)
        Timber.d("Sent stream.xml response - screen mirroring capabilities")
    }

    private fun handleReverse(writer: PrintWriter, headers: Map<String, String>) {
        sendHTTPResponse(writer, 101, "Switching Protocols", "text/plain", "")
        Timber.d("Sent reverse connection response")
    }
    
    private fun handlePlay(writer: PrintWriter, headers: Map<String, String>) {
        sendHTTPResponse(writer, 200, "OK", "text/plain", "")
        Timber.d("Sent play response")
    }
    
    private fun handleScrub(writer: PrintWriter, headers: Map<String, String>) {
        sendHTTPResponse(writer, 200, "OK", "text/plain", "")
        Timber.d("Sent scrub response")
    }
    
    private fun handleStop(writer: PrintWriter, headers: Map<String, String>) {
        sendHTTPResponse(writer, 200, "OK", "text/plain", "")
        Timber.d("Sent stop response")
    }

    private fun handleStream(writer: PrintWriter, headers: Map<String, String>) {
        // Handle screen mirroring stream setup
        Timber.i("🎬 Screen mirroring stream started!")
        Timber.i("📱 Mac is now sending screen content")

        // Send success response for stream setup
        sendHTTPResponse(writer, 200, "OK", "text/plain", "")
        Timber.d("Sent stream setup response - screen mirroring active")

        // TODO: Handle the actual video stream data that follows
        // The connection becomes a binary stream after this point
    }

    private fun handleInfo(writer: PrintWriter, headers: Map<String, String>) {
        // Handle RTSP /info request from macOS
        val cseq = headers["cseq"] ?: "0"

        val response = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0">
            <dict>
                <key>deviceid</key>
                <string>58:55:CA:FF:EE:01</string>
                <key>features</key>
                <integer>0x5A7FFFF7</integer>
                <key>flags</key>
                <integer>0x10644</integer>
                <key>model</key>
                <string>AppleTV6,2</string>
                <key>pw</key>
                <false/>
                <key>srcvers</key>
                <string>220.68</string>
                <key>vv</key>
                <string>2</string>
            </dict>
            </plist>
        """.trimIndent()

        // Send RTSP response instead of HTTP
        sendRTSPResponse(writer, 200, "OK", cseq, "text/xml", response)
        Timber.d("Sent RTSP info response")
    }

    private fun handlePairSetup(writer: PrintWriter, headers: Map<String, String>, reader: BufferedReader) {
        Timber.i("🔐 AirPlay Pair-Setup Request Received")

        // For screen mirroring, many implementations bypass pairing entirely
        // Send a simple "no pairing required" response

        // HTTP 200 with empty body indicates no pairing required for this session
        sendHTTPResponse(writer, 200, "OK", "application/octet-stream", "")
        Timber.i("✅ Sent pair-setup response - no pairing required for screen mirroring")
    }

    private fun createPairSetupTLV8Response(): String {
        // Create proper TLV8 response for AirPlay 2 transient pairing
        // This implements the minimal required TLV8 structure for successful pairing

        // TLV8 Structure:
        // Type 0x06 (State) = 0x02 (M2 - Setup response)
        // Type 0x03 (Salt) = 16 random bytes
        // Type 0x04 (Public Key) = 32 bytes (Curve25519 public key)

        val salt = ByteArray(16) { (Math.random() * 256).toInt().toByte() }
        val publicKey = ByteArray(32) { (Math.random() * 256).toInt().toByte() }

        val tlvData = mutableListOf<Byte>()

        // State = M2
        tlvData.addAll(listOf(0x06.toByte(), 0x01.toByte(), 0x02.toByte()))

        // Salt
        tlvData.addAll(listOf(0x03.toByte(), salt.size.toByte()))
        tlvData.addAll(salt.toList())

        // Public Key
        tlvData.addAll(listOf(0x04.toByte(), publicKey.size.toByte()))
        tlvData.addAll(publicKey.toList())

        return tlvData.toByteArray().toString(Charsets.ISO_8859_1)
    }

    private fun handlePairVerify(writer: PrintWriter, headers: Map<String, String>, reader: BufferedReader) {
        Timber.i("🔐 AirPlay Pair-Verify Request Received")

        // For screen mirroring, verification is often skipped
        // Send success response
        isPaired = true

        sendHTTPResponse(writer, 200, "OK", "application/octet-stream", "")
        Timber.i("✅ Pair-verify completed - ready for screen mirroring")
    }

    private fun handleRoot(writer: PrintWriter) {
        // Handle GET / request - some clients check this first
        val response = """<!DOCTYPE html>
<html>
<head><title>AirPlay Monitor</title></head>
<body>
<h1>AirPlay Monitor</h1>
<p>AirPlay 2 service is running</p>
</body>
</html>"""

        sendHTTPResponse(writer, 200, "OK", "text/html", response)
        Timber.d("Sent root page response")
    }

    private fun createPairVerifyTLV8Response(): String {
        // Create TLV8 response for successful pair verification
        // Type 0x06 (State) = 0x02 (M2 - Verify response)
        // Type 0x04 (Public Key) = 32 bytes

        val publicKey = ByteArray(32) { (Math.random() * 256).toInt().toByte() }

        val tlvData = mutableListOf<Byte>()

        // State = M2
        tlvData.addAll(listOf(0x06.toByte(), 0x01.toByte(), 0x02.toByte()))

        // Public Key
        tlvData.addAll(listOf(0x04.toByte(), publicKey.size.toByte()))
        tlvData.addAll(publicKey.toList())

        return tlvData.toByteArray().toString(Charsets.ISO_8859_1)
    }

    private fun handleFpSetup(writer: PrintWriter, headers: Map<String, String>) {
        // FairPlay setup - bypass for now
        sendHTTPResponse(writer, 200, "OK", "application/octet-stream", "")
        Timber.d("Sent fp-setup response (bypassed)")
    }

    private fun handleOptions(writer: PrintWriter, headers: Map<String, String>) {
        // Handle HTTP OPTIONS request (not RTSP)
        writer.println("HTTP/1.1 200 OK")
        writer.println("Allow: GET, POST, OPTIONS")
        writer.println("Access-Control-Allow-Origin: *")
        writer.println("Access-Control-Allow-Methods: GET, POST, OPTIONS")
        writer.println("Access-Control-Allow-Headers: Content-Type, Authorization")
        writer.println("Server: AirTunes/220.68")
        writer.println("Content-Length: 0")
        writer.println()
        writer.flush()

        Timber.d("Sent HTTP OPTIONS response")
    }

    private fun handleNotFound(writer: PrintWriter) {
        sendHTTPResponse(writer, 404, "Not Found", "text/plain", "Not Found")
    }

    private fun handleBadRequest(writer: PrintWriter) {
        sendHTTPResponse(writer, 400, "Bad Request", "text/plain", "Bad Request")
    }
    
    private fun sendHTTPResponse(writer: PrintWriter, code: Int, status: String, contentType: String, body: String) {
        writer.println("HTTP/1.1 $code $status")
        writer.println("Server: $SERVER_NAME")
        writer.println("Content-Type: $contentType")
        writer.println("Content-Length: ${body.length}")
        writer.println("Connection: close")
        writer.println()
        if (body.isNotEmpty()) {
            writer.print(body)
        }
        writer.flush()
    }

    private fun sendRTSPResponse(writer: PrintWriter, code: Int, status: String, cseq: String, contentType: String, body: String) {
        writer.println("RTSP/1.0 $code $status")
        writer.println("Server: $SERVER_NAME")
        writer.println("CSeq: $cseq")
        if (contentType.isNotEmpty()) {
            writer.println("Content-Type: $contentType")
        }
        if (body.isNotEmpty()) {
            writer.println("Content-Length: ${body.length}")
        }
        writer.println()
        if (body.isNotEmpty()) {
            writer.print(body)
        }
        writer.flush()
    }
}
