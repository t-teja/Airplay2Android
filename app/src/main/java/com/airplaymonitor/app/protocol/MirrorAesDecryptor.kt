package com.airplaymonitor.app.protocol

import timber.log.Timber
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-CTR decryptor for AirPlay mirror video payloads.
 * Key derivation matches RPiPlay/UxPlay mirror_buffer.
 */
class MirrorAesDecryptor {

    private var aesKey: ByteArray? = null
    private var ecdhSecret: ByteArray? = null
    private var cipher: Cipher? = null
    private var nextDecryptCount = 0
    private val og = ByteArray(16)

    fun setAesKey(aesKey: ByteArray) {
        this.aesKey = aesKey.copyOf(minOf(16, aesKey.size)).copyOf(16)
        Timber.i("Mirror AES key set (${aesKey.size} bytes)")
    }

    fun setEcdhSecret(ecdhSecret: ByteArray) {
        this.ecdhSecret = ecdhSecret.copyOf(minOf(32, ecdhSecret.size)).copyOf(32)
        Timber.i("Mirror ECDH secret set")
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

        // eaeskey = SHA1(aeskey || ecdh_secret)[0..15]  (RPiPlay uses sha which is SHA1 in crypto.c)
        // Actually looking at mirror_buffer - sha_init/update/final - need to check if SHA1 or SHA512
        // In RPiPlay crypto.c sha is typically SHA512 or SHA1 depending on version.
        // UxPlay/RPiPlay use OpenSSL SHA0/SHA1 style 20-byte for some and the eaeskey only uses 16 bytes.
        // From mirror_buffer.c:
        //   sha_update(ctx, eaeskey, 16); sha_update(ctx, ecdh_secret, 32); sha_final -> eaeskey first 16
        // Looking at crypto.c in RPiPlay...
        val eaeskey = shaHash(aes + secret).copyOf(16)

        val skey = "AirPlayStreamKey$streamConnectionId".toByteArray()
        val siv = "AirPlayStreamIV$streamConnectionId".toByteArray()

        val hash1 = shaHash(skey + eaeskey)
        val hash2 = shaHash(siv + eaeskey)

        val streamKey = hash1.copyOf(16)
        val streamIv = hash2.copyOf(16)

        try {
            cipher = Cipher.getInstance("AES/CTR/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(streamKey, "AES"), IvParameterSpec(streamIv))
            }
            nextDecryptCount = 0
            Timber.i("Mirror AES initialized for streamConnectionID=$streamConnectionId")
        } catch (e: Exception) {
            Timber.e(e, "Failed to init mirror AES")
            cipher = null
        }
    }

    /**
     * Decrypt video payload matching RPiPlay mirror_buffer_decrypt:
     * consume leftover keystream, decrypt full blocks, stash remainder keystream.
     */
    fun decrypt(input: ByteArray): ByteArray {
        val c = cipher ?: return input.copyOf()
        val output = ByteArray(input.size)
        var outPos = 0
        var inPos = 0

        // Consume leftover keystream from previous partial block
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
            // Align CTR to next block boundary if mid-block (aes_ctr_start_fresh_block)
            if (nextDecryptCount != 0) {
                // should not happen after leftover consume
            }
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

    /** RPiPlay/UxPlay use OpenSSL SHA-512 for mirror key derivation. */
    private fun shaHash(data: ByteArray): ByteArray {
        return MessageDigest.getInstance("SHA-512").digest(data)
    }
}
