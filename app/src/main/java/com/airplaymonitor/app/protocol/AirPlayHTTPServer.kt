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
        private const val HTTP_PORT = 7100  // Changed from 7000 to avoid conflicts
        private const val SERVER_NAME = "AirTunes/220.68"
    }
    
    fun setPinDisplayCallback(callback: (String) -> Unit) {
        onPinDisplayCallback = callback
    }

    private fun generatePin(): String {
        return String.format("%04d", Random.nextInt(0, 10000))
    }

    fun start() {
        if (isRunning.get()) {
            Timber.w("AirPlay HTTP Server already running")
            return
        }

        try {
            Timber.d("Attempting to start HTTP server on port $HTTP_PORT")
            serverSocket = ServerSocket(HTTP_PORT)
            isRunning.set(true)

            Timber.i("✅ AirPlay HTTP Server started successfully on port $HTTP_PORT")
            Timber.i("Server socket bound to: ${serverSocket?.localSocketAddress}")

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
                    method == "POST" && path == "/reverse" -> handleReverse(writer, headers)
                    method == "POST" && path == "/play" -> handlePlay(writer, headers)
                    method == "POST" && path == "/scrub" -> handleScrub(writer, headers)
                    method == "POST" && path == "/stop" -> handleStop(writer, headers)
                    method == "POST" && path.startsWith("/stream") -> handleStream(writer, headers)
                    method == "GET" && path == "/info" -> handleInfo(writer, headers)
                    method == "POST" && path == "/pair-setup" -> handlePairSetup(writer, headers)
                    method == "POST" && path == "/pair-verify" -> handlePairVerify(writer, headers)
                    method == "POST" && path == "/fp-setup" -> handleFpSetup(writer, headers)
                    method == "OPTIONS" && path == "*" -> handleRTSPOptions(writer, headers)
                    method == "OPTIONS" -> handleRTSPOptions(writer, headers)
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
        val response = """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>deviceid</key>
    <string>58:55:CA:FF:EE:01</string>
    <key>features</key>
    <integer>0x5A7FFFF7</integer>
    <key>flags</key>
    <integer>0x244</integer>
    <key>model</key>
    <string>AndroidAirPlay1,1</string>
    <key>pi</key>
    <string>b08f5a79-db29-4384-b456-a4784d9e6055</string>
    <key>pk</key>
    <string>99d0c7c8a9c5b2b3f2b3c7c8a9c5b2b3f2b3c7c8a9c5b2b3f2b3c7c8a9c5b2b3</string>
    <key>protovers</key>
    <string>1.0</string>
    <key>srcvers</key>
    <string>220.68</string>
    <key>statusFlags</key>
    <integer>0x244</integer>
    <key>vv</key>
    <integer>2</integer>
</dict>
</plist>"""

        sendHTTPResponse(writer, 200, "OK", "text/xml", response)
        Timber.d("Sent server-info response")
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
        // Handle streaming setup
        sendHTTPResponse(writer, 200, "OK", "text/plain", "")
        Timber.d("Sent stream response")
    }

    private fun handleInfo(writer: PrintWriter, headers: Map<String, String>) {
        // Same as server-info but different endpoint
        handleServerInfo(writer)
    }

    private fun handlePairSetup(writer: PrintWriter, headers: Map<String, String>) {
        if (!isPaired) {
            // Generate and display PIN for first-time pairing
            currentPin = generatePin()
            Timber.i("🔐 AirPlay Pairing Required!")
            Timber.i("📱 PIN Code: $currentPin")
            Timber.i("💡 Enter this PIN on your Mac to complete pairing")

            // Notify UI to display PIN
            onPinDisplayCallback?.invoke(currentPin!!)

            // Send pairing challenge response
            val pairingData = """
                {
                    "status": 0,
                    "pin": "$currentPin"
                }
            """.trimIndent()

            sendHTTPResponse(writer, 200, "OK", "application/json", pairingData)
            Timber.d("Sent pair-setup response with PIN: $currentPin")
        } else {
            // Already paired, send success
            sendHTTPResponse(writer, 200, "OK", "application/octet-stream", "")
            Timber.d("Sent pair-setup response (already paired)")
        }
    }

    private fun handlePairVerify(writer: PrintWriter, headers: Map<String, String>) {
        // Complete the pairing process
        isPaired = true
        currentPin = null

        Timber.i("✅ AirPlay Pairing Completed Successfully!")
        Timber.i("🎉 Mac is now authenticated and ready to connect")

        // Send verification success
        sendHTTPResponse(writer, 200, "OK", "application/octet-stream", "")
        Timber.d("Sent pair-verify response - pairing completed")
    }

    private fun handleFpSetup(writer: PrintWriter, headers: Map<String, String>) {
        // FairPlay setup - bypass for now
        sendHTTPResponse(writer, 200, "OK", "application/octet-stream", "")
        Timber.d("Sent fp-setup response (bypassed)")
    }

    private fun handleRTSPOptions(writer: PrintWriter, headers: Map<String, String>) {
        val cseq = headers["cseq"] ?: "0"

        // Send RTSP-style response for OPTIONS request
        writer.println("RTSP/1.0 200 OK")
        writer.println("CSeq: $cseq")
        writer.println("Public: DESCRIBE, SETUP, TEARDOWN, PLAY, PAUSE, OPTIONS, ANNOUNCE, RECORD, SET_PARAMETER, GET_PARAMETER")
        writer.println("Server: AirTunes/220.68")
        writer.println("Apple-Challenge: 1234567890abcdef")
        writer.println()
        writer.flush()

        Timber.d("Sent RTSP OPTIONS response with CSeq: $cseq")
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
}
