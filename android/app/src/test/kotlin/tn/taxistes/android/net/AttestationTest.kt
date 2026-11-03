package tn.taxistes.android.net

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import tn.taxistes.android.integrity.IntegrityTokens

class AttestationTest {

    private val server = MockWebServer()
    private val hashes = mutableListOf<String>()
    private val tokens = object : IntegrityTokens {
        override suspend fun token(requestHash: String): String {
            hashes += requestHash
            return "token-for-$requestHash"
        }
    }
    private val client = OkHttpClient.Builder().addInterceptor(Attestation(tokens)).build()

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    @Test
    fun aReportCarriesATokenBoundToItsExactBody() = runTest {
        server.enqueue(MockResponse.Builder().code(201).build())
        val body = """{"incidentType":"SMOKING"}"""
        client.newCall(Request.Builder().url(server.url("/api/v1/reports"))
            .post(body.toRequestBody("application/json".toMediaType())).build()).execute().close()

        val expected = Attestation.sha256Hex(body.toByteArray())
        assertEquals(listOf(expected), hashes)
        assertEquals("token-for-$expected", server.takeRequest().headers["X-Play-Integrity"])
    }

    @Test
    fun aFlagIsAttestedToo() = runTest {
        server.enqueue(MockResponse.Builder().code(204).build())
        val body = """{"reason":"SPAM"}"""
        client.newCall(Request.Builder().url(server.url("/api/v1/reports/0b8f3c1e-6f0a-4d39-9f43-2f1d3c0a9b11/flag"))
            .post(body.toRequestBody("application/json".toMediaType())).build()).execute().close()

        val expected = Attestation.sha256Hex(body.toByteArray())
        assertEquals("token-for-$expected", server.takeRequest().headers["X-Play-Integrity"])
        assertEquals(false, Attestation.isAttested("/api/v1/reports/x/flag/more"))
    }

    @Test
    fun readsAreNotAttested() = runTest {
        server.enqueue(MockResponse.Builder().code(200).build())
        client.newCall(Request.Builder().url(server.url("/api/v1/reports?bbox=1,2,3,4")).build()).execute().close()
        assertNull(server.takeRequest().headers["X-Play-Integrity"])
        assertEquals(emptyList<String>(), hashes)
    }

    @Test
    fun sha256IsLowerCaseHex() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Attestation.sha256Hex("abc".toByteArray()))
    }
}
