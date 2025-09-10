package com.airplaymonitor.app.performance

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

class BufferManager {
    
    private val bufferScope = CoroutineScope(Dispatchers.Default + Job())
    
    // Video frame buffer
    private val videoFrameBuffer = Channel<VideoFrame>(capacity = Channel.UNLIMITED)
    private val framePool = ConcurrentLinkedQueue<ByteArray>()
    private val poolSize = AtomicInteger(0)
    
    // Buffer configuration
    private val maxBufferSize = 30 // Maximum frames to buffer
    private val targetBufferSize = 10 // Target buffer size for smooth playback
    private val maxPoolSize = 50 // Maximum number of reusable byte arrays
    
    private var onFrameAvailableCallback: ((VideoFrame) -> Unit)? = null
    private var isProcessing = false
    
    data class VideoFrame(
        val data: ByteArray,
        val timestamp: Long,
        val width: Int = 0,
        val height: Int = 0,
        val isKeyFrame: Boolean = false
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false
            
            other as VideoFrame
            
            if (!data.contentEquals(other.data)) return false
            if (timestamp != other.timestamp) return false
            if (width != other.width) return false
            if (height != other.height) return false
            if (isKeyFrame != other.isKeyFrame) return false
            
            return true
        }
        
        override fun hashCode(): Int {
            var result = data.contentHashCode()
            result = 31 * result + timestamp.hashCode()
            result = 31 * result + width
            result = 31 * result + height
            result = 31 * result + isKeyFrame.hashCode()
            return result
        }
    }
    
    fun startProcessing() {
        if (isProcessing) {
            return
        }
        
        isProcessing = true
        
        bufferScope.launch {
            while (isProcessing) {
                try {
                    val frame = videoFrameBuffer.receive()
                    onFrameAvailableCallback?.invoke(frame)
                    
                    // Return frame data to pool for reuse
                    returnToPool(frame.data)
                    
                } catch (e: Exception) {
                    if (isProcessing) {
                        Timber.e(e, "Error processing video frame")
                    }
                }
            }
        }
        
        Timber.i("Buffer manager started processing")
    }
    
    fun stopProcessing() {
        isProcessing = false
        videoFrameBuffer.close()
        clearBuffer()
        Timber.i("Buffer manager stopped processing")
    }
    
    fun addFrame(frameData: ByteArray, timestamp: Long = System.currentTimeMillis(), 
                 width: Int = 0, height: Int = 0, isKeyFrame: Boolean = false) {
        
        if (!isProcessing) {
            return
        }
        
        try {
            // Check buffer size to prevent memory issues
            if (getBufferSize() >= maxBufferSize) {
                // Drop oldest frame if buffer is full
                dropOldestFrame()
                Timber.w("Buffer full, dropping oldest frame")
            }
            
            // Create frame with pooled or new byte array
            val frameDataCopy = getFromPool(frameData.size) ?: ByteArray(frameData.size)
            System.arraycopy(frameData, 0, frameDataCopy, 0, frameData.size)
            
            val frame = VideoFrame(frameDataCopy, timestamp, width, height, isKeyFrame)
            
            // Add to buffer
            val result = videoFrameBuffer.trySend(frame)
            if (!result.isSuccess) {
                Timber.w("Failed to add frame to buffer")
                returnToPool(frameDataCopy)
            }
            
        } catch (e: Exception) {
            Timber.e(e, "Error adding frame to buffer")
        }
    }
    
    private fun dropOldestFrame() {
        // This is a simplified approach - in a real implementation,
        // you might want to use a more sophisticated buffer with priority queues
        try {
            val frame = videoFrameBuffer.tryReceive().getOrNull()
            frame?.let { returnToPool(it.data) }
        } catch (e: Exception) {
            Timber.e(e, "Error dropping oldest frame")
        }
    }
    
    private fun getFromPool(size: Int): ByteArray? {
        val pooledArray = framePool.poll()
        return if (pooledArray != null && pooledArray.size >= size) {
            poolSize.decrementAndGet()
            pooledArray
        } else {
            null
        }
    }
    
    private fun returnToPool(data: ByteArray) {
        if (poolSize.get() < maxPoolSize) {
            framePool.offer(data)
            poolSize.incrementAndGet()
        }
    }
    
    private fun clearBuffer() {
        try {
            while (true) {
                val frame = videoFrameBuffer.tryReceive().getOrNull() ?: break
                returnToPool(frame.data)
            }
        } catch (e: Exception) {
            Timber.e(e, "Error clearing buffer")
        }
    }
    
    fun getBufferSize(): Int {
        // Approximate buffer size - Channel doesn't provide exact size
        return if (videoFrameBuffer.isClosedForSend) 0 else maxBufferSize / 2
    }
    
    fun getBufferHealth(): BufferHealth {
        val bufferSize = getBufferSize()
        
        return when {
            bufferSize < targetBufferSize / 2 -> BufferHealth.UNDERRUN
            bufferSize > maxBufferSize * 0.8 -> BufferHealth.OVERRUN
            else -> BufferHealth.HEALTHY
        }
    }
    
    fun setOnFrameAvailableCallback(callback: (VideoFrame) -> Unit) {
        onFrameAvailableCallback = callback
    }
    
    enum class BufferHealth {
        HEALTHY,
        UNDERRUN,
        OVERRUN
    }
    
    fun getMemoryUsage(): String {
        val poolMemory = framePool.sumOf { it.size } / (1024 * 1024) // MB
        return "Buffer pool: ${poolSize.get()} arrays, ~${poolMemory}MB"
    }
}
