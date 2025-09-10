package com.airplaymonitor.app.performance

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean

class PerformanceMonitor(private val context: Context) {
    
    private val monitorScope = CoroutineScope(Dispatchers.IO + Job())
    private val isMonitoring = AtomicBoolean(false)
    
    private val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    
    private val _performanceMetrics = MutableStateFlow(PerformanceMetrics())
    val performanceMetrics: StateFlow<PerformanceMetrics> = _performanceMetrics
    
    private var frameCount = 0L
    private var lastFrameTime = System.currentTimeMillis()
    private var droppedFrames = 0L
    
    data class PerformanceMetrics(
        val fps: Float = 0f,
        val memoryUsageMB: Float = 0f,
        val cpuUsagePercent: Float = 0f,
        val droppedFrameRate: Float = 0f,
        val networkLatencyMs: Long = 0L,
        val decodingLatencyMs: Long = 0L,
        val renderingLatencyMs: Long = 0L
    )
    
    fun startMonitoring() {
        if (isMonitoring.get()) {
            return
        }
        
        isMonitoring.set(true)
        
        monitorScope.launch {
            while (isMonitoring.get()) {
                updateMetrics()
                delay(1000) // Update every second
            }
        }
        
        Timber.i("Performance monitoring started")
    }
    
    fun stopMonitoring() {
        isMonitoring.set(false)
        Timber.i("Performance monitoring stopped")
    }
    
    private fun updateMetrics() {
        try {
            val currentMetrics = _performanceMetrics.value
            
            val memoryInfo = ActivityManager.MemoryInfo()
            activityManager.getMemoryInfo(memoryInfo)
            
            val runtime = Runtime.getRuntime()
            val usedMemory = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024) // MB
            
            val currentTime = System.currentTimeMillis()
            val timeDiff = currentTime - lastFrameTime
            val fps = if (timeDiff > 0) (frameCount * 1000f) / timeDiff else 0f
            
            val droppedFrameRate = if (frameCount > 0) (droppedFrames.toFloat() / frameCount) * 100f else 0f
            
            val updatedMetrics = currentMetrics.copy(
                fps = fps,
                memoryUsageMB = usedMemory.toFloat(),
                droppedFrameRate = droppedFrameRate
            )
            
            _performanceMetrics.value = updatedMetrics
            
            // Reset counters
            frameCount = 0
            lastFrameTime = currentTime
            droppedFrames = 0
            
            // Log performance warnings
            if (fps < 20f) {
                Timber.w("Low FPS detected: $fps")
            }
            
            if (usedMemory > 200) {
                Timber.w("High memory usage: ${usedMemory}MB")
            }
            
            if (droppedFrameRate > 10f) {
                Timber.w("High dropped frame rate: $droppedFrameRate%")
            }
            
        } catch (e: Exception) {
            Timber.e(e, "Error updating performance metrics")
        }
    }
    
    fun recordFrame() {
        frameCount++
    }
    
    fun recordDroppedFrame() {
        droppedFrames++
    }
    
    fun recordNetworkLatency(latencyMs: Long) {
        val currentMetrics = _performanceMetrics.value
        _performanceMetrics.value = currentMetrics.copy(networkLatencyMs = latencyMs)
    }
    
    fun recordDecodingLatency(latencyMs: Long) {
        val currentMetrics = _performanceMetrics.value
        _performanceMetrics.value = currentMetrics.copy(decodingLatencyMs = latencyMs)
    }
    
    fun recordRenderingLatency(latencyMs: Long) {
        val currentMetrics = _performanceMetrics.value
        _performanceMetrics.value = currentMetrics.copy(renderingLatencyMs = latencyMs)
    }
    
    fun getMemoryInfo(): String {
        val runtime = Runtime.getRuntime()
        val maxMemory = runtime.maxMemory() / (1024 * 1024)
        val totalMemory = runtime.totalMemory() / (1024 * 1024)
        val freeMemory = runtime.freeMemory() / (1024 * 1024)
        val usedMemory = totalMemory - freeMemory
        
        return "Memory: ${usedMemory}MB used / ${maxMemory}MB max"
    }
    
    fun shouldOptimizePerformance(): Boolean {
        val metrics = _performanceMetrics.value
        return metrics.fps < 20f || 
               metrics.memoryUsageMB > 200f || 
               metrics.droppedFrameRate > 15f ||
               metrics.decodingLatencyMs > 50L
    }
    
    fun getOptimizationSuggestions(): List<String> {
        val suggestions = mutableListOf<String>()
        val metrics = _performanceMetrics.value
        
        if (metrics.fps < 20f) {
            suggestions.add("Consider reducing video quality or resolution")
        }
        
        if (metrics.memoryUsageMB > 200f) {
            suggestions.add("High memory usage detected - consider restarting the app")
        }
        
        if (metrics.droppedFrameRate > 15f) {
            suggestions.add("High frame drop rate - check network connection")
        }
        
        if (metrics.networkLatencyMs > 100L) {
            suggestions.add("High network latency - check WiFi connection")
        }
        
        if (metrics.decodingLatencyMs > 50L) {
            suggestions.add("Slow video decoding - device may be overloaded")
        }
        
        return suggestions
    }
}
