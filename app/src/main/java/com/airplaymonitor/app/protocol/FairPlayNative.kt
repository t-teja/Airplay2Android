package com.airplaymonitor.app.protocol

import timber.log.Timber

object FairPlayNative {
    private var loaded = false

    init {
        try {
            System.loadLibrary("airplayfairplay")
            loaded = true
            Timber.i("FairPlay native library loaded")
        } catch (e: UnsatisfiedLinkError) {
            Timber.e(e, "Failed to load FairPlay native library")
            loaded = false
        }
    }

    fun isAvailable(): Boolean = loaded

    external fun decrypt(message3: ByteArray, ekey: ByteArray): ByteArray?
}
