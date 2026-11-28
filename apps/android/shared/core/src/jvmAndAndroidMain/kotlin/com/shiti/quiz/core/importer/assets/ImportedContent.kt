package com.shiti.quiz.importer.assets

import com.shiti.quiz.importer.model.QuestionImage

data class ExtractedImportImage(val marker: String, val image: QuestionImage)

data class ImportedContent(
    val text: String,
    val images: List<ExtractedImportImage> = emptyList(),
    val warnings: List<String> = emptyList(),
    val sourceName: String = ""
)
