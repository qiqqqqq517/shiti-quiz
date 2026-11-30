package com.shiti.quiz.cloud.mineru

import com.shiti.quiz.core.util.SafeZipReader
import com.shiti.quiz.importer.assets.ExtractedImportImage
import com.shiti.quiz.importer.assets.QuestionImageMarker
import com.shiti.quiz.importer.model.QuestionImage
import org.json.JSONArray
import java.io.File
import java.net.URLDecoder
import java.util.zip.ZipInputStream

object MinerUResultDecoder {
    data class DecodedResult(
        val importText: String,
        val hasImageReferences: Boolean,
        val images: List<ExtractedImportImage> = emptyList(),
        val notes: List<String> = emptyList()
    )

    fun decodeFreeMarkdown(file: File): DecodedResult {
        require(file.isFile) { "Markdown 识别结果不存在。" }
        require(file.length() <= MAX_MARKDOWN_BYTES) { "Markdown 识别结果过大。" }
        return decodeMarkdown(file.readText(Charsets.UTF_8))
    }

    /** 图片由平台校验并写为新文件。返回 null 时保留缺图提示，解码失败时清理已写的图片。 */
    fun decodePreciseZip(file: File, imageSaver: (String, Int, ByteArray) -> QuestionImage?): DecodedResult =
        decodePreciseZip(file, imageSaver, MAX_TOTAL_BYTES)

