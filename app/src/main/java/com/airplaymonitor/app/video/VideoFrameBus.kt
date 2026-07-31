package com.airplaymonitor.app.video

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber

/**
 * In-process bus delivering decoded-ready H.264 access units from the AirPlay
 * mirror stream to the UI / decoder.
 */
object VideoFrameBus {

    data class Frame(
        val data: ByteArray,
        val isConfig: Boolean, // SPS/PPS
        val width: Int = 0,
        val height: Int = 0,
        val ptsUs: Long = 0L
    ) {
        override fun equals(other: Any?) = other is Frame && data.contentEquals(other.data)
        override fun hashCode() = data.contentHashCode()
    }

    private val _frames = MutableSharedFlow<Frame>(
        extraBufferCapacity = 64,
        replay = 0
    )
    val frames: SharedFlow<Frame> = _frames.asSharedFlow()

    private val _streaming = MutableStateFlow(false)
    val streaming: StateFlow<Boolean> = _streaming.asStateFlow()

    private val _resolution = MutableStateFlow(Pair(1920, 1080))
    val resolution: StateFlow<Pair<Int, Int>> = _resolution.asStateFlow()

    fun publish(frame: Frame) {
        if (frame.width > 0 && frame.height > 0) {
            _resolution.value = frame.width to frame.height
        }
        if (!_streaming.value) {
            _streaming.value = true
            Timber.i("Video streaming active ${frame.width}x${frame.height}")
        }
        val emitted = _frames.tryEmit(frame)
        if (!emitted) {
            Timber.w("Video frame dropped (buffer full) size=${frame.data.size}")
        }
    }

    fun stop() {
        _streaming.value = false
        Timber.i("Video streaming stopped")
    }
}
