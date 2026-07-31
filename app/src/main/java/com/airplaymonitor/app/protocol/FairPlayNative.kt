package com.airplaymonitor.app.protocol

import timber.log.Timber

/**
 * JNI bridge to PlayFair (used by RPiPlay/UxPlay) for FairPlay ekey decryption.
 */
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

    /**
     * @param message3 164-byte fp-setup handshake request from the client
     * @param ekey 72-byte encrypted key from SETUP ekey field
     * @return 16-byte AES key, or null on failure
     */
    external fun decrypt(message3: ByteArray, ekey: ByteArray): ByteArray?
}
