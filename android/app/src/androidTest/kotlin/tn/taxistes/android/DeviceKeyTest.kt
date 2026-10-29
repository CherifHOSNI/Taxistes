package tn.taxistes.android

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import tn.taxistes.android.identity.DeviceKey
import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec

@RunWith(AndroidJUnit4::class)
class DeviceKeyTest {

    @Test
    fun theKeystoreKeySignsWhatTheServerVerifies() {
        val key = DeviceKey.create()
        try {
            val jwk = Json.parseToJsonElement(key.publicJwk()).jsonObject
            assertEquals("EC", jwk["kty"]!!.jsonPrimitive.content)
            assertEquals("P-256", jwk["crv"]!!.jsonPrimitive.content)
            val x = decode(jwk["x"]!!.jsonPrimitive.content)
            val y = decode(jwk["y"]!!.jsonPrimitive.content)
            assertEquals(32, x.size)
            assertEquals(32, y.size)

            // rebuild the public key from the JWK alone, as the server does, and verify a signature
            val params = AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }
                .getParameterSpec(ECParameterSpec::class.java)
            val publicKey = KeyFactory.getInstance("EC")
                .generatePublic(ECPublicKeySpec(ECPoint(BigInteger(1, x), BigInteger(1, y)), params))
            val challenge = "nonce-123"
            val ok = Signature.getInstance("SHA256withECDSA").apply {
                initVerify(publicKey)
                update((DeviceKey.SIGNED_PREFIX + challenge).toByteArray())
            }.verify(decode(key.sign(challenge)))
            assertTrue(ok)
        } finally {
            key.delete()
        }
        assertNull(DeviceKey.existing(key.alias))
    }

    private fun decode(s: String) = Base64.decode(s, Base64.URL_SAFE or Base64.NO_PADDING)
}
