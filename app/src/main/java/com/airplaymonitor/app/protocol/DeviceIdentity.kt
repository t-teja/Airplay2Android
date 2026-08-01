package com.airplaymonitor.app.protocol

import android.content.Context
import android.util.Base64
import org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator
import org.bouncycastle.crypto.params.Ed25519KeyGenerationParameters
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import timber.log.Timber
import java.security.SecureRandom

/**
 * Long-lived device Ed25519 identity. The public key hex is advertised as
 * AirPlay TXT "pk" and returned from /info and pair-setup — they must match.
 */
object DeviceIdentity {

    private const val PREFS = "airplay_identity"
    private const val KEY_SEED = "ed25519_seed"

    @Volatile
    private var privateKey: Ed25519PrivateKeyParameters? = null

    @Volatile
    private var publicKey: ByteArray? = null

    fun init(context: Context) {
        if (privateKey != null) return
        synchronized(this) {
            if (privateKey != null) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val saved = prefs.getString(KEY_SEED, null)
            val seed = if (saved != null) {
                Base64.decode(saved, Base64.DEFAULT)
            } else {
                val gen = Ed25519KeyPairGenerator()
                gen.init(Ed25519KeyGenerationParameters(SecureRandom()))
                val kp = gen.generateKeyPair()
                val priv = kp.private as Ed25519PrivateKeyParameters
                val encoded = priv.encoded
                prefs.edit().putString(KEY_SEED, Base64.encodeToString(encoded, Base64.NO_WRAP)).apply()
                Timber.i("Generated new AirPlay device identity")
                encoded
            }
            val priv = Ed25519PrivateKeyParameters(seed, 0)
            privateKey = priv
            publicKey = ByteArray(32).also { priv.generatePublicKey().encode(it, 0) }
            Timber.i("Device pk=${publicKeyHex()}")
        }
    }

    fun publicKeyBytes(): ByteArray {
        return publicKey?.copyOf()
            ?: error("DeviceIdentity.init() not called")
    }

    fun publicKeyHex(): String {
        return publicKeyBytes().joinToString("") { b -> "%02x".format(b) }
    }

    fun sign(message: ByteArray): ByteArray {
        val priv = privateKey ?: error("DeviceIdentity.init() not called")
        val signer = Ed25519Signer()
        signer.init(true, priv)
        signer.update(message, 0, message.size)
        return signer.generateSignature()
    }
}
