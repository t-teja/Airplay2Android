package com.airplaymonitor.app.video

import android.media.MediaCodec
import android.media.MediaFormat
import android.view.Surface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import timber.log.Timber
import java.nio.ByteBuffer

class VideoDecoder {
    
    private var mediaCodec: MediaCodec? = null
    private var isDecoding = false
    private val decoderScope = CoroutineScope(Dispatchers.Default + Job())
    
    private var outputSurface: Surface? = null
    private var onFrameDecodedCallback: (() -> Unit)? = null
    
    companion object {
        private const val MIME_TYPE = "video/avc" // H.264
        private const val TIMEOUT_US = 10000L
    }
    
    fun initialize(surface: Surface, width: Int = 1920, height: Int = 1080) {
        try {
            outputSurface = surface
            
            // Create media format for H.264
            val format = MediaFormat.createVideoFormat(MIME_TYPE, width, height).apply {
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 0)
                setInteger(MediaFormat.KEY_MAX_WIDTH, width)
                setInteger(MediaFormat.KEY_MAX_HEIGHT, height)
            }
            
            // Create and configure decoder
            mediaCodec = MediaCodec.createDecoderByType(MIME_TYPE).apply {
                configure(format, surface, null, 0)
                start()
            }
            
            isDecoding = true
            Timber.i("Video decoder initialized for ${width}x${height}")
            
            // Start decoder thread
            startDecoderThread()
            
        } catch (e: Exception) {
            Timber.e(e, "Failed to initialize video decoder")
            cleanup()
        }
    }
    
    fun decodeFrame(frameData: ByteArray) {
        if (!isDecoding || mediaCodec == null) {
            return
        }
        
        try {
            val codec = mediaCodec ?: return
            
            // Get input buffer
            val inputBufferIndex = codec.dequeueInputBuffer(TIMEOUT_US)
            if (inputBufferIndex >= 0) {
                val inputBuffer = codec.getInputBuffer(inputBufferIndex)
                inputBuffer?.let { buffer ->
                    buffer.clear()
                    buffer.put(frameData)
                    
                    codec.queueInputBuffer(
                        inputBufferIndex,
                        0,
                        frameData.size,
                        System.nanoTime() / 1000, // presentation time in microseconds
                        0
                    )
                }
            }
            
        } catch (e: Exception) {
            Timber.e(e, "Error decoding frame")
        }
    }
    
    private fun startDecoderThread() {
        decoderScope.launch {
            val codec = mediaCodec ?: return@launch
            val bufferInfo = MediaCodec.BufferInfo()
            
            while (isDecoding) {
                try {
                    val outputBufferIndex = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                    
                    when {
                        outputBufferIndex >= 0 -> {
                            // Frame decoded successfully
                            codec.releaseOutputBuffer(outputBufferIndex, true)
                            onFrameDecodedCallback?.invoke()
                        }
                        
                        outputBufferIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val newFormat = codec.outputFormat
                            Timber.d("Output format changed: $newFormat")
                        }
                        
                        outputBufferIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            // No output available yet
                        }
                        
                        else -> {
                            Timber.w("Unexpected output buffer index: $outputBufferIndex")
                        }
                    }
                    
                } catch (e: Exception) {
                    if (isDecoding) {
                        Timber.e(e, "Error in decoder thread")
                    }
                    break
                }
            }
        }
    }
    
    fun stop() {
        isDecoding = false
        cleanup()
    }
    
    private fun cleanup() {
        try {
            mediaCodec?.let { codec ->
                if (isDecoding) {
                    codec.stop()
                }
                codec.release()
            }
            mediaCodec = null
            
            Timber.d("Video decoder cleaned up")
            
        } catch (e: Exception) {
            Timber.e(e, "Error cleaning up video decoder")
        }
    }
    
    fun setOnFrameDecodedCallback(callback: () -> Unit) {
        onFrameDecodedCallback = callback
    }
}
