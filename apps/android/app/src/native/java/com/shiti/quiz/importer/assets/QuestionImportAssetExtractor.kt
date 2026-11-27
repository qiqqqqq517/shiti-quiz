package com.shiti.quiz.importer.assets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.shiti.quiz.importer.parser.AndroidPdfTextSupport
import com.shiti.quiz.importer.model.QuestionImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/** 提供 Android 图片压缩与应用私有目录，文档解析规则由共享核心维护。 */
object QuestionImportAssetExtractor {
    sealed class DecodeResult {
        data class Success(val content: ImportedContent) : DecodeResult()
        data class Failure(
            val userMessage: String,
            val technicalMessage: String? = null
        ) : DecodeResult()
    }

    fun decode(context: Context, bytes: ByteArray, fileName: String): ImportedContent? {
        return (decodeDetailed(context, bytes, fileName) as? DecodeResult.Success)?.content
    }

    fun decodeDetailed(context: Context, bytes: ByteArray, fileName: String): DecodeResult {
        AndroidPdfTextSupport.initialize(context)
        var sessionDir: File? = null
        val decoder = DocumentAssetDecoder(
            saveImage = { name, order, image ->
                val dir = sessionDir ?: File(context.filesDir, "question_assets/import_${UUID.randomUUID()}").apply {
                    check(mkdirs()) { "无法创建导入图片目录。" }
                    sessionDir = this
                }
                saveQuestionImage(dir, name, order, image)
            },
            discardImage = { File(it.localPath).delete() }
        )
        try {
            return when (val result = decoder.decode(bytes, fileName)) {
                is DocumentAssetDecoder.DecodeResult.Success -> DecodeResult.Success(result.content)
                is DocumentAssetDecoder.DecodeResult.Failure -> DecodeResult.Failure(result.userMessage, result.technicalMessage)
            }
        } finally {
            // 删除空目录，保留已成功导入的图片。
            sessionDir?.delete()
        }
    }

    fun saveQuestionImage(
        dir: File,
        sourceName: String,
        order: Int,
        bytes: ByteArray
    ): QuestionImage {
        val lower = sourceName.lowercase(Locale.ROOT)
        val ext = when {
            lower.endsWith(".png") -> "png"
            lower.endsWith(".webp") -> "webp"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "jpg"
            else -> "png"
        }
        val processed = processImageBytes(bytes, ext)
        val outFile = File(dir, "img_${order.toString().padStart(4, '0')}.${processed.extension}")
        val pending = File.createTempFile("import-image-", ".tmp", dir)
        try {
            pending.writeBytes(processed.bytes)
            try {
                Files.move(pending.toPath(), outFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(pending.toPath(), outFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            pending.delete()
        }
        return QuestionImage(
            localPath = outFile.absolutePath,
            sourceName = sourceName,
            order = order,
            width = processed.width,
            height = processed.height,
            sizeBytes = outFile.length()
        )
    }

    private data class ProcessedImage(
        val bytes: ByteArray,
        val extension: String,
        val width: Int?,
        val height: Int?
    )

    private fun processImageBytes(bytes: ByteArray, ext: String): ProcessedImage {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val originalWidth = bounds.outWidth.takeIf { it > 0 }
        val originalHeight = bounds.outHeight.takeIf { it > 0 }
        val maxDimension = max(originalWidth ?: 0, originalHeight ?: 0)

        val shouldKeepOriginal = bytes.size <= 800_000 && maxDimension <= 1400
        if (shouldKeepOriginal || originalWidth == null || originalHeight == null) {
            return ProcessedImage(bytes, ext, originalWidth, originalHeight)
        }

        val targetMax = 1200
        var sampleSize = 1
        while (maxDimension / sampleSize > targetMax * 2) sampleSize *= 2
        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
        } catch (_: OutOfMemoryError) {
            null
        } ?: return ProcessedImage(bytes, ext, originalWidth, originalHeight)

        val scale = targetMax.toFloat() / max(decoded.width, decoded.height).toFloat()
        val scaled = try {
            if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).roundToInt().coerceAtLeast(1),
                    (decoded.height * scale).roundToInt().coerceAtLeast(1),
                    true
                )
            } else {
                decoded
            }
        } catch (_: OutOfMemoryError) {
            decoded.recycle()
            return ProcessedImage(bytes, ext, originalWidth, originalHeight)
        }

        val output = ByteArrayOutputStream()
        val format = if (ext == "png" && decoded.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        val extension = if (format == Bitmap.CompressFormat.PNG) "png" else "jpg"
        val quality = if (format == Bitmap.CompressFormat.PNG) 100 else 88
        scaled.compress(format, quality, output)
        val finalWidth = scaled.width
        val finalHeight = scaled.height
        if (scaled !== decoded) scaled.recycle()
        decoded.recycle()

        return ProcessedImage(
            bytes = output.toByteArray(),
            extension = extension,
            width = finalWidth,
            height = finalHeight
        )
    }
}
