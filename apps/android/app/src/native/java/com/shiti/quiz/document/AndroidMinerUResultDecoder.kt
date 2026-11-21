package com.shiti.quiz.document

import android.graphics.BitmapFactory
import com.shiti.quiz.cloud.mineru.MinerUResultDecoder
import com.shiti.quiz.importer.assets.QuestionImportAssetExtractor
import java.io.File

/** 保留 Android 对识别图片的尺寸限制、存储格式和来源路径。 */
internal object AndroidMinerUResultDecoder {
    private const val MAX_IMAGE_PIXELS = 40_000_000L

    fun decodePreciseZip(file: File): MinerUResultDecoder.DecodedResult {
        require(file.isFile) { "精准识别结果不存在。" }
        val imageDir = File(file.parentFile, "${file.nameWithoutExtension}_images").apply { mkdirs() }
        return try {
            MinerUResultDecoder.decodePreciseZip(file) { name, order, bytes ->
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0 ||
                    bounds.outWidth.toLong() * bounds.outHeight > MAX_IMAGE_PIXELS
                ) {
                    null
                } else {
                    QuestionImportAssetExtractor.saveQuestionImage(imageDir, name, order, bytes)
                }
            }
        } catch (error: Throwable) {
            imageDir.deleteRecursively()
            throw error
        }
    }
}
