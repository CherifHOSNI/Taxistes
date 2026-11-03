package tn.taxistes.android.data

import android.content.Context
import tn.taxistes.android.net.ApiError
import tn.taxistes.android.net.apiJson
import tn.taxistes.android.net.call
import tn.taxistes.api.apis.HelpApi
import tn.taxistes.api.models.RightsDto
import java.io.File

/**
 * The passengers' rights text, kept on disk per language so the page still opens offline. A 404 means the text
 * awaits legal review: the copy is dropped so a withdrawn text is not shown again.
 */
class RightsStore(context: Context, private val api: HelpApi, private val language: () -> String) {
    private val dir = File(context.filesDir, "rights")

    fun cached(): RightsDto? = runCatching {
        apiJson.decodeFromString(RightsDto.serializer(), file().readText())
    }.getOrNull()

    suspend fun refresh(): RightsDto {
        val file = file()
        try {
            return call { api.rights() }.also { rights ->
                dir.mkdirs()
                file.writeText(apiJson.encodeToString(RightsDto.serializer(), rights))
            }
        } catch (e: ApiError) {
            if (e.status == 404) file.delete()
            throw e
        }
    }

    private fun file() = File(dir, "${language()}.json")
}
