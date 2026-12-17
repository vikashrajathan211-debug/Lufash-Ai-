package com.example.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import com.example.model.EncodedImage
import com.example.model.ImageAssetMeta
import com.example.model.SupportedImageFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt

private const val MAX_IMAGE_FILE_BYTES = 50L * 1024L * 1024L // 50 MB safety cap

object MediaStorageHelper {

    suspend fun inspectImageAsset(
        context: Context,
        uri: Uri
    ): Result<ImageAssetMeta> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        val sizeBytes = cursor.getLong(sizeIdx)
                        if (sizeBytes <= 0L) error("Selected image file is empty.")
                        if (sizeBytes > MAX_IMAGE_FILE_BYTES) {
                            error("Image file is too large (${sizeBytes / (1024 * 1024)} MB). Maximum allowed size is 50 MB.")
                        }
                    }
                }
            }

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            } ?: error("Unable to open selected image.")

            val resolvedMime = (boundsOpts.outMimeType ?: resolver.getType(uri))?.lowercase()?.trim()
            val format = SupportedImageFormat.fromMimeType(resolvedMime)
                ?: error("Unsupported image format (${resolvedMime ?: "unknown"}). Please upload PNG, JPG, or WEBP.")

            val w = boundsOpts.outWidth
            val h = boundsOpts.outHeight
            require(w > 0 && h > 0) { "Image dimensions could not be decoded." }

            ImageAssetMeta(
                uri = uri,
                widthPx = w,
                heightPx = h,
                mimeType = format.mimeType,
                formatLabel = format.shortLabel
            )
        }
    }

    suspend fun decodeUriToBitmap(
        context: Context,
        uri: Uri,
        maxDimension: Int = 768
    ): Bitmap? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val origW = boundsOpts.outWidth
        val origH = boundsOpts.outHeight
        if (origW <= 0 || origH <= 0) return@withContext null

        var sampleSize = 1
        val maxOrig = max(origW, origH)
        while (maxOrig / sampleSize > maxDimension * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = try {
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        } catch (_: OutOfMemoryError) {
            // Fallback with stronger downsampling for very large images
            val fallbackOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize * 2
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, fallbackOpts)
            }
        } ?: return@withContext null

        val currentMax = max(decoded.width, decoded.height)
        if (currentMax <= maxDimension) return@withContext decoded

        val scale = maxDimension.toFloat() / currentMax.toFloat()
        val targetW = (decoded.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (decoded.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
        if (scaled !== decoded) decoded.recycle()
        scaled
    }

    suspend fun encodeUriToBase64(
        context: Context,
        uri: Uri,
        preferredMimeType: String? = null,
        maxDimension: Int = 1280,
        quality: Int = 88
    ): EncodedImage? = withContext(Dispatchers.IO) {
        val detectedMime = preferredMimeType ?: context.contentResolver.getType(uri)
        val format = SupportedImageFormat.fromMimeType(detectedMime) ?: SupportedImageFormat.JPEG
        val bitmap = decodeUriToBitmap(context, uri, maxDimension) ?: return@withContext null
        try {
            val out = ByteArrayOutputStream()
            val compressFormat = when (format) {
                SupportedImageFormat.PNG -> Bitmap.CompressFormat.PNG
                SupportedImageFormat.WEBP -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Bitmap.CompressFormat.WEBP_LOSSY
                    } else {
                        @Suppress("DEPRECATION")
                        Bitmap.CompressFormat.WEBP
                    }
                }
                SupportedImageFormat.JPEG -> Bitmap.CompressFormat.JPEG
            }
            bitmap.compress(compressFormat, quality, out)
            val bytes = out.toByteArray()
            EncodedImage(
                base64 = Base64.encodeToString(bytes, Base64.NO_WRAP),
                mimeType = format.mimeType
            )
        } finally {
            bitmap.recycle()
        }
    }

    fun getAppVideosDir(context: Context): File {
        val dir = File(context.filesDir, "videos")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    suspend fun saveVideoStreamToAppStorage(
        context: Context,
        jobId: String,
        inputStream: InputStream
    ): File = withContext(Dispatchers.IO) {
        val targetFile = File(getAppVideosDir(context), "$jobId.mp4")
        targetFile.outputStream().use { out ->
            inputStream.copyTo(out, bufferSize = 32 * 1024)
        }
        targetFile
    }

    fun deleteLocalVideo(localFilePath: String?) {
        if (localFilePath.isNullOrBlank()) return
        runCatching {
            val file = File(localFilePath)
            if (file.exists()) file.delete()
        }
    }

    suspend fun exportVideoToGallery(
        context: Context,
        sourceFile: File,
        displayTitle: String
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourceFile.exists() && sourceFile.length() > 0L) {
                "Video file is not available locally yet."
            }
            val safeName = displayTitle
                .replace(Regex("[^a-zA-Z0-9_\\- ]"), "")
                .trim()
                .ifBlank { "LufashAI_Video" }
                .take(48)
                .replace(' ', '_') + "_${System.currentTimeMillis()}.mp4"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, safeName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(
                        MediaStore.Video.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_MOVIES}/LufashAI"
                    )
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Failed to create MediaStore entry for video download.")
                resolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(out, bufferSize = 32 * 1024)
                    }
                } ?: error("Unable to open MediaStore output stream.")

                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } else {
                val moviesDir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                    ?: getAppVideosDir(context)
                if (!moviesDir.exists()) moviesDir.mkdirs()
                val dest = File(moviesDir, safeName)
                sourceFile.copyTo(dest, overwrite = true)
                Uri.fromFile(dest)
            }
        }
    }
}
