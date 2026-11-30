package com.shiti.quiz.sync.webdav

import com.shiti.quiz.cloud.webdav.WebDavBackupEntry
import com.shiti.quiz.state.BackupExportSnapshot

/** 恢复前的内容预览，不写入题库。 */
data class WebDavBackupPreview(
    val bankCount: Int,
    val questionCount: Int,
    val includesWrongBook: Boolean = false,
    val includesFavorites: Boolean = false,
    val includesStudyRecords: Boolean = false,
    val source: String = "unknown",
    val appVersion: String = "unknown",
    val message: String = "",
    val canRestore: Boolean = true,
    val canReplaceContent: Boolean = true,
    val wrongCount: Int = 0,
    val favoriteCount: Int = 0,
    val recordCount: Int = 0,
    val assetCount: Int = 0,
    val slashedCount: Int = 0,
    val sourceVersion: Int? = null,
    val sourceKind: String = "unknown",
    val exportedAt: Long? = null
)

/** 在主线程执行数据回调，覆盖恢复保留设备和应用设置。 */
internal class WebDavBackupHooks(
    val previewBackupBytes: (ByteArray) -> WebDavBackupPreview,
    val replaceContentFromBackupBytes: (ByteArray) -> String,
    val exportFullBackupZip: (() -> ByteArray)? = null,
    val importCopyFromBackupBytes: ((String, ByteArray) -> String)? = null,
    internal val exportFullBackupSnapshot: (() -> BackupExportSnapshot)? = null
)

enum class WebDavRestoreMode { IMPORT_COPY, REPLACE_CONTENT_KEEP_SETTINGS }
enum class WebDavTaskKind { TEST_CONNECTION, CREATE_DIRECTORY, LIST, UPLOAD, PREVIEW, DOWNLOAD, RESTORE, DELETE, CLEAN_CACHE }
enum class WebDavTaskStage { RUNNING, CANCELLING, SUCCEEDED, FAILED, CANCELLED }

data class WebDavTaskState(
    val id: String,
    val kind: WebDavTaskKind,
    val stage: WebDavTaskStage = WebDavTaskStage.RUNNING,
    val fileName: String? = null,
    val transferredBytes: Long = 0,
    val totalBytes: Long? = null,
    val message: String = "",
    val startedAt: Long = System.currentTimeMillis()
)

/** 页面读取恢复令牌和摘要，已验证的文件留在 noBackupFilesDir。 */
data class WebDavPreparedRestore(
    val token: String,
    val entry: WebDavBackupEntry,
    val preview: WebDavBackupPreview,
    val expiresAt: Long
)

data class WebDavUploadResult(val entry: WebDavBackupEntry, val metadataPublished: Boolean)
data class WebDavDeleteResult(val fileDeleted: Boolean, val metadataDeleted: Boolean)
