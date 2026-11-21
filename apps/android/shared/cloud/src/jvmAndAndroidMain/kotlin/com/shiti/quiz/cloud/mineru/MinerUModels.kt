package com.shiti.quiz.cloud.mineru

enum class MinerUMode {
    FREE,
    PRECISE
}

enum class MinerUModelVersion(val apiValue: String, val displayName: String) {
    PIPELINE("pipeline", "Pipeline"),
    VLM("vlm", "VLM（推荐）")
}

data class MinerUSettings(
    val mode: MinerUMode = MinerUMode.FREE,
    val language: String = "ch",
    val isOcr: Boolean = true,
    val enableTable: Boolean = true,
    val enableFormula: Boolean = true,
    val modelVersion: MinerUModelVersion = MinerUModelVersion.VLM,
    val extraFormats: List<String> = emptyList(),
    val pageRange: String = ""
)

data class MinerUUploadTicket(
    val taskId: String? = null,
    val batchId: String? = null,
    val uploadUrl: String
)

data class MinerUTaskStatus(
    val state: String,
    val resultUrl: String? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val extractedPages: Int = 0,
    val totalPages: Int = 0
)
