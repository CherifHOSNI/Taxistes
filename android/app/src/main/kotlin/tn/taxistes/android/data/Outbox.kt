package tn.taxistes.android.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import tn.taxistes.android.TaxistesApp
import tn.taxistes.android.net.ApiError
import tn.taxistes.android.net.apiJson
import tn.taxistes.android.net.call
import tn.taxistes.api.models.CreateReportRequest
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Reports that could not be sent for lack of network (§9.10). They stay on the phone only, and are sent
 * by [OutboxWorker] once a connection is back. The Play Integrity token is requested at that moment by
 * the Attestation interceptor, never when the report is drafted.
 */
class Outbox(private val context: Context) {

    @Serializable
    data class Item(val id: String, val savedAt: Long, val request: CreateReportRequest)

    private val file = File(context.filesDir, "outbox.json")
    private val serializer = ListSerializer(Item.serializer())
    private val mutex = Mutex()

    suspend fun all(): List<Item> = mutex.withLock { read() }

    suspend fun add(request: CreateReportRequest) {
        mutex.withLock { write(read() + Item(UUID.randomUUID().toString(), System.currentTimeMillis(), request)) }
        schedule()
    }

    suspend fun remove(id: String) = mutex.withLock { write(read().filterNot { it.id == id }) }

    fun schedule() {
        val work = OneTimeWorkRequestBuilder<OutboxWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.KEEP, work)
    }

    private fun read(): List<Item> =
        runCatching { apiJson.decodeFromString(serializer, file.readText()) }.getOrDefault(emptyList())

    private fun write(items: List<Item>) {
        if (items.isEmpty()) file.delete() else file.writeText(apiJson.encodeToString(serializer, items))
    }

    companion object {
        const val WORK = "report-outbox"

        /** Worth retrying later: no answer, rate limited, or a server/attestation outage. */
        fun retryable(e: ApiError): Boolean = e.offline || e.status == 429 || e.status >= 500
    }
}

class OutboxWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val c = (applicationContext as TaxistesApp).container
        var retry = false
        for (item in c.outbox.all()) {
            try {
                call { c.reportsApi.create(item.request) }
                c.outbox.remove(item.id)
            } catch (e: ApiError) {
                if (Outbox.retryable(e)) retry = true
                else c.outbox.remove(item.id) // refused for good (validation): resending would fail the same way
            }
        }
        return if (retry) Result.retry() else Result.success()
    }
}
