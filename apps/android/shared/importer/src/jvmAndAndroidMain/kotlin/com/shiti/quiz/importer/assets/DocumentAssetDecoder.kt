package com.shiti.quiz.importer.assets

import com.shiti.quiz.core.util.SafeZipReader
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.parser.ExcelQuestionTableParser
import com.shiti.quiz.importer.parser.QuestionTextNormalizer
import com.shiti.quiz.importer.parser.TextImportDecoder
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.util.Locale
import java.util.zip.ZipInputStream

/** 解析文档和图文位置。图片的解码、保存和清理由调用方提供。 */
class DocumentAssetDecoder(
    private val saveImage: (sourceName: String, order: Int, bytes: ByteArray) -> QuestionImage,
    private val discardImage: (QuestionImage) -> Unit
) {
    sealed class DecodeResult {
        data class Success(val content: ImportedContent) : DecodeResult()
        data class Failure(
            val userMessage: String,
            val technicalMessage: String? = null
        ) : DecodeResult()
    }

    private data class RawZipEntry(
        val name: String,
        val bytes: ByteArray
    )

    private data class PackageRelationship(val type: String, val target: String)

    fun decode(bytes: ByteArray, fileName: String): DecodeResult {
        val saved = mutableListOf<QuestionImage>()
        var retainedPaths = emptySet<String>()
        try {
            val result = decodeContent(bytes, fileName) { name, order, data ->
                saveImage(name, order, data).also(saved::add)
            }
            if (result is DecodeResult.Success) {
                retainedPaths = result.content.images.mapTo(mutableSetOf()) { it.image.localPath }
            }
            return result
        } finally {
            saved.distinctBy { it.localPath }.filterNot { it.localPath in retainedPaths }.forEach { image ->
                runCatching { discardImage(image) }
            }
        }
    }

    private fun decodeContent(
        bytes: ByteArray,
        fileName: String,
        save: (String, Int, ByteArray) -> QuestionImage
    ): DecodeResult {
        if (bytes.isEmpty()) return DecodeResult.Success(ImportedContent(""))
        val lowerName = fileName.lowercase(Locale.ROOT)
        return if (lowerName.endsWith(".docx") || (looksLikeDocx(bytes) && !lowerName.endsWith(".xlsx"))) {
            decodeDocxWithImages(bytes, fileName, save)
        } else if (lowerName.endsWith(".xlsx")) {
            decodeXlsxWithImages(bytes, fileName, save)
        } else {
            val result = TextImportDecoder.decodeDetailed(bytes, fileName).toImportedContentResult()
            if (result is DecodeResult.Success && (lowerName.endsWith(".pdf") || bytes.take(5).toByteArray().toString(Charsets.US_ASCII) == "%PDF-")) {
                result.copy(content = result.content.copy(warnings = result.content.warnings + "PDF 已在本机提取文字；图片、复杂表格及公式布局请对照原文件核对，需要图文识别时使用在线解析。"))
            } else result
        }
    }

    private fun decodeXlsxWithImages(
        bytes: ByteArray,
        fileName: String,
        save: (String, Int, ByteArray) -> QuestionImage
    ): DecodeResult {
        val textFallback = { TextImportDecoder.decodeDetailed(bytes, fileName).toImportedContentResult() }
        val entries = runCatching { readZipEntries(bytes) }.getOrElse { return textFallback() }
        val byPath = entries.associateBy { it.name }
        val markersBySheetRow = mutableMapOf<String, MutableMap<Int, MutableList<String>>>()
        val extracted = mutableListOf<ExtractedImportImage>()
        val locations = mutableMapOf<String, String>()
        val warnings = mutableListOf<String>()

        entries.filter { it.name.matches(Regex("""xl/worksheets/sheet\d+\.xml""")) }.forEach { sheet ->
            val sheetXml = sheet.bytes.toString(Charsets.UTF_8)
            val sheetName = sheet.name.substringAfterLast('/')
            val sheetRelsPath = sheet.name.replaceAfterLast('/', "_rels/$sheetName.rels")
            val sheetRels = parseXlsxRelationships(byPath[sheetRelsPath]?.bytes?.toString(Charsets.UTF_8).orEmpty())
            val drawingIds = Regex("""<(?:\w+:)?drawing\b[^>]*\br:id="([^"]+)"""")
                .findAll(sheetXml).map { it.groupValues[1] }.toList()
            drawingIds.forEach drawingLoop@ { drawingId ->
                val relation = sheetRels[drawingId] ?: return@drawingLoop
                if (!relation.type.endsWith("/drawing")) return@drawingLoop
                val drawingPath = resolveXlsxPart(sheet.name, relation.target) ?: return@drawingLoop
                val drawingXml = byPath[drawingPath]?.bytes?.toString(Charsets.UTF_8) ?: return@drawingLoop
                val drawingName = drawingPath.substringAfterLast('/')
                val drawingRelsPath = drawingPath.replaceAfterLast('/', "_rels/$drawingName.rels")
                val mediaRels = parseXlsxRelationships(byPath[drawingRelsPath]?.bytes?.toString(Charsets.UTF_8).orEmpty())
                val anchors = Regex("""<(?:\w+:)?(?:oneCellAnchor|twoCellAnchor)\b[\s\S]*?</(?:\w+:)?(?:oneCellAnchor|twoCellAnchor)>""")
                    .findAll(drawingXml)
                anchors.forEach anchorLoop@ { match ->
                    val anchor = match.value
                    val row = Regex("""<(?:\w+:)?from>\s*[\s\S]*?<(?:\w+:)?row>(\d+)</(?:\w+:)?row>""")
                        .find(anchor)?.groupValues?.get(1)?.toIntOrNull()?.plus(1)
                    val lastRow = Regex("""<(?:\w+:)?to>\s*[\s\S]*?<(?:\w+:)?row>(\d+)</(?:\w+:)?row>""")
                        .find(anchor)?.groupValues?.get(1)?.toIntOrNull()?.plus(1)
                    val location = "$sheetName 第 ${row ?: "?"} 行"
                    val embed = Regex("""<(?:\w+:)?blip\b[^>]*\br:embed="([^"]+)"""")
                        .find(anchor)?.groupValues?.get(1)
                    if (embed == null) {
                        warnings += "$location：图片未内嵌或使用外部链接，需人工核对"
                        return@anchorLoop
                    }
                    if (row == null || row < 1 || (lastRow != null && lastRow > row)) {
                        warnings += "$location：图片锚点跨行或无效，需人工核对"
                        return@anchorLoop
                    }
                    val mediaRel = mediaRels[embed]
                    val mediaPath = mediaRel?.takeIf { it.type.endsWith("/image") }
                        ?.let { resolveXlsxPart(drawingPath, it.target) }
                    val media = mediaPath?.takeIf { it.startsWith("xl/media/") }?.let(byPath::get)
                    if (media == null || !media.name.lowercase(Locale.ROOT).matches(Regex(""".*\.(png|jpe?g|webp)"""))) {
                        warnings += "$location：图片资源缺失或格式不支持"
                        return@anchorLoop
                    }
                    val marker = QuestionImageMarker.canonical("img_${(extracted.size + 1).toString().padStart(4, '0')}")
                    val image = runCatching {
                        save(media.name.substringAfterLast('/'), extracted.size + 1, media.bytes)
                    }.getOrNull()
                    if (image?.width == null || image.height == null) {
                        warnings += "$location：图片无法解码"
                        return@anchorLoop
                    }
                    extracted += ExtractedImportImage(marker, image)
                    locations[marker] = location
                    markersBySheetRow.getOrPut(sheet.name) { mutableMapOf() }
                        .getOrPut(row) { mutableListOf() }.add(marker)
                }
            }
        }
        if (extracted.isEmpty()) {
            return when (val fallback = textFallback()) {
                is DecodeResult.Success -> fallback.copy(content = fallback.content.copy(warnings = warnings))
                is DecodeResult.Failure -> fallback
            }
        }
        val text = TextImportDecoder.decodeXlsxWithMarkers(bytes, markersBySheetRow) ?: return textFallback()
        val parsedQuestions = ExcelQuestionTableParser.parse(text)
        val attached = extracted.filter { image -> parsedQuestions.any { it.question.contains(image.marker) } }
        extracted.filterNot { it in attached }.forEach {
            warnings += "${locations[it.marker]}：图片未能对应标准表格题目，需人工核对"
        }
        return DecodeResult.Success(ImportedContent(text, attached, warnings))
    }

    private fun parseXlsxRelationships(xml: String): Map<String, PackageRelationship> =
        runCatching { parseRelationships(xml) }.getOrDefault(emptyMap())

    private fun resolveXlsxPart(base: String, target: String): String? {
        if (target.isBlank() || target.contains(':') || target.startsWith("//")) return null
        val raw = if (target.startsWith('/')) target.removePrefix("/") else base.substringBeforeLast('/') + "/" + target
        val parts = mutableListOf<String>()
        raw.replace('\\', '/').split('/').forEach { part ->
            when (part) {
                "", "." -> Unit
                ".." -> if (parts.isEmpty()) return null else parts.removeAt(parts.lastIndex)
                else -> parts += part
            }
        }
        return parts.joinToString("/").takeIf { it.startsWith("xl/") }
    }

    private fun decodeDocxWithImages(
        bytes: ByteArray,
        fileName: String,
        save: (String, Int, ByteArray) -> QuestionImage
    ): DecodeResult {
        val entries = runCatching { readZipEntries(bytes) }.getOrElse { error ->
            return DecodeResult.Failure(
                userMessage = "文件无法读取，可能已损坏。请重新导出或另存为 docx 后再试。",
                technicalMessage = error.message
            )
        }
        val documentXml = entries.firstOrNull { it.name == "word/document.xml" }?.bytes?.toString(Charsets.UTF_8)
            ?: return TextImportDecoder.decodeDetailed(bytes, fileName).toImportedContentResult()
        val relationshipsXml = entries.firstOrNull { it.name == "word/_rels/document.xml.rels" }?.bytes?.toString(Charsets.UTF_8).orEmpty()
        val relationshipTargets = parseRelationships(relationshipsXml)
        val mediaByName = entries
            .filter { it.name.startsWith("word/media/") }
            .associateBy { it.name }

        if (mediaByName.isEmpty()) {
            return TextImportDecoder.decodeDetailed(bytes, fileName).toImportedContentResult()
        }

        val extracted = mutableListOf<ExtractedImportImage>()
        val builder = StringBuilder()
        var order = 0

        val paragraphRegex = Regex("""<w:p\b[\s\S]*?</w:p>""")
        val paragraphMatches = paragraphRegex.findAll(documentXml).toList()
        if (paragraphMatches.isEmpty()) {
            return TextImportDecoder.decodeDetailed(bytes, fileName).toImportedContentResult()
        }

        paragraphMatches.forEach { paragraphMatch ->
            val paragraphXml = paragraphMatch.value
            val paragraphText = TextImportDecoder.extractTextFromWordParagraphXml(paragraphXml) { relationId ->
                val relation = relationshipTargets[relationId] ?: return@extractTextFromWordParagraphXml ""
                val mediaName = normalizeWordTarget(relation.target)
                val imageBytes = mediaByName[mediaName]?.bytes ?: return@extractTextFromWordParagraphXml ""
                order += 1
                val marker = QuestionImageMarker.canonical("img_${order.toString().padStart(4, '0')}")
                val image = save(mediaName.substringAfterLast('/'), order, imageBytes)
                extracted += ExtractedImportImage(marker = marker, image = image)
                " $marker "
            }.trimEnd()
            if (paragraphText.isNotBlank()) {
                builder.append(paragraphText).append('\n')
            }
        }

        val normalized = QuestionTextNormalizer.normalize(builder.toString())
        return if (normalized.isBlank()) {
            TextImportDecoder.decodeDetailed(bytes, fileName).toImportedContentResult()
        } else {
            DecodeResult.Success(ImportedContent(normalized, extracted))
        }
    }

    private fun TextImportDecoder.DecodeResult.toImportedContentResult(): DecodeResult {
        return when (this) {
            is TextImportDecoder.DecodeResult.Success -> DecodeResult.Success(ImportedContent(text))
            is TextImportDecoder.DecodeResult.Failure -> DecodeResult.Failure(userMessage, technicalMessage)
        }
    }

    private fun readZipEntries(bytes: ByteArray): List<RawZipEntry> {
        val maxTotalSize = 50L * 1024 * 1024
        val maxEntrySize = 10L * 1024 * 1024
        val maxEntries = 500
        var totalSize = 0L
        var entryCount = 0
        return buildList {
            ZipInputStream(bytes.inputStream()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    require(entryCount < maxEntries) { "ZIP 包含超过 $maxEntries 个目录或文件条目，已停止导入以避免遗漏内容。" }
                    entryCount++
                    val name = SafeZipReader.normalizeEntryName(entry.name)
                    if (entry.isDirectory) {
                        totalSize += SafeZipReader.drainEntry(
                            zip = zip,
                            entry = entry,
                            maxSize = maxEntrySize,
                            maxTotalRemaining = maxTotalSize - totalSize
                        )
                        continue
                    }
                    val data = SafeZipReader.readEntryBytes(
                        zip = zip,
                        entry = entry,
                        maxSize = maxEntrySize,
                        maxTotalRemaining = maxTotalSize - totalSize
                    )
                    totalSize += data.size
                    add(RawZipEntry(name, data))
                }
            }
        }
    }

    private fun looksLikeDocx(bytes: ByteArray): Boolean {
        return bytes.size >= 4 &&
            bytes[0] == 'P'.code.toByte() &&
            bytes[1] == 'K'.code.toByte() &&
            bytes[2] == 3.toByte() &&
            bytes[3] == 4.toByte()
    }

    private fun parseRelationships(xml: String): Map<String, PackageRelationship> {
        if (xml.isBlank()) return emptyMap()
        val parser = XmlPullParserFactory.newInstance().newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(xml.reader())
        }
        val targets = mutableMapOf<String, PackageRelationship>()
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            require(parser.eventType != XmlPullParser.DOCDECL) { "文档关系文件含不支持的文档类型声明。" }
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "Relationship" &&
                parser.namespace.orEmpty() in listOf("", "http://schemas.openxmlformats.org/package/2006/relationships")) {
                val id = parser.getAttributeValue(null, "Id")
                val target = parser.getAttributeValue(null, "Target")
                val external = parser.getAttributeValue(null, "TargetMode").equals("External", ignoreCase = true)
                if (!id.isNullOrBlank() && !target.isNullOrBlank() && !external) {
                    targets[id] = PackageRelationship(parser.getAttributeValue(null, "Type").orEmpty(), target)
                }
            }
            parser.nextToken()
        }
        return targets
    }

    private fun normalizeWordTarget(target: String): String {
        val clean = target.replace("\\", "/").removePrefix("/")
        return when {
            clean.startsWith("word/") -> clean
            clean.startsWith("media/") -> "word/$clean"
            clean.startsWith("../") -> "word/${clean.removePrefix("../")}".replace("word/word/", "word/")
            else -> "word/$clean"
        }
    }
}
