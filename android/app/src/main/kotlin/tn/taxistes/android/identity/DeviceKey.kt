package tn.taxistes.android.identity

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.util.Base64
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.UUID

/**
 * The device identity: an EC P-256 key pair that never leaves the Android Keystore (StrongBox when the
 * phone has one, API 28+). Signing in means signing a server nonce with it; no secret crosses the wire.
 */
class DeviceKey private constructor(val alias: String) {

    private val entry: KeyStore.PrivateKeyEntry
        get() = keyStore().getEntry(alias, null) as KeyStore.PrivateKeyEntry

    /** Public part as a JWK, as `POST /auth/device/register` expects it. */
    fun publicJwk(): String {
        val point = (entry.certificate.publicKey as ECPublicKey).w
        return """{"kty":"EC","crv":"P-256","x":"${coordinate(point.affineX)}","y":"${coordinate(point.affineY)}"}"""
    }

    /** base64url DER ECDSA/SHA-256 signature over `"taxistes-auth-v1:" + challenge` (accepted by the server). */
    fun sign(challenge: String): String = signWith(entry.privateKey, challenge)

    fun delete() {
        keyStore().deleteEntry(alias)
    }

    companion object {
        private const val PROVIDER = "AndroidKeyStore"
        private const val PREFIX = "taxistes-device-"
        const val SIGNED_PREFIX = "taxistes-auth-v1:"

        fun existing(alias: String): DeviceKey? =
            if (keyStore().containsAlias(alias)) DeviceKey(alias) else null

        /** A fresh key under a new alias; the caller stores the alias once the server accepted it. */
        fun create(): DeviceKey {
            val alias = PREFIX + UUID.randomUUID()
            try {
                generate(alias, strongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            } catch (e: Exception) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && e is StrongBoxUnavailableException) {
                    generate(alias, strongBox = false)
                } else {
                    throw e
                }
            }
            return DeviceKey(alias)
        }

        internal fun signWith(key: PrivateKey, challenge: String): String {
            val signature = Signature.getInstance("SHA256withECDSA").apply {
                initSign(key)
                update((SIGNED_PREFIX + challenge).toByteArray(Charsets.UTF_8))
            }.sign()
            return base64Url(signature)
        }

        /** A JWK coordinate is the unsigned big-endian value on exactly 32 bytes. */
        internal fun coordinate(value: BigInteger): String {
            val raw = value.toByteArray().let { if (it.size > 32) it.copyOfRange(it.size - 32, it.size) else it }
            return base64Url(ByteArray(32 - raw.size) + raw)
        }

        internal fun base64Url(bytes: ByteArray): String =
            Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

        private fun generate(alias: String, strongBox: Boolean) {
            val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .apply { if (strongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) setIsStrongBoxBacked(true) }
                .build()
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, PROVIDER).apply { initialize(spec) }.generateKeyPair()
        }

        private fun keyStore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }
    }
}
