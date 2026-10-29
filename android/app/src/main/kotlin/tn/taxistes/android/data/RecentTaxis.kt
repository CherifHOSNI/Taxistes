package tn.taxistes.android.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * The last taxi lookups with their answer, kept on this phone only so they can be read again offline
 * (§9.12). Never uploaded anywhere.
 */
class RecentTaxis(context: Context) {

    @Serializable
    data class Entry(val query: String, val label: String, val savedAt: Long, val responseJson: String)

    private val file = File(context.filesDir, "recent-taxis.json")
    private val serializer = ListSerializer(Entry.serializer())
    private val json = Json { ignoreUnknownKeys = true }

    fun all(): List<Entry> = runCatching { json.decodeFromString(serializer, file.readText()) }.getOrDefault(emptyList())

    fun remember(entry: Entry) {
        val list = (listOf(entry) + all().filterNot { it.query == entry.query }).take(MAX)
        file.writeText(json.encodeToString(serializer, list))
    }

    fun clear() {
        file.delete()
    }

    private companion object {
        const val MAX = 10
    }
}
