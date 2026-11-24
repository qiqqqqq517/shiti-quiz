package com.shiti.quiz.document

import com.shiti.quiz.cloud.mineru.MinerUMode
import com.shiti.quiz.importer.assets.ExtractedImportImage
import com.shiti.quiz.importer.model.QuestionImage

data class SelectedDocument(
    val fileName: String,
    val localPath: String,
    val sizeBytes: Long,
    val pageCount: Int
)

enum class DocumentTaskStage {
    REQUESTING_UPLOAD,
    UPLOADING,
    QUEUED,
    RUNNING,
    DOWNLOADING,
    READY,
    PAUSED,
    FAILED
}

data class DocumentRecognitionTask(
    val id: String,
    val mode: MinerUMode,
    val fileName: String,
    val localPdfPath: String,
    val sizeBytes: Long,
    val pageCount: Int,
    val pageRange: String,
    val taskId: String? = null,
    val batchId: String? = null,
    val stage: DocumentTaskStage = DocumentTaskStage.REQUESTING_UPLOAD,
    val serviceState: String = "",
    val extractedPages: Int = 0,
    val uploadedBytes: Long = 0,
    val totalPages: Int = 0,
    val rawResultPath: String? = null,
    val resultPath: String? = null,
    val resultSourceUrl: String? = null,
    val hasImageReferences: Boolean = false,
    val message: String = "正在准备识别任务……",
    val errorMessage: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

enum class DocumentImportTarget { QUESTIONS, ANSWERS }

data class DocumentImportDraft(
    val id: String,
    val sourceFileName: String,
    val text: String,
    val hasImageReferences: Boolean,
    val images: List<ExtractedImportImage> = emptyList(),
    val imageAssignments: Map<String, Int> = emptyMap(),
    val target: DocumentImportTarget = DocumentImportTarget.QUESTIONS
)

data class DocumentImageAsset(
    val marker: String,
    val image: QuestionImage,
    val excluded: Boolean = false,
    val targetQuestionIndex: Int? = null
)

val DocumentRecognitionTask.isWorking: Boolean
    get() = stage in setOf(
        DocumentTaskStage.REQUESTING_UPLOAD,
        DocumentTaskStage.UPLOADING,
        DocumentTaskStage.QUEUED,
        DocumentTaskStage.RUNNING,
        DocumentTaskStage.DOWNLOADING
    )
