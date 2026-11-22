package com.shiti.quiz.compose.platform.cloud

import com.shiti.quiz.cloud.mineru.MinerUMode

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
