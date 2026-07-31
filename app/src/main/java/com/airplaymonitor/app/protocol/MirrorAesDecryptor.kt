package com.airplaymonitor.app.protocol

import timber.log.Timber
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class MirrorAesDecryptor {

    private var aesKey: ByteArray? = null
    private var ecdhSecret: ByteArray? = null
    private var cipher: Cipher? = null
    private var nextDecryptCount = 0
    private val og = ByteArray(16)

    fun setAesKey(aesKey: ByteArray) {
        this.aesKey = aesKey.copyOf(minOf(16, aesKey.size)).copyOf(16)
    }

    fun setEcdhSecret(ecdhSecret: ByteArray) {
        this.ecdhSecret = ecdhSecret.copyOf(minOf(32, ecdhSecret.size)).copyOf(32)
    }

    fun setKeys(aesKey: ByteArray, ecdhSecret: ByteArray) {
        setAesKey(aesKey)
        setEcdhSecret(ecdhSecret)
    }

    fun initForStream(streamConnectionId: Long) {
        val aes = aesKey ?: run {
            Timber.e("AES key missing for stream init")
            return
        }
        val secret = ecdhSecret ?: run {
            Timber.e("ECDH secret missing for stream init")
            return
        }

        val eaeskey = shaHash(aes + secret).copyOf(16)
        val skey = "AirPlayStreamKey$streamConnectionId".toByteArray()
        val siv = "AirPlayStreamIV$streamConnectionId".toByteArray()
        val streamKey = shaHash(skey + eaeskey).copyOf(16)
        val streamIv = shaHash(siv + eaeskey).copyOf(16)

        try {
            cipher = Cipher.getInstance("AES/CTR/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(streamKey, "AES"), IvParameterSpec(streamIv))
            }
            nextDecryptCount = 0
            Timber.i("Mirror AES ready for streamConnectionID=$streamConnectionId")
        } catch (e: Exception) {
            Timber.e(e, "Failed to init mirror AES")
            cipher = null
        }
    }

    fun decrypt(input: ByteArray): ByteArray {
        val c = cipher ?: return input.copyOf()
        val output = ByteArray(input.size)
        var outPos = 0
        var inPos = 0

        if (nextDecryptCount > 0 && inPos < input.size) {
            val n = minOf(nextDecryptCount, input.size - inPos)
            for (i in 0 until n) {
                output[outPos + i] =
                    (input[inPos + i].toInt() xor og[(16 - nextDecryptCount) + i].toInt()).toByte()
            }
            outPos += n
            inPos += n
            nextDecryptCount -= n
        }

        val remaining = input.size - inPos
        val fullBlocks = (remaining / 16) * 16
        if (fullBlocks > 0) {
            val encrypted = c.update(input, inPos, fullBlocks)
            if (encrypted != null) {
                System.arraycopy(encrypted, 0, output, outPos, encrypted.size)
                outPos += encrypted.size
            }
            inPos += fullBlocks
        }

        val rest = input.size - inPos
        if (rest > 0) {
            val pad = ByteArray(16)
            System.arraycopy(input, inPos, pad, 0, rest)
            val dec = c.update(pad) ?: ByteArray(16)
            System.arraycopy(dec, 0, og, 0, minOf(16, dec.size))
            System.arraycopy(dec, 0, output, outPos, rest)
            nextDecryptCount = 16 - rest
        }

        return output
    }

    fun isReady(): Boolean = cipher != null

    private fun shaHash(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-512").digest(data)
}
