package com.mknlabs.expensetracker.utils

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Utility for managing profile photo storage and localization.
 * Ensures that network images (Google) and gallery picks are cached locally
 * for instant, offline-ready UI rendering.
 */
object ProfilePhotoManager {

    private const val PHOTO_DIR = "profile_photos"

    /** Upper bound for an animated avatar. A GIF over this is refused before it is saved. */
    internal const val MAX_GIF_BYTES = 500L * 1024L

    /** Result of [savePhoto], so the screen can tell "too large" apart from "failed". */
    sealed interface SaveResult {
        data class Success(val uri: String) : SaveResult
        data object GifTooLarge : SaveResult
        data object Failed : SaveResult
    }

    /**
     * Localizes a photo from any source (URL, Content URI, or local file)
     * into the app's internal private storage.
     *
     * @return The local file URI string if successful, or null. Callers that need
     * to explain a failure should use [savePhoto].
     */
    suspend fun localizePhoto(context: Context, sourceUri: Uri): String? =
        (savePhoto(context, sourceUri) as? SaveResult.Success)?.uri

    /**
     * Same as [localizePhoto], but reports why it failed. A GIF larger than
     * [MAX_GIF_BYTES] returns [SaveResult.GifTooLarge] and leaves no file behind.
     */
    suspend fun savePhoto(context: Context, sourceUri: Uri): SaveResult {
        return withContext(Dispatchers.IO) {
            val directory = File(context.filesDir, PHOTO_DIR).apply {
                if (!exists()) mkdirs()
            }
            val isRemote = sourceUri.scheme == "http" || sourceUri.scheme == "https"
            var connection: HttpURLConnection? = null
            try {
                val remote = if (isRemote) URL(sourceUri.toString()).openConnection() as HttpURLConnection else null
                connection = remote
                val mimeType = remote?.contentType ?: context.contentResolver.getType(sourceUri)
                val extension = resolvePhotoExtension(
                    mimeType = mimeType,
                    sourceUriString = sourceUri.toString()
                )
                val limit = if (extension == "gif") MAX_GIF_BYTES else null

                // A GIF that announces its size up front is refused without a copy.
                val declaredLength = remote?.contentLengthLong ?: -1L
                if (limit != null && declaredLength > limit) {
                    return@withContext SaveResult.GifTooLarge
                }

                val input = remote?.inputStream ?: context.contentResolver.openInputStream(sourceUri)
                ?: return@withContext SaveResult.Failed

                val targetFile = File(directory, "profile_${UUID.randomUUID()}.$extension")
                val copied = input.use { source ->
                    targetFile.outputStream().use { output ->
                        copyWithLimit(source, output, limit)
                    }
                }
                if (!copied) {
                    // Do not keep a half-written or oversized avatar.
                    targetFile.delete()
                    return@withContext SaveResult.GifTooLarge
                }
                SaveResult.Success(Uri.fromFile(targetFile).toString())
            } catch (e: Exception) {
                SaveResult.Failed
            } finally {
                runCatching { connection?.disconnect() }
            }
        }
    }

    /**
     * Copies [input] to [output] and stops at [limit] bytes.
     *
     * @return true when the whole stream fit, false when it went over the limit.
     */
    private fun copyWithLimit(input: InputStream, output: OutputStream, limit: Long?): Boolean {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) return true
            total += read
            if (limit != null && total > limit) return false
            output.write(buffer, 0, read)
        }
    }

    /** Resolves an image file extension from MIME type or URI suffix so GIFs keep `.gif`. */
    internal fun resolvePhotoExtension(mimeType: String?, sourceUriString: String): String {
        val cleanMime = mimeType?.substringBefore(';')?.trim()?.lowercase()
        when (cleanMime) {
            "image/gif" -> return "gif"
            "image/png" -> return "png"
            "image/webp" -> return "webp"
            "image/jpeg", "image/jpg" -> return "jpg"
        }
        val cleanPath = sourceUriString.substringBefore('?').substringBefore('#')
        val ext = cleanPath.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "gif", "png", "webp" -> ext
            else -> "jpg"
        }
    }

    /**
     * Deletes a managed profile photo from internal storage.
     */
    fun deleteManagedPhoto(uriString: String?) {
        if (uriString == null) return

        runCatching {
            val uri = Uri.parse(uriString)
            if (uri.scheme != "file") return

            val file = uri.path?.let(::File) ?: return
            if (file.parentFile?.name == PHOTO_DIR && file.exists()) {
                file.delete()
            }
        }
    }
}
