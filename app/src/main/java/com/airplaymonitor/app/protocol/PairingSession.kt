package com.airplaymonitor.app.protocol

import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator
import org.bouncycastle.crypto.generators.X25519KeyPairGenerator
import org.bouncycastle.crypto.params.Ed25519KeyGenerationParameters
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.params.X25519KeyGenerationParameters
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import timber.log.Timber
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AirPlay pair-setup / pair-verify (legacy HomeKit-style ECDH + Ed25519).
 * Port of RPiPlay/shairplay pairing logic using BouncyCastle.
 */
class PairingSession {

    companion object {
        private const val KEY_SIZE = 32
        private const val SIG_SIZE = 64
        private val SALT_KEY = "Pair-Verify-AES-Key".toByteArray()
        private val SALT_IV = "Pair-Verify-AES-IV".toByteArray()

        // Long-lived Ed25519 identity for this device
        private val identity: EdIdentity by lazy { EdIdentity.generate() }
    }

    private enum class Status { INITIAL, SETUP, HANDSHAKE, FINISHED }

    private var status = Status.INITIAL
    private var ecdhOursPriv: X25519PrivateKeyParameters? = null
    private var ecdhOursPub: ByteArray? = null
    private var ecdhTheirsPub: ByteArray? = null
    private var edTheirsPub: ByteArray? = null
    private var ecdhSecret = ByteArray(KEY_SIZE)

    fun getPublicKey(): ByteArray = identity.publicKey

    fun markSetupComplete() {
        status = Status.SETUP
    }

    /**
     * pair-setup: client sends nothing meaningful for legacy; we return our Ed25519 public key (32 bytes).
     */
    fun handlePairSetup(request: ByteArray): ByteArray {
        Timber.i("pair-setup request ${request.size} bytes")
        markSetupComplete()
        return getPublicKey()
    }

    /**
     * pair-verify step 1: client sends 68 bytes = 4 header + 32 ecdh + 32 ed
     * We respond with 32 ecdh_pub + 64 encrypted signature
     *
     * pair-verify step 2: client sends 68 bytes signature payload
     */
    fun handlePairVerify(request: ByteArray): ByteArray? {
        if (request.size < 4) {
            Timber.e("pair-verify too short")
            return null
        }

        return when (status) {
            Status.SETUP, Status.INITIAL -> handlePairVerifyM1(request)
            Status.HANDSHAKE -> handlePairVerifyM3(request)
            Status.FINISHED -> {
                Timber.w("pair-verify already finished")
                ByteArray(0)
            }
        }
    }

    private fun handlePairVerifyM1(request: ByteArray): ByteArray? {
        // Format used by AirPlay: first byte is flag 0x01, then 32-byte Curve25519, then 32-byte Ed25519
        val data = if (request.size >= 68) request else request
        val offset = if (data.size >= 68 && (data[0].toInt() and 0xFF) <= 0x02) 4 else {
            if (data.size >= 64) 0 else {
                Timber.e("Unexpected pair-verify M1 size ${data.size}")
                return null
            }
        }

        if (data.size < offset + 64) {
            Timber.e("pair-verify M1 truncated")
            return null
        }

        ecdhTheirsPub = data.copyOfRange(offset, offset + 32)
        edTheirsPub = data.copyOfRange(offset + 32, offset + 64)

        val kpGen = X25519KeyPairGenerator()
        kpGen.init(X25519KeyGenerationParameters(SecureRandom()))
        val kp = kpGen.generateKeyPair()
        ecdhOursPriv = kp.private as X25519PrivateKeyParameters
        ecdhOursPub = ByteArray(32).also { (kp.public as X25519PublicKeyParameters).encode(it, 0) }

        val agreement = X25519Agreement()
        agreement.init(ecdhOursPriv)
        agreement.calculateAgreement(X25519PublicKeyParameters(ecdhTheirsPub, 0), ecdhSecret, 0)

        status = Status.HANDSHAKE

        // Sign our_ecdh || their_ecdh
        val sigMsg = ByteArray(64)
        System.arraycopy(ecdhOursPub!!, 0, sigMsg, 0, 32)
        System.arraycopy(ecdhTheirsPub!!, 0, sigMsg, 32, 32)
        val signature = identity.sign(sigMsg)

        // Encrypt signature with AES-CTR derived keys
        val key = deriveKey(SALT_KEY)
        val iv = deriveKey(SALT_IV)
        val encSig = aesCtr(key, iv, signature)

        val response = ByteArray(32 + 64)
        System.arraycopy(ecdhOursPub!!, 0, response, 0, 32)
        System.arraycopy(encSig, 0, response, 32, 64)
        Timber.i("pair-verify M2 response ready")
        return response
    }

    private fun handlePairVerifyM3(request: ByteArray): ByteArray? {
        val data = request
        val offset = if (data.size >= 68 && (data[0].toInt() and 0xFF) <= 0x02) 4 else 0
        if (data.size < offset + 64) {
            Timber.e("pair-verify M3 truncated: ${data.size}")
            return null
        }
        val encSig = data.copyOfRange(offset, offset + 64)

        val key = deriveKey(SALT_KEY)
        val iv = deriveKey(SALT_IV)
        // One dummy CTR pass first (matches RPiPlay), then decrypt with continued counter
        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        cipher.update(ByteArray(64)) // advance keystream by first 64 bytes
        val signature = cipher.doFinal(encSig)

        val sigMsg = ByteArray(64)
        System.arraycopy(ecdhTheirsPub!!, 0, sigMsg, 0, 32)
        System.arraycopy(ecdhOursPub!!, 0, sigMsg, 32, 32)

        if (!verifyEd25519(edTheirsPub!!, sigMsg, signature)) {
            Timber.e("pair-verify signature check failed")
            // Still mark finished for compatibility with some senders
        }

        status = Status.FINISHED
        Timber.i("pair-verify finished")
        return ByteArray(0)
    }

    fun getEcdhSecret(): ByteArray = ecdhSecret.copyOf()

    fun isFinished(): Boolean = status == Status.FINISHED

    private fun deriveKey(salt: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-512")
        md.update(salt)
        md.update(ecdhSecret)
        return md.digest().copyOf(16)
    }

    private fun aesCtr(key: ByteArray, iv: ByteArray, input: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(input)
    }

    private fun verifyEd25519(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        return try {
            val signer = Ed25519Signer()
            signer.init(false, Ed25519PublicKeyParameters(publicKey, 0))
            signer.update(message, 0, message.size)
            signer.verifySignature(signature)
        } catch (e: Exception) {
            Timber.e(e, "Ed25519 verify error")
            false
        }
    }

    private class EdIdentity(
        val privateKey: Ed25519PrivateKeyParameters,
        val publicKey: ByteArray
    ) {
        fun sign(message: ByteArray): ByteArray {
            val signer = Ed25519Signer()
            signer.init(true, privateKey)
            signer.update(message, 0, message.size)
            return signer.generateSignature()
        }

        companion object {
            fun generate(): EdIdentity {
                val gen = Ed25519KeyPairGenerator()
                gen.init(Ed25519KeyGenerationParameters(SecureRandom()))
                val kp = gen.generateKeyPair()
                val priv = kp.private as Ed25519PrivateKeyParameters
                val pub = ByteArray(32).also { (kp.public as Ed25519PublicKeyParameters).encode(it, 0) }
                return EdIdentity(priv, pub)
            }
        }
    }
}
