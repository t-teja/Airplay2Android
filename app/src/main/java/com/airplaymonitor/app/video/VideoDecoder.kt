package com.airplaymonitor.app.video

import android.media.MediaCodec
import android.media.MediaFormat
import android.view.Surface
import timber.log.Timber
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hardware H.264 decoder that accepts Annex-B access units (start-code delimited).
 */
class VideoDecoder {

    private var mediaCodec: MediaCodec? = null
    private val decoding = AtomicBoolean(false)
    private var outputSurface: Surface? = null
    private var width = 1920
    private var height = 1080
    private var configured = false
    private var decoderThread: Thread? = null

    fun initialize(surface: Surface, width: Int = 1920, height: Int = 1080) {
        outputSurface = surface
        this.width = if (width > 0) width else 1920
        this.height = if (height > 0) height else 1080
        configured = false
        Timber.i("VideoDecoder ready for surface ${this.width}x${this.height}")
    }

    /**
     * Feed a config (SPS/PPS) or VCL frame. Config frames reconfigure the codec.
     */
    fun decodeFrame(frameData: ByteArray, isConfig: Boolean = false, ptsUs: Long = 0L) {
        if (frameData.isEmpty()) return
        try {
            if (isConfig || !configured) {
                configureCodec(frameData)
            }
            if (!configured) return
            queueSample(frameData, ptsUs)
        } catch (e: Exception) {
            Timber.e(e, "decodeFrame error")
            // Attempt recovery
            releaseCodec()
            configured = false
        }
    }

    private fun configureCodec(csd: ByteArray) {
        val surface = outputSurface ?: return
        releaseCodec()

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setByteBuffer("csd-0", ByteBuffer.wrap(csd))
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 2 * 1024 * 1024)
        }

        mediaCodec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
            configure(format, surface, null, 0)
            start()
        }
        decoding.set(true)
        configured = true
        startOutputLoop()
        Timber.i("MediaCodec configured ${width}x${height}, csd=${csd.size} bytes")
    }

    private fun queueSample(data: ByteArray, ptsUs: Long) {
        val codec = mediaCodec ?: return
        val index = codec.dequeueInputBuffer(10_000)
        if (index >= 0) {
            val buffer = codec.getInputBuffer(index) ?: return
            buffer.clear()
            if (data.size > buffer.capacity()) {
                Timber.w("Frame too large for input buffer: ${data.size}")
                return
            }
            buffer.put(data)
            codec.queueInputBuffer(index, 0, data.size, ptsUs, 0)
        }
    }

    private fun startOutputLoop() {
        decoderThread?.interrupt()
        decoderThread = Thread({
            val info = MediaCodec.BufferInfo()
            while (decoding.get()) {
                try {
                    val codec = mediaCodec ?: break
                    val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                    when {
                        outIndex >= 0 -> codec.releaseOutputBuffer(outIndex, true)
                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            Timber.d("Output format: ${codec.outputFormat}")
                        }
                    }
                } catch (e: Exception) {
                    if (decoding.get()) Timber.w(e, "Output loop error")
                    break
                }
            }
        }, "H264Output").also { it.start() }
    }

    fun stop() {
        decoding.set(false)
        releaseCodec()
        Timber.d("VideoDecoder stopped")
    }

    private fun releaseCodec() {
        decoding.set(false)
        try {
            decoderThread?.join(500)
        } catch (_: Exception) {
        }
        decoderThread = null
        try {
            mediaCodec?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaCodec?.release()
        } catch (_: Exception) {
        }
        mediaCodec = null
        configured = false
    }

    fun updateSize(w: Int, h: Int) {
        if (w > 0) width = w
        if (h > 0) height = h
    }
}
