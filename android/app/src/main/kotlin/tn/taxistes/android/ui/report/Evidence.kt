package tn.taxistes.android.ui.report

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import tn.taxistes.android.net.ApiError
import tn.taxistes.android.net.apiErrorOf
import java.io.IOException
import java.util.concurrent.TimeUnit
import tn.taxistes.api.models.EvidenceUploadGrant
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max

/** What a passenger can attach to a report (Phase 14). Same limits as the server's defaults. */
enum class EvidenceKind { PHOTO, VIDEO, DOCUMENT }

object EvidenceLimits {
    const val MAX_FILES = 3
    const val MAX_PHOTO_BYTES = 5L * 1024 * 1024
    const val MAX_DOCUMENT_BYTES = 5L * 1024 * 1024
    const val MAX_VIDEO_BYTES = 30L * 1024 * 1024
    const val MAX_VIDEO_MS = 30_000L
    /** A phone that stops at 30 s may write 30.03 s; the server allows the same. */
    const val VIDEO_TOLERANCE_MS = 500L
    const val PHOTO_MAX_SIDE = 2048
    const val VIDEO_HEIGHT = 720
    const val VIDEO_BITRATE = 2_500_000
}

/** A file picked by the passenger. It stays where it is until the report is sent. */
data class Attachment(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val kind: EvidenceKind,
    val name: String,
    val sizeBytes: Long?,
    val durationMs: Long? = null,
    val state: State = State.WAITING,
    val error: String? = null,
) {
    enum class State { WAITING, PREPARING, UPLOADING, SENT, FAILED }

    val tooLong: Boolean get() = tooLong(kind, durationMs)
    val tooLarge: Boolean get() = tooLarge(kind, sizeBytes)

    companion object {
        /** Too long a video is refused at once: nothing would make it fit. */
        fun tooLong(kind: EvidenceKind, durationMs: Long?): Boolean =
            kind == EvidenceKind.VIDEO && (durationMs ?: 0) > EvidenceLimits.MAX_VIDEO_MS + EvidenceLimits.VIDEO_TOLERANCE_MS

        /** PDFs are sent as they are, so their size must already fit (photos and videos are made smaller). */
        fun tooLarge(kind: EvidenceKind, sizeBytes: Long?): Boolean =
            kind == EvidenceKind.DOCUMENT && (sizeBytes ?: 0) > EvidenceLimits.MAX_DOCUMENT_BYTES
    }
}

/** Reads what the picker returned: kind, name, size, and a video's duration. */
fun describeAttachment(context: Context, uri: Uri): Attachment? {
    val type = context.contentResolver.getType(uri) ?: return null
    val kind = when {
        type.startsWith("image/") -> EvidenceKind.PHOTO
        type.startsWith("video/") -> EvidenceKind.VIDEO
        type == "application/pdf" -> EvidenceKind.DOCUMENT
        else -> return null
    }
    var name = uri.lastPathSegment ?: kind.name.lowercase()
    var size: Long? = null
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            c.getString(0)?.let { name = it }
            if (!c.isNull(1)) size = c.getLong(1)
        }
    }
    val duration = if (kind == EvidenceKind.VIDEO) runCatching {
        MediaMetadataRetriever().run {
            try {
                setDataSource(context, uri)
                extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            } finally {
                release()
            }
        }
    }.getOrNull() else null
    return Attachment(uri = uri, kind = kind, name = name, sizeBytes = size, durationMs = duration)
}

/** A file ready to send, in the app's cache. */
data class PreparedFile(val file: File, val mediaType: String)

private val PHOTO_TYPES = setOf("image/jpeg", "image/png", "image/webp", "image/heic", "image/heif")
private val VIDEO_TYPES = setOf("video/mp4", "video/quicktime")

/**
 * The original file whenever it fits, so its metadata (date, GPS position, device) and its fingerprint stay
 * those of the phone that took it: they are part of the evidence. Only a photo over 5 MB is re-encoded (its EXIF
 * copied over) and only a video over 30 MB is re-encoded to 720p.
 */
suspend fun prepareAttachment(context: Context, a: Attachment): PreparedFile = withContext(Dispatchers.IO) {
    val type = context.contentResolver.getType(a.uri)
    val size = a.sizeBytes ?: Long.MAX_VALUE
    when (a.kind) {
        EvidenceKind.PHOTO -> if (type in PHOTO_TYPES && size <= EvidenceLimits.MAX_PHOTO_BYTES) copyOriginal(context, a, type!!)
            else withContext(Dispatchers.Default) { preparePhoto(context, a.uri) }
        EvidenceKind.VIDEO -> if (type in VIDEO_TYPES && size <= EvidenceLimits.MAX_VIDEO_BYTES) copyOriginal(context, a, type!!)
            else prepareVideo(context, a.uri)
        EvidenceKind.DOCUMENT -> copyOriginal(context, a, "application/pdf")
    }
}

/**
 * Photo picker and gallery URIs may hide the GPS position; with ACCESS_MEDIA_LOCATION granted, asking for the
 * original gives it back. Not every URI accepts that request: then the file is read as given.
 */
