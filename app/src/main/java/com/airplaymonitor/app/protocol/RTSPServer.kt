package com.airplaymonitor.app.protocol

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

class RTSPServer(private val port: Int = 7101) {
    
    private var serverSocket: ServerSocket? = null
    private val isRunning = AtomicBoolean(false)
    private val serverScope = CoroutineScope(Dispatchers.IO + Job())
    
    private var onVideoStreamCallback: ((ByteArray) -> Unit)? = null
    private var onConnectionCallback: ((Boolean) -> Unit)? = null
    
    companion object {
        private const val RTSP_VERSION = "RTSP/1.0"
        private const val SERVER_NAME = "AirPlay Monitor/1.0"
    }
    
    fun start() {
        if (isRunning.get()) {
            Timber.w("RTSP Server already running")
            return
        }

        try {
            // Bind socket synchronously first
            serverSocket = ServerSocket()
            serverSocket?.bind(java.net.InetSocketAddress("0.0.0.0", port))
            isRunning.set(true)

            Timber.i("RTSP Server started on port $port (all interfaces)")
            Timber.i("📍 RTSP Server socket bound to: ${serverSocket?.localSocketAddress}")

            // Start accepting connections in background
            serverScope.launch {
                try {
                    while (isRunning.get()) {
                        try {
                            val clientSocket = serverSocket?.accept()
                            clientSocket?.let { socket ->
                                launch {
                                    handleClient(socket)
                                }
                            }
                        } catch (e: Exception) {
                            if (isRunning.get()) {
                                Timber.e(e, "Error accepting client connection")
                            }
                        }
                    }
                } catch (e: Exception) {
                    Timber.e(e, "RTSP server loop error")
                }
            }

        } catch (e: Exception) {
            Timber.e(e, "❌ Failed to start RTSP server on port $port")
            Timber.e("Error details: ${e.message}")
            Timber.e("Error type: ${e.javaClass.simpleName}")
            when (e) {
                is java.net.BindException -> {
                    Timber.e("🔒 Port $port is already in use or permission denied")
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
            Timber.i("RTSP Server stopped")
        } catch (e: Exception) {
            Timber.e(e, "Error stopping RTSP server")
        }
    }

    fun isRunning(): Boolean {
        return isRunning.get()
    }
    
    fun setVideoStreamCallback(callback: (ByteArray) -> Unit) {
        onVideoStreamCallback = callback
    }
    
    fun setConnectionCallback(callback: (Boolean) -> Unit) {
        onConnectionCallback = callback
    }
    
    private suspend fun handleClient(socket: Socket) {
        try {
            Timber.d("New client connected: ${socket.remoteSocketAddress}")
            onConnectionCallback?.invoke(true)
            
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val writer = PrintWriter(OutputStreamWriter(socket.getOutputStream()), true)
            
            while (socket.isConnected && !socket.isClosed) {
                val line = reader.readLine() ?: break
                if (line.isNotEmpty()) {
                    handleRTSPRequest(line, reader, writer)
                }
            }
            
        } catch (e: Exception) {
            Timber.e(e, "Error handling client")
        } finally {
            try {
                socket.close()
                onConnectionCallback?.invoke(false)
                Timber.d("Client disconnected")
            } catch (e: Exception) {
                Timber.e(e, "Error closing client socket")
            }
        }
    }
    
    private fun handleRTSPRequest(requestLine: String, reader: BufferedReader, writer: PrintWriter) {
        try {
            Timber.d("RTSP Request: $requestLine")
            
            val parts = requestLine.split(" ")
            if (parts.size < 3) {
                sendErrorResponse(writer, 400, "Bad Request")
                return
            }
            
            val method = parts[0]
            val uri = parts[1]
            val version = parts[2]
            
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
            
            // Handle different RTSP methods
            when (method.uppercase()) {
                "OPTIONS" -> handleOptions(writer, headers)
                "DESCRIBE" -> handleDescribe(writer, headers, uri)
                "SETUP" -> handleSetup(writer, headers, uri)
                "PLAY" -> handlePlay(writer, headers)
                "TEARDOWN" -> handleTeardown(writer, headers)
                "SET_PARAMETER" -> handleSetParameter(writer, headers, reader)
                "GET_PARAMETER" -> handleGetParameter(writer, headers)
                "POST" -> handlePost(writer, headers, uri, reader)
                "ANNOUNCE" -> handleAnnounce(writer, headers, uri, reader)
                "RECORD" -> handleRecord(writer, headers)
                "FLUSH" -> handleFlush(writer, headers)
                else -> {
                    Timber.w("Unsupported RTSP method: $method")
                    sendErrorResponse(writer, 501, "Not Implemented")
                }
            }
            
        } catch (e: Exception) {
            Timber.e(e, "Error handling RTSP request")
            sendErrorResponse(writer, 500, "Internal Server Error")
        }
    }
    
    private fun handleOptions(writer: PrintWriter, headers: Map<String, String>) {
        val cseq = headers["cseq"] ?: "1"

        writer.println("$RTSP_VERSION 200 OK")
        writer.println("CSeq: $cseq")
        writer.println("Public: DESCRIBE, SETUP, TEARDOWN, PLAY, PAUSE, OPTIONS, ANNOUNCE, RECORD, SET_PARAMETER, GET_PARAMETER")
        writer.println("Server: AirTunes/220.68")
        writer.println("Apple-Challenge: 1234567890abcdef")
        writer.println()
        writer.flush()

        Timber.d("Sent OPTIONS response with AirPlay headers")
    }
    
    private fun handleDescribe(writer: PrintWriter, headers: Map<String, String>, uri: String) {
        val cseq = headers["cseq"] ?: "1"

        // Enhanced SDP for AirPlay mirroring with proper format
        val sdp = """v=0
o=AirPlayMonitor 3757315654 3757315654 IN IP4 192.168.0.18
s=AirPlay Monitor
i=AirPlay Monitor Session
c=IN IP4 192.168.0.18
t=0 0
m=video 7010 RTP/AVP 96
a=rtpmap:96 H264/90000
a=fmtp:96 packetization-mode=1;profile-level-id=42e01e
a=sendonly
"""

        writer.println("$RTSP_VERSION 200 OK")
        writer.println("CSeq: $cseq")
        writer.println("Content-Type: application/sdp")
        writer.println("Content-Length: ${sdp.length}")
        writer.println("Server: AirTunes/220.68")
        writer.println()
        writer.print(sdp)
        writer.flush()

        Timber.d("Sent DESCRIBE response with enhanced SDP")
    }
    
    private fun handleSetup(writer: PrintWriter, headers: Map<String, String>, uri: String) {
        val cseq = headers["cseq"] ?: "1"
        val transport = headers["transport"] ?: ""

        // Parse transport header and respond appropriately
        val responseTransport = if (transport.contains("RTP/AVP/UDP")) {
            // Extract client ports if provided
            val clientPortMatch = Regex("client_port=(\\d+)-(\\d+)").find(transport)
            if (clientPortMatch != null) {
                val clientPorts = clientPortMatch.groupValues[1] + "-" + clientPortMatch.groupValues[2]
                "RTP/AVP/UDP;unicast;client_port=$clientPorts;server_port=7010-7011"
            } else {
                "RTP/AVP/UDP;unicast;server_port=7010-7011"
            }
        } else {
            transport
        }

        writer.println("$RTSP_VERSION 200 OK")
        writer.println("CSeq: $cseq")
        writer.println("Transport: $responseTransport")
        writer.println("Session: DEADBEEF;timeout=60")
        writer.println("Server: AirTunes/220.68")
        writer.println()
        writer.flush()

        Timber.d("Sent SETUP response with transport: $responseTransport")
    }
    
    private fun handlePlay(writer: PrintWriter, headers: Map<String, String>) {
        val cseq = headers["cseq"] ?: "1"
        
        writer.println("$RTSP_VERSION 200 OK")
        writer.println("CSeq: $cseq")
        writer.println("Session: 12345678")
        writer.println("Server: $SERVER_NAME")
        writer.println()
        writer.flush()
        
        Timber.d("Sent PLAY response - streaming should start")
    }
    
    private fun handleTeardown(writer: PrintWriter, headers: Map<String, String>) {
        val cseq = headers["cseq"] ?: "1"
        
        writer.println("$RTSP_VERSION 200 OK")
        writer.println("CSeq: $cseq")
        writer.println("Server: $SERVER_NAME")
        writer.println()
        writer.flush()
        
        Timber.d("Sent TEARDOWN response")
    }
    
    private fun handleSetParameter(writer: PrintWriter, headers: Map<String, String>, reader: BufferedReader) {
        val cseq = headers["cseq"] ?: "1"
        val contentLength = headers["content-length"]?.toIntOrNull() ?: 0

        // Read content if present
        var contentStr = ""
        if (contentLength > 0) {
            val content = CharArray(contentLength)
            reader.read(content, 0, contentLength)
            contentStr = String(content)
            Timber.d("SET_PARAMETER content: $contentStr")

            // Handle specific AirPlay parameters
            when {
                contentStr.contains("volume:") -> {
                    Timber.d("Volume control received")
                }
                contentStr.contains("progress:") -> {
                    Timber.d("Progress update received")
                }
                contentStr.contains("picture") -> {
                    Timber.d("Picture/video data received")
                    // This is where video frames would be processed
                    onVideoStreamCallback?.invoke(contentStr.toByteArray())
                }
            }
        }

        writer.println("$RTSP_VERSION 200 OK")
        writer.println("CSeq: $cseq")
        writer.println("Server: AirTunes/220.68")
        writer.println()
        writer.flush()

        Timber.d("Sent SET_PARAMETER response")
    }
    
    private fun handleGetParameter(writer: PrintWriter, headers: Map<String, String>) {
        val cseq = headers["cseq"] ?: "1"

        writer.println("$RTSP_VERSION 200 OK")
        writer.println("CSeq: $cseq")
        writer.println("Server: $SERVER_NAME")
        writer.println()
        writer.flush()

        Timber.d("Sent GET_PARAMETER response")
    }

    private fun handlePost(writer: PrintWriter, headers: Map<String, String>, uri: String, reader: BufferedReader) {
        val cseq = headers["cseq"] ?: "1"

        when {
            uri.contains("/auth-setup") -> {
                // Handle authentication setup
                writer.println("$RTSP_VERSION 200 OK")
                writer.println("CSeq: $cseq")
                writer.println("Server: $SERVER_NAME")
                writer.println()
                writer.flush()
                Timber.d("Handled POST /auth-setup")
            }
            uri.contains("/pair-setup") -> {
                // Handle pairing setup
                writer.println("$RTSP_VERSION 200 OK")
                writer.println("CSeq: $cseq")
                writer.println("Server: $SERVER_NAME")
                writer.println()
                writer.flush()
                Timber.d("Handled POST /pair-setup")
            }
            uri.contains("/pair-verify") -> {
                // Handle pairing verification
                writer.println("$RTSP_VERSION 200 OK")
                writer.println("CSeq: $cseq")
                writer.println("Server: $SERVER_NAME")
                writer.println()
                writer.flush()
                Timber.d("Handled POST /pair-verify")
            }
            else -> {
                sendErrorResponse(writer, 404, "Not Found")
            }
        }
    }

    private fun handleAnnounce(writer: PrintWriter, headers: Map<String, String>, uri: String, reader: BufferedReader) {
        val cseq = headers["cseq"] ?: "1"

        writer.println("$RTSP_VERSION 200 OK")
        writer.println("CSeq: $cseq")
        writer.println("Server: $SERVER_NAME")
        writer.println()
        writer.flush()

        Timber.d("Handled ANNOUNCE request")
    }

    private fun handleRecord(writer: PrintWriter, headers: Map<String, String>) {
        val cseq = headers["cseq"] ?: "1"

        writer.println("$RTSP_VERSION 200 OK")
        writer.println("CSeq: $cseq")
        writer.println("Server: $SERVER_NAME")
        writer.println()
        writer.flush()

        Timber.d("Handled RECORD request")
    }

    private fun handleFlush(writer: PrintWriter, headers: Map<String, String>) {
        val cseq = headers["cseq"] ?: "1"

        writer.println("$RTSP_VERSION 200 OK")
        writer.println("CSeq: $cseq")
        writer.println("Server: $SERVER_NAME")
        writer.println()
        writer.flush()

        Timber.d("Handled FLUSH request")
    }

    private fun sendErrorResponse(writer: PrintWriter, code: Int, message: String) {
        writer.println("$RTSP_VERSION $code $message")
        writer.println("Server: $SERVER_NAME")
        writer.println()
        writer.flush()
    }
}
