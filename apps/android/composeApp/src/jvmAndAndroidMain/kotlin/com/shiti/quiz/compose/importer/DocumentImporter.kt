package com.shiti.quiz.compose.importer

import com.shiti.quiz.importer.assets.DocumentAssetDecoder
import com.shiti.quiz.importer.model.QuestionImage
import java.io.File

/** 连接桌面导入入口和共享文档解析。 */
class DocumentImporter(saveImage: (String, Int, ByteArray) -> QuestionImage) {
    private val decoder = DocumentAssetDecoder(saveImage) { image -> File(image.localPath).delete() }

    fun decode(bytes: ByteArray, fileName: String): ImportedContent = when (val result = decoder.decode(bytes, fileName)) {
        is DocumentAssetDecoder.DecodeResult.Success -> result.content.copy(sourceName = fileName)
        is DocumentAssetDecoder.DecodeResult.Failure -> throw IllegalArgumentException(result.userMessage)
    }
}