fun openOriginal(context: Context, uri: Uri): java.io.InputStream {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        runCatching { context.contentResolver.openInputStream(android.provider.MediaStore.setRequireOriginal(uri)) }
            .getOrNull()?.let { return it }
    }
    return context.contentResolver.openInputStream(uri) ?: error("Unreadable file")
}

private fun copyOriginal(context: Context, a: Attachment, type: String): PreparedFile {
    val out = File(context.cacheDir, "evidence-${a.id}")
    openOriginal(context, a.uri).use { input -> out.outputStream().use { input.copyTo(it) } }
    return PreparedFile(out, type)
}

/** EXIF tags carried over when a photo too large has to be re-encoded. */
private val KEPT_EXIF = listOf(
    android.media.ExifInterface.TAG_DATETIME, android.media.ExifInterface.TAG_DATETIME_ORIGINAL,
    android.media.ExifInterface.TAG_DATETIME_DIGITIZED, android.media.ExifInterface.TAG_OFFSET_TIME,
    android.media.ExifInterface.TAG_OFFSET_TIME_ORIGINAL, android.media.ExifInterface.TAG_MAKE,
    android.media.ExifInterface.TAG_MODEL, android.media.ExifInterface.TAG_SOFTWARE,
    android.media.ExifInterface.TAG_GPS_LATITUDE, android.media.ExifInterface.TAG_GPS_LATITUDE_REF,
    android.media.ExifInterface.TAG_GPS_LONGITUDE, android.media.ExifInterface.TAG_GPS_LONGITUDE_REF,
    android.media.ExifInterface.TAG_GPS_ALTITUDE, android.media.ExifInterface.TAG_GPS_ALTITUDE_REF,
    android.media.ExifInterface.TAG_GPS_DATESTAMP, android.media.ExifInterface.TAG_GPS_TIMESTAMP,
    android.media.ExifInterface.TAG_GPS_PROCESSING_METHOD,
)

private fun preparePhoto(context: Context, uri: Uri): PreparedFile {
    val original = runCatching { openOriginal(context, uri).use { android.media.ExifInterface(it) } }.getOrNull()
    val bitmap = decodeUpright(context, uri)
    val out = ByteArrayOutputStream()
    var quality = 88
    do {
        out.reset()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        quality -= 12
    } while (out.size() > EvidenceLimits.MAX_PHOTO_BYTES && quality > 20)
    bitmap.recycle()
    val file = File(context.cacheDir, "evidence-${UUID.randomUUID()}.jpg")
    file.writeBytes(out.toByteArray())
    if (original != null) {
        runCatching {
            val copy = android.media.ExifInterface(file.path)
            KEPT_EXIF.forEach { tag -> original.getAttribute(tag)?.let { copy.setAttribute(tag, it) } }
            // the pixels are already upright
            copy.setAttribute(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL.toString())
            copy.saveAttributes()
        }
    }
    return PreparedFile(file, "image/jpeg")
}

private fun decodeUpright(context: Context, uri: Uri): Bitmap {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        // ImageDecoder applies the EXIF orientation itself
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val side = max(info.size.width, info.size.height)
            if (side > EvidenceLimits.PHOTO_MAX_SIDE) {
                val scale = EvidenceLimits.PHOTO_MAX_SIDE.toFloat() / side
                decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / sample > EvidenceLimits.PHOTO_MAX_SIDE * 2) sample *= 2
    return context.contentResolver.openInputStream(uri)!!.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: error("Unreadable picture")
}

/** Transformer must be driven from a thread with a Looper: the main one. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
private suspend fun prepareVideo(context: Context, uri: Uri): PreparedFile = withContext(Dispatchers.Main) {
    val out = File(context.cacheDir, "evidence-${UUID.randomUUID()}.mp4")
    suspendCancellableCoroutine { cont ->
        val encoder = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(EvidenceLimits.VIDEO_BITRATE).build())
            .build()
        val transformer = Transformer.Builder(context)
            .setLooper(Looper.getMainLooper())
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoder)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    cont.resume(PreparedFile(out, "video/mp4"))
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    out.delete()
                    cont.resumeWithException(exportException)
                }
            })
            .build()
        val item = EditedMediaItem.Builder(MediaItem.fromUri(uri))
            .setEffects(Effects(emptyList(), listOf(Presentation.createForHeight(EvidenceLimits.VIDEO_HEIGHT))))
            .build()
        transformer.start(item, out.path)
        cont.invokeOnCancellation { Handler(Looper.getMainLooper()).post { transformer.cancel(); out.delete() } }
    }
}

/**
 * Sends one prepared file with the upload right returned by the new report. No Authorization header: the
 * token is the only credential, and an expired account token must not get the upload refused.
 */
suspend fun uploadEvidence(http: OkHttpClient, baseUrl: String, reportId: String, grant: EvidenceUploadGrant, file: PreparedFile) =
    withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(baseUrl.trimEnd('/') + "/api/v1/reports/$reportId/evidence")
            .header("X-Evidence-Token", grant.token!!)
            .post(file.file.asRequestBody(file.mediaType.toMediaType()))
            .build()
        val client = http.newBuilder().writeTimeout(2, TimeUnit.MINUTES).readTimeout(2, TimeUnit.MINUTES).build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw apiErrorOf(response.code, response.body.string())
            }
        } catch (e: IOException) {
            throw ApiError(0, null, offline = true, cause = e)
        }
    }
