package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.example.data.model.PendingFile
import com.example.data.model.PendingImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max

object MediaHelper {
    private const val MAX_IMAGE_DIMENSION = 1280
    private const val JPEG_QUALITY = 82
    private const val MAX_FILE_READ_BYTES = 180_000 // ~180 KB safe prompt limit
    private const val IMAGES_DIR = "chat_images"

    private val textExtensions = setOf(
        "txt", "md", "markdown", "csv", "tsv", "json", "xml", "yaml", "yml",
        "html", "htm", "css", "js", "ts", "jsx", "tsx", "kt", "kts", "java",
        "py", "c", "cpp", "h", "hpp", "cs", "go", "rs", "rb", "php", "sql",
        "sh", "bash", "gradle", "properties", "toml", "ini", "cfg", "log", "env"
    )

    suspend fun importAndCompressImage(context: Context, uri: Uri): Result<PendingImage> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                val name = queryDisplayName(context, uri) ?: "image_${System.currentTimeMillis()}.jpg"

                // Measure bounds first to avoid OOM on large camera photos
                val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOptions)
                } ?: error("Cannot open selected image.")

                var sampleSize = 1
                val largest = max(boundsOptions.outWidth, boundsOptions.outHeight)
                if (largest > MAX_IMAGE_DIMENSION) {
                    while (largest / (sampleSize * 2) >= MAX_IMAGE_DIMENSION) {
                        sampleSize *= 2
                    }
                }

                val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val decoded = resolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOptions)
                } ?: error("Cannot decode selected image.")

                val scaled = scaleDownIfNeeded(decoded, MAX_IMAGE_DIMENSION)
                if (scaled !== decoded) decoded.recycle()

                val dir = File(context.filesDir, IMAGES_DIR).apply { mkdirs() }
                val targetFile = File(dir, "img_${UUID.randomUUID()}.jpg")
                FileOutputStream(targetFile).use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                }
                scaled.recycle()

                PendingImage(
                    localPath = targetFile.absolutePath,
                    displayName = name,
                    mimeType = "image/jpeg",
                    sizeBytes = targetFile.length()
                )
            }
        }

    suspend fun encodeImageToDataUrl(localPath: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(localPath)
            if (!file.exists()) return@withContext null
            val bytes = file.readBytes()
            if (bytes.isEmpty()) return@withContext null
            // Re-compress only if unusually big
            val payload = if (bytes.size > 1_200_000) {
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
                val baos = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 70, baos)
                bmp.recycle()
                baos.toByteArray()
            } else {
                bytes
            }
            "data:image/jpeg;base64,${Base64.encodeToString(payload, Base64.NO_WRAP)}"
        }.getOrNull()
    }

    suspend fun readFileAttachment(context: Context, uri: Uri): Result<PendingFile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                val name = queryDisplayName(context, uri) ?: "document"
                val size = queryFileSize(context, uri)
                val mimeType = resolver.getType(uri) ?: "application/octet-stream"
                val ext = name.substringAfterLast('.', "").lowercase()

                val isTextReadable = mimeType.startsWith("text/") ||
                    mimeType.contains("json") ||
                    mimeType.contains("xml") ||
                    mimeType.contains("javascript") ||
                    mimeType.contains("csv") ||
                    ext in textExtensions

                if (isTextReadable) {
                    val content = resolver.openInputStream(uri)?.use { stream ->
                        val buffer = ByteArray(MAX_FILE_READ_BYTES)
                        val readTotal = ByteArrayOutputStream()
                        var total = 0
                        while (total < MAX_FILE_READ_BYTES) {
                            val n = stream.read(buffer, 0, minOf(buffer.size, MAX_FILE_READ_BYTES - total))
                            if (n <= 0) break
                            readTotal.write(buffer, 0, n)
                            total += n
                        }
                        val truncated = stream.read() != -1
                        val text = readTotal.toString(Charsets.UTF_8.name())
                        if (truncated) "$text\n\n[...truncated at ${MAX_FILE_READ_BYTES / 1024} KB]" else text
                    } ?: ""

                    PendingFile(
                        displayName = name,
                        mimeType = mimeType,
                        sizeBytes = size,
                        extractedText = content,
                        isBinaryMetadataOnly = false
                    )
                } else {
                    val readableSize = formatFileSize(size)
                    PendingFile(
                        displayName = name,
                        mimeType = mimeType,
                        sizeBytes = size,
                        extractedText = "[Attached binary file: $name | Type: $mimeType | Size: $readableSize]",
                        isBinaryMetadataOnly = true
                    )
                }
            }
        }

    fun deleteLocalImage(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val file = File(path)
            if (file.exists()) file.delete()
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format("%.1f MB", mb)
            kb >= 1.0 -> String.format("%.1f KB", kb)
            else -> "$bytes B"
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = if (w >= h) maxDim.toFloat() / w else maxDim.toFloat() / h
        return Bitmap.createScaledBitmap(
            bitmap,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }

    private fun queryFileSize(context: Context, uri: Uri): Long {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else 0L
                } ?: 0L
        }.getOrDefault(0L)
    }
}
