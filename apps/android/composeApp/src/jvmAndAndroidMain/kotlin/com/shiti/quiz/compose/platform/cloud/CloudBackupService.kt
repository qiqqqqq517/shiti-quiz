package com.shiti.quiz.compose.platform.cloud

import com.shiti.quiz.cloud.webdav.WebDavBackupEntry
import com.shiti.quiz.cloud.webdav.WebDavBackupListLimitException
import com.shiti.quiz.cloud.webdav.WebDavBackupSource
import com.shiti.quiz.cloud.webdav.WebDavClient
import com.shiti.quiz.cloud.webdav.WebDavPaths
import com.shiti.quiz.cloud.webdav.WebDavSettings
import com.shiti.quiz.compose.platform.PlatformServices
import com.shiti.quiz.data.BackupCodec
import com.shiti.quiz.data.BackupPreview
import com.shiti.quiz.data.QuizDatabase
import java.io.File
import java.util.UUID

/** 手机端相同的原子上传、SHA256 下载校验；本地内容恢复由共享事务层执行。 */
class CloudBackupService(
    database: QuizDatabase,
    private val platform: PlatformServices,
    private val createClient: (CloudConnection) -> WebDavClient = { it.client() }
) {
    private val codec = BackupCodec(database, platform.assetRoot)
    private val temporaryRoot = File(platform.assetRoot.parentFile, "cloud-cache").apply { mkdirs() }
    private val connections = CloudConnectionStore(platform)
    @Volatile private var currentTask = CloudBackupTask()

    fun cancel(): Boolean = currentTask.cancel()
    @Synchronized fun newTask(): CloudBackupTask {
        check(!currentTask.isCommitting) { "正在保存本机数据，请等待完成。" }
        currentTask.cancel()
        return CloudBackupTask().also { currentTask = it }
    }

    fun settings(): WebDavSettings = connections.settings()
    fun save(settings: WebDavSettings, password: String) = connections.save(settings, password)
    fun connection(settings: WebDavSettings, password: String): CloudConnection = connections.capture(settings, password)
    fun connection(): CloudConnection = connections.saved()

    fun test(connection: CloudConnection, task: CloudBackupTask = currentTask) = createClient(connection).testConnection(task.cancellation)
    fun createDirectory(connection: CloudConnection, task: CloudBackupTask = currentTask) = createClient(connection).createDirectoryByUserRequest(task.cancellation)

    fun list(connection: CloudConnection = connection(), task: CloudBackupTask = currentTask): List<WebDavBackupEntry> {
        return try { createClient(connection).listBackups(task.cancellation) }
        catch (_: WebDavBackupListLimitException) {
            throw IllegalArgumentException("远端备份数量超过限制，请减少目录中的备份后再查看。")
        }
    }

    fun upload(connection: CloudConnection = connection(), task: CloudBackupTask = currentTask, progress: (Long, Long) -> Unit = { _, _ -> }): WebDavBackupEntry {
        val cancellation = task.cancellation
        cancellation.throwIfCancelled()
        val client = createClient(connection)
        val file = File(temporaryRoot, "${UUID.randomUUID()}.zip")
        val metadataFile = File(temporaryRoot, "${UUID.randomUUID()}.json")
        try {
            file.writeBytes(codec.exportZip())
            cancellation.throwIfCancelled()
            val digest = WebDavClient.hashFile(file, cancellation)
            val now = System.currentTimeMillis()
            val name = WebDavPaths.newBackupName(WebDavBackupSource.WINDOWS, now, platform.appVersion, digest.sha256)
            client.uploadAtomic(file, name, cancellation, progress)
            val preview = codec.preview(file.readBytes())
            val entry = WebDavBackupEntry(name, now, file.length(), "windows", platform.appVersion, digest.sha256,
                preview.bankCount, preview.questionCount, preview.wrongCount > 0, preview.favoriteCount > 0, preview.recordCount > 0)
            metadataFile.writeBytes(entry.toMetadataBytes())
            // 最终备份名本身含摘要；sidecar 失败不影响已验证的备份文件。
            runCatching { client.uploadAtomic(metadataFile, "$name.meta.json", cancellation) }
            platform.saveSetting("webdav.last.success", now.toString())
            return entry
        } finally { file.delete(); metadataFile.delete() }
    }

    fun download(entry: WebDavBackupEntry, connection: CloudConnection = connection(), task: CloudBackupTask = currentTask, progress: (Long, Long) -> Unit = { _, _ -> }): ByteArray {
        val file = File(temporaryRoot, "${UUID.randomUUID()}.zip")
        return try { createClient(connection).download(entry, file, task.cancellation, progress); file.readBytes() }
        finally { file.delete() }
    }

    fun preview(bytes: ByteArray): BackupPreview = codec.preview(bytes)
    fun restore(bytes: ByteArray, replace: Boolean, task: CloudBackupTask = currentTask, onCommitting: () -> Unit = {}): String =
        try { codec.restore(bytes, replace, checkCancelled = task::checkCancelled, beforeCommit = { task.beginCommit(onCommitting) }) }
        finally { task.complete() }
    fun delete(entry: WebDavBackupEntry, connection: CloudConnection, task: CloudBackupTask = currentTask) {
        val client = createClient(connection)
        client.deleteBackup(entry, task.cancellation)
        client.deleteMetadata(entry.fileName, task.cancellation)
    }

    fun pruneOwnBackups(keepCount: Int, keepName: String, connection: CloudConnection = connection(), task: CloudBackupTask = currentTask) {
        require(keepCount in listOf(5, 10, 20))
        val cancellation = task.cancellation
        val client = createClient(connection)
        list(connection, task).filter { it.source == "windows" && it.integrityAvailable }.drop(keepCount)
            .filterNot { it.fileName == keepName }.forEach { entry ->
                cancellation.throwIfCancelled()
                client.deleteBackup(entry, cancellation)
                client.deleteMetadata(entry.fileName, cancellation)
            }
    }
}
