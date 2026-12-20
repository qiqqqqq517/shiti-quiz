package com.shiti.quiz.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

internal sealed interface QuestionImageDecodeResult {
    data class Success(val bitmap: Bitmap, val fileSizeBytes: Long) : QuestionImageDecodeResult
    data class Failure(val message: String) : QuestionImageDecodeResult
}

internal object QuestionImageDecoder {
    const val PreviewMaxPixels: Long = 1_500_000L
    const val ExpandedMaxPixels: Long = 4_000_000L
    private val decodePermits = Semaphore(permits = 2)

    suspend fun decodeFileBounded(
        path: String,
        targetWidthPx: Int,
        targetHeightPx: Int,
        maxPixels: Long
    ): QuestionImageDecodeResult = decodePermits.withPermit {
        withContext(Dispatchers.IO) {
            decodeFile(path, targetWidthPx, targetHeightPx, maxPixels)
        }
    }

    fun decodeFile(
        path: String,
        targetWidthPx: Int,
        targetHeightPx: Int,
        maxPixels: Long
    ): QuestionImageDecodeResult {
        if (path.isBlank()) return QuestionImageDecodeResult.Failure("图片路径为空。")
        val file = File(path)
        val fileSizeBytes = try {
            if (!file.isFile) return QuestionImageDecodeResult.Failure("图片文件不存在或已被移除。")
            file.length()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: SecurityException) {
            return QuestionImageDecodeResult.Failure("无法访问图片文件。")
        } catch (error: Exception) {
            return QuestionImageDecodeResult.Failure("无法读取图片文件信息。")
        }
        if (fileSizeBytes <= 0L) return QuestionImageDecodeResult.Failure("图片文件为空。")

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            BitmapFactory.decodeFile(path, bounds)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: OutOfMemoryError) {
            return QuestionImageDecodeResult.Failure("图片过大，内存不足。")
        } catch (error: SecurityException) {
            return QuestionImageDecodeResult.Failure("无法访问图片文件。")
        } catch (error: Exception) {
            return QuestionImageDecodeResult.Failure("图片格式不受支持或文件已损坏。")
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return QuestionImageDecodeResult.Failure("图片格式不受支持或文件已损坏。")
        }

        var sampleSize = calculateQuestionImageSampleSize(
            sourceWidth = bounds.outWidth,
            sourceHeight = bounds.outHeight,
            targetWidthPx = targetWidthPx,
            targetHeightPx = targetHeightPx,
            maxPixels = maxPixels
        )
        repeat(MAX_DECODE_ATTEMPTS) {
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
            val bitmap = try {
                BitmapFactory.decodeFile(path, options)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: OutOfMemoryError) {
                null
            } catch (error: SecurityException) {
                return QuestionImageDecodeResult.Failure("无法访问图片文件。")
            } catch (error: Exception) {
                return QuestionImageDecodeResult.Failure("图片解码失败。")
            }
            if (bitmap != null) {
                return QuestionImageDecodeResult.Success(bitmap, fileSizeBytes)
            }
            val nextSample = sampleSize * 2
            if (nextSample <= sampleSize || nextSample > MAX_SAMPLE_SIZE) {
                return QuestionImageDecodeResult.Failure("图片过大或已损坏，暂时无法显示。")
            }
            sampleSize = nextSample
        }
        return QuestionImageDecodeResult.Failure("图片过大或已损坏，暂时无法显示。")
    }

    private const val MAX_DECODE_ATTEMPTS = 4
    private const val MAX_SAMPLE_SIZE = 1 shl 24
}

internal fun calculateQuestionImageSampleSize(
    sourceWidth: Int,
    sourceHeight: Int,
    targetWidthPx: Int,
    targetHeightPx: Int,
    maxPixels: Long
): Int {
    if (sourceWidth <= 0 || sourceHeight <= 0) return 1
    val safeTargetWidth = targetWidthPx.coerceAtLeast(1)
    val safeTargetHeight = targetHeightPx.coerceAtLeast(1)
    val pixelBudget = maxPixels.coerceAtLeast(1L)
    var sample = 1

    while (sample < MAX_SAMPLE_SIZE_FOR_CALCULATION) {
        val next = sample * 2
        val scaledWidth = sourceWidth / next
        val scaledHeight = sourceHeight / next
        if (scaledWidth < safeTargetWidth && scaledHeight < safeTargetHeight) break
        sample = next
    }
    while (sample < MAX_SAMPLE_SIZE_FOR_CALCULATION) {
        if (sampledQuestionImagePixels(sourceWidth, sourceHeight, sample) <= pixelBudget) break
        sample *= 2
    }
    return sample
}

private fun ceilDiv(value: Int, divisor: Int): Int =
    ((value.toLong() + divisor - 1L) / divisor).toInt().coerceAtLeast(1)

private fun sampledQuestionImagePixels(sourceWidth: Int, sourceHeight: Int, sample: Int): Long {
    val width = ceilDiv(sourceWidth, sample).toLong()
    val budget = Long.MAX_VALUE / width
    val height = ceilDiv(sourceHeight, sample).toLong()
    return if (height > budget) Long.MAX_VALUE else width * height
}

private const val MAX_SAMPLE_SIZE_FOR_CALCULATION = 1 shl 24