    internal fun decodePreciseZip(
        file: File,
        imageSaver: (String, Int, ByteArray) -> QuestionImage?,
        maxTotalBytes: Long
    ): DecodedResult {
        require(maxTotalBytes > 0) { "精准识别结果解压限制必须为正数。" }
        require(file.isFile) { "精准识别结果不存在。" }
        var entryCount = 0
        var markdown: String? = null
        var contentList: String? = null
        var totalBytes = 0L
        val seen = mutableSetOf<String>()
        val extracted = linkedMapOf<String, ExtractedImportImage>()
        val notes = mutableListOf<String>()
        try {
        ZipInputStream(file.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entryCount += 1
                require(entryCount <= MAX_ZIP_ENTRIES) { "精准识别结果包含过多文件。" }
                val safeName = SafeZipReader.normalizeEntryName(entry.name.trimEnd('/'))
                if (entry.isDirectory) {
                    totalBytes += drainEntry(zip, maxTotalBytes - totalBytes)
                    continue
                }
                require(seen.add(safeName)) { "识别 ZIP 包含重复文件：$safeName" }
                val isImage = safeName.substringAfterLast('/').contains(IMAGE_EXTENSION)
                val isText = safeName == "full.md" || safeName.endsWith("/full.md") || safeName.endsWith("content_list.json")
                if (!isImage && !isText) {
                    totalBytes += drainEntry(zip, maxTotalBytes - totalBytes)
                    continue
                }
                val limit = if (isImage) MAX_IMAGE_BYTES else MAX_MARKDOWN_BYTES
                val bytes = SafeZipReader.readEntryBytes(zip, entry, limit, maxTotalBytes - totalBytes)
                totalBytes += bytes.size
                if (safeName == "full.md" || safeName.endsWith("/full.md")) {
                    markdown = bytes.toString(Charsets.UTF_8)
                } else if (safeName.endsWith("content_list.json")) {
                    contentList = bytes.toString(Charsets.UTF_8)
                } else if (isImage) {
                    val order = extracted.size + 1
                    val image = imageSaver(safeName, order, bytes)
                    if (image == null) {
                        notes += "图片 ${safeName.substringAfterLast('/')} 无法解码或尺寸过大，未导入。"
                        continue
                    }
                    extracted[safeName] = ExtractedImportImage(QuestionImageMarker.canonical("img_${order.toString().padStart(4, '0')}"), image)
                }
            }
        }
        val entries = contentList?.let { runCatching { JSONArray(it) }.getOrNull() }
        if (contentList != null && entries == null) notes += "content_list.json 无法读取，已使用 Markdown 正文。"
        val value = markdown?.takeIf { it.isNotBlank() } ?: entries?.let(::contentListMarkdown)
            ?: throw IllegalArgumentException("精准识别结果中没有找到可用正文。")
        val referenced = mutableListOf<String>()
        var hasImageReferences = false
        val replaced = mapMarkdownTextOutsideCode(value) { text ->
            MARKDOWN_IMAGE.replace(text) { match ->
                hasImageReferences = true
                val reference = match.groupValues[2].trim().substringBefore(" \"")
                val asset = resolveImage(reference, extracted)
                if (asset != null) {
                    if (asset.marker !in referenced) referenced += asset.marker
                    asset.marker
                } else {
                    notes += "图片引用未找到文件：${reference.take(100)}"
                    "【图片缺失：请核对】"
                }
            }
        }
        val decoded = decodeMarkdown(replaced)
        val images = extracted.values.sortedBy { referenced.indexOf(it.marker).takeIf { position -> position >= 0 } ?: Int.MAX_VALUE }
            .mapIndexed { index, asset -> asset.copy(image = asset.image.copy(order = index + 1)) }
        return decoded.copy(hasImageReferences = hasImageReferences || images.isNotEmpty(), images = images, notes = notes.distinct())
        } catch (error: Throwable) {
            extracted.values.forEach { File(it.image.localPath).delete() }
            throw error
        }
    }

    private fun resolveImage(reference: String, assets: Map<String, ExtractedImportImage>): ExtractedImportImage? {
        val decoded = runCatching { URLDecoder.decode(reference.replace("+", "%2B"), "UTF-8") }.getOrDefault(reference)
            .removePrefix("./").substringBefore('?').substringBefore('#')
        if (!SafeZipReader.isSafeEntryName(decoded)) return null
        assets[decoded]?.let { return it }
        return assets.filterKeys { it.endsWith("/$decoded") || it.substringAfterLast('/') == decoded.substringAfterLast('/') }
            .values.singleOrNull()
    }

    private fun drainEntry(zip: ZipInputStream, maximum: Long): Long {
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val count = zip.read(buffer)
            if (count < 0) break
            total += count
            require(total <= maximum) { "精准结果 ZIP 解压后超过总大小限制。" }
        }
        return total
    }

    private fun contentListMarkdown(entries: JSONArray): String = buildList {
        for (index in 0 until entries.length()) {
            val item = entries.optJSONObject(index) ?: continue
            val body = item.optString("text").ifBlank { item.optString("table_body") }
            if (body.isNotBlank()) add(body)
            val path = item.optString("img_path")
            if (path.isNotBlank()) add("![]($path)")
            listOf("image_caption", "table_caption", "table_footnote").forEach { key ->
                val captions = item.optJSONArray(key)
                if (captions != null) for (i in 0 until captions.length()) add(captions.optString(i))
            }
        }
    }.joinToString("\n\n")

    fun decodeMarkdown(markdown: String): DecodedResult {
        val normalized = markdown
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        var hasImages = false
        val text = mapMarkdownTextOutsideCode(normalized) { prose ->
            MARKDOWN_IMAGE.replace(prose) { match ->
                hasImages = true
                val alt = match.groupValues.getOrNull(1).orEmpty().trim()
                if (alt.isBlank()) "【图片位置：请在导入前核对】" else "【图片位置：$alt】"
            }
                .lineSequence()
                .map { line ->
                    line
                        .replace(HEADING_PREFIX, "")
                        .replace(BLOCK_QUOTE_PREFIX, "")
                        .replace(UNORDERED_LIST_PREFIX, "")
                }
                .filterNot { line ->
                    val trimmed = line.trim()
                    trimmed.matches(HORIZONTAL_RULE) && !trimmed.all { it == '_' }
                }
                .joinToString("\n")
                .replace(MARKDOWN_LINK) { it.groupValues[1] }
                .replace("**", "")
                .replace(Regex("\n{3,}"), "\n\n")
        }.trim()

        require(text.isNotBlank()) { "识别完成，但没有得到可用文本。" }
        return DecodedResult(importText = text, hasImageReferences = hasImages)
    }

    /** 只清洗正文；代码里的运算符、注释和 Markdown 示例必须逐字保留。 */
    private fun mapMarkdownTextOutsideCode(markdown: String, transform: (String) -> String): String {
        val result = StringBuilder()
        val prose = StringBuilder()
        var fenceCharacter: Char? = null
        var fenceLength = 0
        var start = 0
        fun flushProse() {
            if (prose.isNotEmpty()) {
                result.append(mapMarkdownTextOutsideInlineCode(prose.toString(), transform))
                prose.clear()
            }
        }
        while (start < markdown.length) {
            val newline = markdown.indexOf('\n', start)
            val end = if (newline < 0) markdown.length else newline + 1
            val line = markdown.substring(start, end)
            val fence = CODE_FENCE_LINE.matchEntire(line.removeSuffix("\n").removeSuffix("\r"))
            if (fenceCharacter != null) {
                result.append(line)
                if (fence != null && fence.groupValues[1][0] == fenceCharacter &&
                    fence.groupValues[1].length >= fenceLength && fence.groupValues[2].isBlank()) {
                    fenceCharacter = null
                }
            } else if (fence != null) {
                flushProse()
                fenceCharacter = fence.groupValues[1][0]
                fenceLength = fence.groupValues[1].length
                result.append(line)
            } else {
                prose.append(line)
            }
            start = end
        }
        flushProse()
        return result.toString()
    }

    private fun mapMarkdownTextOutsideInlineCode(text: String, transform: (String) -> String): String {
        val ticks = INLINE_CODE_TICKS.findAll(text).toList()
        var prefix = "\uE000SHITI_CODE:"
        while (prefix in text) prefix += "_"
        val code = mutableListOf<String>()
        val masked = StringBuilder()
        var start = 0
        var index = 0
        while (index < ticks.size) {
            val opening = ticks[index]
            val closingIndex = (index + 1 until ticks.size).firstOrNull { ticks[it].value.length == opening.value.length }
            if (closingIndex == null) {
                index++
                continue
            }
            val end = ticks[closingIndex].range.last + 1
            masked.append(text.substring(start, opening.range.first))
            masked.append(prefix).append(code.size).append('\uE001')
            code += text.substring(opening.range.first, end)
            start = end
            index = closingIndex + 1
        }
        masked.append(text.substring(start))
        // 整段一起清洗，避免把行内代码后的 + / - 误认为新行列表。
        val cleaned = transform(masked.toString())
        return Regex("${Regex.escape(prefix)}(\\d+)\uE001").replace(cleaned) { match ->
            code[match.groupValues[1].toInt()]
        }
    }

    private const val MAX_MARKDOWN_BYTES = 24L * 1024L * 1024L
    private const val MAX_ZIP_ENTRIES = 2_000
    private const val MAX_IMAGE_BYTES = 16L * 1024L * 1024L
    private const val MAX_TOTAL_BYTES = 300L * 1024L * 1024L
    private val IMAGE_EXTENSION = Regex("\\.(png|jpe?g|webp|gif|bmp)$", RegexOption.IGNORE_CASE)
    private val MARKDOWN_IMAGE = Regex("!\\[([^]]*)]\\(([^)]+)\\)")
    private val MARKDOWN_LINK = Regex("(?<!!)\\[([^]]+)]\\(([^)]+)\\)")
    private val HEADING_PREFIX = Regex("^\\s{0,3}#{1,6}\\s+")
    private val BLOCK_QUOTE_PREFIX = Regex("^\\s{0,3}>\\s?")
    private val UNORDERED_LIST_PREFIX = Regex("^\\s{0,3}[-+*]\\s+")
    private val HORIZONTAL_RULE = Regex("^([-*_])(?:\\s*\\1){2,}\\s*$")
    private val CODE_FENCE_LINE = Regex("^ {0,3}(`{3,}|~{3,})(.*)$")
    private val INLINE_CODE_TICKS = Regex("`+")
}
