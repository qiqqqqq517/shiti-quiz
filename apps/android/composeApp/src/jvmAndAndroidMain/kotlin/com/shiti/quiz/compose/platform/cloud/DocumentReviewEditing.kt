package com.shiti.quiz.compose.platform.cloud

import com.shiti.quiz.compose.importer.ImportedContent

internal data class DocumentReviewText(val questions: String, val answers: String = "")

/** Only a standalone answer heading is a boundary; inline question answers stay untouched. */
internal fun splitDocumentReviewText(text: String): DocumentReviewText {
    val heading = Regex("(?m)^[ \\t]*(?:#{1,6}[ \\t]*)?(?:参考)?答案(?:[与及]?(?:解析|详解))?[ \\t]*[:：]?[ \\t]*\\r?$")
        .find(text)?.takeIf { it.range.first > 0 } ?: return DocumentReviewText(text)
    return DocumentReviewText(text.substring(0, heading.range.first).trimEnd(), text.substring(heading.range.last + 1).trimStart())
}

internal fun joinDocumentReviewText(questions: String, answers: String): String =
    if (answers.isBlank()) questions else questions.trimEnd() + "\n\n参考答案\n\n" + answers.trim()

internal fun moveDocumentReviewImage(content: ImportedContent, marker: String, delta: Int): ImportedContent {
    require(delta in listOf(-1, 1))
    val images = content.images.sortedBy { it.image.order }.toMutableList()
    val from = images.indexOfFirst { it.marker == marker }
    require(from >= 0) { "图片已被移除，请重新核对。" }
    val to = (from + delta).coerceIn(0, images.lastIndex)
    val image = images.removeAt(from)
    images.add(to, image)
    return content.copy(images = images.mapIndexed { order, entry -> entry.copy(image = entry.image.copy(order = order)) })
}

/** Move a marker, never duplicate image bytes or silently select one of duplicate question numbers. */
internal fun bindDocumentReviewImage(content: ImportedContent, marker: String, number: String): ImportedContent {
    require(content.images.any { it.marker == marker }) { "图片已被移除，请重新核对。" }
    val key = number.trim()
    require(key.isNotBlank() && key.length <= 40) { "请填写要绑定的题号。" }
    val text = content.text.replace(marker, "")
    val matches = Regex("(?m)^[ \\t]*(?:第[ \\t]*)?${Regex.escape(key)}(?:[ \\t]*题)?[ \\t]*[.、．)）:：][^\\r\\n]*").findAll(text).toList()
    require(matches.size == 1) { if (matches.isEmpty()) "未找到该题号，请核对正文中的题号。" else "题号重复，请在正文中手动移动图片标记。" }
    val end = matches.single().range.last + 1
    return content.copy(text = text.substring(0, end) + "\n$marker" + text.substring(end))
}
