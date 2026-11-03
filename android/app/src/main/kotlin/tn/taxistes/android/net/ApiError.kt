package tn.taxistes.android.net

import kotlinx.serialization.json.Json
import retrofit2.Response
import tn.taxistes.api.models.Problem
import java.io.IOException

/**
 * An API failure. [problem] is the RFC 9457 body, whose `detail` the server already translated into the
 * app language; [offline] means the request never got an answer.
 */
class ApiError(val status: Int, val problem: Problem?, val offline: Boolean = false, cause: Throwable? = null) :
    Exception(problem?.detail ?: "HTTP $status", cause) {
    val code: String? get() = problem?.code
}

private val problemJson = Json { ignoreUnknownKeys = true; explicitNulls = false }

/** Runs a generated Retrofit call and returns its body, or throws [ApiError]. */
suspend fun <T> call(request: suspend () -> Response<T>): T {
    val response = try {
        request()
    } catch (e: IOException) {
        throw ApiError(0, null, offline = true, cause = e)
    }
    if (response.isSuccessful) {
        @Suppress("UNCHECKED_CAST")
        return response.body() ?: Unit as T
    }
    val problem = response.errorBody()?.string()?.let { body ->
        runCatching { problemJson.decodeFromString(Problem.serializer(), body) }.getOrNull()
    }
    throw ApiError(response.code(), problem)
}

/** The same error from a raw OkHttp response (binary uploads don't go through Retrofit). */
fun apiErrorOf(status: Int, body: String?): ApiError =
    ApiError(status, body?.let { runCatching { problemJson.decodeFromString(Problem.serializer(), it) }.getOrNull() })
