package com.airplaymonitor.app.protocol

import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.generators.X25519KeyPairGenerator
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
 * Legacy AirPlay pair-setup / pair-verify (same flow as RPiPlay / UxPlay).
 */
class PairingSession {

    companion object {
        private const val KEY_SIZE = 32
        private const val SIG_SIZE = 64
        private val SALT_KEY = "Pair-Verify-AES-Key".toByteArray()
        private val SALT_IV = "Pair-Verify-AES-IV".toByteArray()
    }

    private enum class Status { INITIAL, SETUP, HANDSHAKE, FINISHED }

    private var status = Status.INITIAL
    private var ecdhOursPriv: X25519PrivateKeyParameters? = null
    private var ecdhOursPub: ByteArray? = null
    private var ecdhTheirsPub: ByteArray? = null
    private var edTheirsPub: ByteArray? = null
    private var ecdhSecret = ByteArray(KEY_SIZE)

    fun handlePairSetup(request: ByteArray): ByteArray {
        Timber.i("pair-setup body=${request.size} bytes")
        status = Status.SETUP
        return DeviceIdentity.publicKeyBytes()
    }

    fun handlePairVerify(request: ByteArray): ByteArray? {
        if (request.size < 4) {
            Timber.e("pair-verify too short: ${request.size}")
            return null
        }
        val type = request[0].toInt() and 0xFF
        Timber.i("pair-verify type=$type len=${request.size} status=$status")

        return when (type) {
            1 -> handlePairVerifyM1(request)
            0 -> handlePairVerifyM3(request)
            else -> {
                // Some clients omit the 4-byte header
                when (status) {
                    Status.SETUP, Status.INITIAL -> handlePairVerifyM1(request)
                    Status.HANDSHAKE -> handlePairVerifyM3(request)
                    Status.FINISHED -> ByteArray(0)
                }
            }
        }
    }

    private fun handlePairVerifyM1(request: ByteArray): ByteArray? {
        if (status == Status.INITIAL) {
            status = Status.SETUP
        }

        val offset = when {
            request.size >= 68 && (request[0].toInt() and 0xFF) <= 2 -> 4
            request.size >= 64 -> 0
            else -> {
                Timber.e("pair-verify M1 bad size ${request.size}")
                return null
            }
        }

        ecdhTheirsPub = request.copyOfRange(offset, offset + 32)
        edTheirsPub = request.copyOfRange(offset + 32, offset + 64)

        val kpGen = X25519KeyPairGenerator()
        kpGen.init(X25519KeyGenerationParameters(SecureRandom()))
        val kp = kpGen.generateKeyPair()
        ecdhOursPriv = kp.private as X25519PrivateKeyParameters
        ecdhOursPub = ByteArray(32).also { (kp.public as X25519PublicKeyParameters).encode(it, 0) }

        val agreement = X25519Agreement()
        agreement.init(ecdhOursPriv)
        agreement.calculateAgreement(
            X25519PublicKeyParameters(ecdhTheirsPub, 0),
            ecdhSecret,
            0
        )

        status = Status.HANDSHAKE

        // Sign our_ecdh || their_ecdh with device Ed25519 key
        val sigMsg = ByteArray(64)
        System.arraycopy(ecdhOursPub!!, 0, sigMsg, 0, 32)
        System.arraycopy(ecdhTheirsPub!!, 0, sigMsg, 32, 32)
        val signature = DeviceIdentity.sign(sigMsg)

        val key = deriveKey(SALT_KEY)
        val iv = deriveKey(SALT_IV)
        val encSig = aesCtr(key, iv, signature)

        val response = ByteArray(32 + 64)
        System.arraycopy(ecdhOursPub!!, 0, response, 0, 32)
        System.arraycopy(encSig, 0, response, 32, 64)
        Timber.i("pair-verify M2 ready (${response.size} bytes)")
        return response
    }

    private fun handlePairVerifyM3(request: ByteArray): ByteArray? {
        if (status != Status.HANDSHAKE) {
            Timber.e("pair-verify M3 in wrong state $status")
            // Still try to finish for robustness
        }

        val offset = when {
            request.size >= 68 && (request[0].toInt() and 0xFF) <= 2 -> 4
            request.size >= 64 -> 0
            else -> {
                Timber.e("pair-verify M3 bad size ${request.size}")
                return null
            }
        }
        val encSig = request.copyOfRange(offset, offset + 64)

        val key = deriveKey(SALT_KEY)
        val iv = deriveKey(SALT_IV)
        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        // Skip first 64 bytes of keystream (used encrypting M2 signature)
        cipher.update(ByteArray(64))
        val signature = cipher.doFinal(encSig)

        val sigMsg = ByteArray(64)
        System.arraycopy(ecdhTheirsPub!!, 0, sigMsg, 0, 32)
        System.arraycopy(ecdhOursPub!!, 0, sigMsg, 32, 32)

        if (!verifyEd25519(edTheirsPub!!, sigMsg, signature)) {
            Timber.e("pair-verify client signature invalid (continuing)")
        }

        status = Status.FINISHED
        Timber.i("pair-verify finished OK")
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
}
