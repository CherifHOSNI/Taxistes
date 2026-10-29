package tn.taxistes.android.integrity

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.StandardIntegrityManager.PrepareIntegrityTokenRequest
import com.google.android.play.core.integrity.StandardIntegrityManager.StandardIntegrityTokenProvider
import com.google.android.play.core.integrity.StandardIntegrityManager.StandardIntegrityTokenRequest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Attestation of write requests (§9.10). [token] binds a token to one request through `requestHash`, the
 * hex SHA-256 of the exact body bytes sent. The server checks the verdict from Phase 6 on; until then it
 * ignores the header.
 */
interface IntegrityTokens {
    /** Warms the provider up at app start, so the first report does not wait for it. */
    suspend fun prepare() {}

    /** A token for this request hash, or null when attestation is not available (it is then not sent). */
    suspend fun token(requestHash: String): String?
}

/** Debug builds: a fixed token that the backend's test mode accepts. Never shipped in release. */
object FakeIntegrityTokens : IntegrityTokens {
    override suspend fun token(requestHash: String): String = "debug-verdict:$requestHash"
}

/** Google Play Integrity standard requests. Needs the Cloud project linked in Play Console. */
class PlayIntegrityTokens(context: Context, private val cloudProjectNumber: Long) : IntegrityTokens {
    private val manager = IntegrityManagerFactory.createStandard(context.applicationContext)
    private val mutex = Mutex()
    private var provider: StandardIntegrityTokenProvider? = null

    override suspend fun prepare() {
        provider()
    }

    override suspend fun token(requestHash: String): String? {
        if (cloudProjectNumber == 0L) return null
        val request = StandardIntegrityTokenRequest.builder().setRequestHash(requestHash).build()
        return try {
            provider()?.request(request)?.await()?.token()
        } catch (e: Exception) {
            // the provider expires after a while: prepare a new one once
            mutex.withLock { provider = null }
            provider()?.request(request)?.await()?.token()
        }
    }

    private suspend fun provider(): StandardIntegrityTokenProvider? {
        if (cloudProjectNumber == 0L) return null
        return mutex.withLock {
            provider ?: manager.prepareIntegrityToken(
                PrepareIntegrityTokenRequest.builder().setCloudProjectNumber(cloudProjectNumber).build(),
            ).await().also { provider = it }
        }
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}
