package tn.taxistes.android.ui.report

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import tn.taxistes.android.net.ApiError
import tn.taxistes.api.models.EvidenceUploadGrant
import java.io.File

class EvidenceTest {

    private val server = MockWebServer()
    private val grant = EvidenceUploadGrant(token = "tok-1", maxFiles = 3)

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    @Test
    fun limitsFollowTheServer() {
        assertTrue(Attachment.tooLong(EvidenceKind.VIDEO, 31_000))
        assertFalse(Attachment.tooLong(EvidenceKind.VIDEO, 30_300))
        assertTrue(Attachment.tooLarge(EvidenceKind.DOCUMENT, 6L * 1024 * 1024))
        // photos are re-encoded and videos transcoded, so their original size doesn't matter
        assertFalse(Attachment.tooLarge(EvidenceKind.PHOTO, 40L * 1024 * 1024))
    }

    @Test
    fun anUploadSendsTheRawBytesWithTheTokenAndNoAccountToken() = runTest {
        server.enqueue(MockResponse.Builder().code(201).body("{}").build())
        val file = File.createTempFile("evidence", ".jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }

        uploadEvidence(OkHttpClient(), server.url("/").toString(), "r-1", grant, PreparedFile(file, "image/jpeg"))

        val request = server.takeRequest()
        assertEquals("/api/v1/reports/r-1/evidence", request.url.encodedPath)
        assertEquals("tok-1", request.headers["X-Evidence-Token"])
        assertEquals("image/jpeg", request.headers["Content-Type"])
        assertNull(request.headers["Authorization"])
        assertEquals(3L, request.bodySize)
    }

    @Test
    fun aRefusalCarriesTheServerMessage() = runTest {
        server.enqueue(MockResponse.Builder().code(409)
            .body("""{"type":"about:blank","title":"Conflict","status":409,"code":"evidence.limit","detail":"Ce signalement a déjà 3 fichiers, le maximum."}""").build())
        val file = File.createTempFile("evidence", ".pdf").apply { writeBytes(byteArrayOf(1)) }
        try {
            uploadEvidence(OkHttpClient(), server.url("/").toString(), "r-1", grant, PreparedFile(file, "application/pdf"))
            fail()
        } catch (e: ApiError) {
            assertEquals(409, e.status)
            assertEquals("evidence.limit", e.code)
        }
    }
}
