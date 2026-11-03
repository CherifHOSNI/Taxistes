package tn.taxistes.android.net

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response
import okio.Buffer
import tn.taxistes.android.identity.Session
import tn.taxistes.android.integrity.IntegrityTokens
import java.security.MessageDigest

/** Headers every call carries: language, platform and the per-install id (see the API description). */
class CommonHeaders(private val installId: () -> String, private val language: () -> String) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response = chain.proceed(
        chain.request().newBuilder()
            .header("Accept-Language", language())
            .header("X-Client-Platform", "ANDROID")
            .header("X-Install-Id", installId())
            .build(),
    )
}

/**
 * Adds the bearer token on account endpoints, and on new reports when signed in (so the author can find
 * and withdraw them). Never on the `/auth` endpoints: an expired token there would turn the call into a 401.
 */
class Bearer(private val session: Session) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val path = request.url.encodedPath
        val wants = path.startsWith("/api/v1/me") ||
            (request.method == "POST" && (path == "/api/v1/reports" || Attestation.isFlag(path)))
        if (!wants || !session.signedIn) return chain.proceed(request)
        val token = runBlocking { session.accessToken() } ?: return chain.proceed(request)
        return chain.proceed(request.newBuilder().header("Authorization", "Bearer $token").build())
    }
}

/** `X-Play-Integrity` on the write endpoints of §9.10, bound to the exact body through its SHA-256. */
class Attestation(private val tokens: IntegrityTokens) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.method != "POST" || !isAttested(request.url.encodedPath)) return chain.proceed(request)
        val body = Buffer().also { request.body?.writeTo(it) }.readByteArray()
        val token = runBlocking { runCatching { tokens.token(sha256Hex(body)) }.getOrNull() }
            ?: return chain.proceed(request)
        return chain.proceed(request.newBuilder().header("X-Play-Integrity", token).build())
    }

    companion object {
        val ATTESTED = setOf("/api/v1/reports", "/api/v1/auth/device/register", "/api/v1/auth/recover")
        private val FLAG = Regex("^/api/v1/reports/[^/]+/flag$")

        /** `POST /reports/{id}/flag` is attested like a new report (§9.10). */
        fun isFlag(path: String): Boolean = FLAG.matches(path)

        fun isAttested(path: String): Boolean = path in ATTESTED || isFlag(path)

        fun sha256Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
