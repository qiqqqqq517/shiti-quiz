package com.shiti.quiz.state

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.runtime.snapshots.Snapshot
import com.shiti.quiz.importer.model.*
import com.shiti.quiz.core.util.SafeZipReader
import com.shiti.quiz.data.AndroidQuizStorage
import com.shiti.quiz.data.AndroidSettingsStore
import com.shiti.quiz.data.BankImportData
import com.shiti.quiz.data.BackupQuestionTypeError
import com.shiti.quiz.state.QuizRepository.JsonImportPreview
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Immutable caller-thread snapshot consumed by the background ZIP encoder. */
internal data class BackupExportSnapshot(
    val kind: String,
    val selectedBanks: List<QuizBank>,
    val includeWrongBook: Boolean,
    val includeSlashedQuestions: Boolean,
    val includeFavorites: Boolean,
    val includeStudyRecords: Boolean,
    val activeBankId: String?,
    val wrongBook: List<WrongQuestionEntry>,
    val slashedQuestions: List<SlashedQuestionEntry>,
    val favoriteQuestions: List<FavoriteQuestionEntry>,
    val studyRecords: List<StudyRecord>,
    val practiceSequentialProgress: Map<String, Int>,
    val practiceReciteSequentialProgress: Map<String, Int>,
    val settings: Map<String, String>,
    val assetLease: BackupExportAssetLease
)

internal class BackupExportAssetLease internal constructor(private val paths: Set<String>) : AutoCloseable {
    private val closed = AtomicBoolean(false)
    override fun close() {
        if (closed.compareAndSet(false, true)) BackupExportAssetLeaseRegistry.release(paths)
    }
}

internal object BackupExportAssetLeaseRegistry {
    private val references = mutableMapOf<String, Int>()
    private val pendingDeletes = mutableSetOf<String>()

    @Synchronized
    fun acquire(paths: Collection<String>): BackupExportAssetLease {
        val normalized = paths.asSequence().filter { it.isNotBlank() }.map(::normalize).toSet()
        normalized.forEach { references[it] = (references[it] ?: 0) + 1 }
        return BackupExportAssetLease(normalized)
    }

    @Synchronized
    fun deferDeleteOrDelete(file: File): Boolean {
        val path = normalize(file.absolutePath)
        if ((references[path] ?: 0) > 0) {
            pendingDeletes += path
            return true
        }
        return !file.exists() || file.delete()
    }

    @Synchronized
    internal fun release(paths: Set<String>) {
        paths.forEach { path ->
            val remaining = (references[path] ?: 0) - 1
            if (remaining > 0) {
                references[path] = remaining
            } else {
                references.remove(path)
                if (pendingDeletes.remove(path)) {
                    val file = File(path)
                    if (file.exists()) file.delete()
                }
            }
        }
    }

    private fun normalize(path: String): String =
        runCatching { File(path).canonicalPath }.getOrElse { File(path).absoluteFile.normalize().path }
}

/** Coordinates durable content transactions without owning settings, UI or study sessions. */
internal class QuizBackupManager(
    private val host: QuizBackupHost,
    private val contentCodec: QuizContentCodec
) : QuizBackupHost by host {
    fun exportBanksBackupJson(bankIds: Set<String>): String {
        val selectedBanks = banks.filter { bankIds.contains(it.id) }
        return buildBackupJson(
            kind = "shiti_quiz_selected_banks",
            selectedBanks = selectedBanks,
            includeWrongBook = false,
            includeSlashedQuestions = false,
            includeFavorites = false,
            includeStudyRecords = false,
            assetMapping = null
        ).toString(2)
    }

    fun exportFullBackupJson(): String {
        return buildBackupJson(
            kind = "shiti_quiz_full_backup",
            selectedBanks = banks,
            includeWrongBook = true,
            includeSlashedQuestions = true,
            includeFavorites = true,
            includeStudyRecords = true,
            assetMapping = null
        ).toString(2)
    }

    fun exportBanksBackupZip(bankIds: Set<String>): ByteArray {
        val selectedBanks = banks.filter { bankIds.contains(it.id) }
        return buildBackupZip(
            kind = "shiti_quiz_selected_banks",
            selectedBanks = selectedBanks,
            includeWrongBook = false,
            includeSlashedQuestions = false,
            includeFavorites = false,
            includeStudyRecords = false
        )
    }

    fun exportFullBackupZip(): ByteArray {
        return buildBackupZip(
            kind = "shiti_quiz_full_backup",
            selectedBanks = banks,
            includeWrongBook = true,
            includeSlashedQuestions = true,
            includeFavorites = true,
            includeStudyRecords = true
        )
    }

    /** Capture all mutable repository state on its UI owner before background compression. */
    fun snapshotFullBackupExport(): BackupExportSnapshot = captureBackupExportSnapshot(
        kind = "shiti_quiz_full_backup",
        selectedBanks = banks,
        includeWrongBook = true,
        includeSlashedQuestions = true,
        includeFavorites = true,
        includeStudyRecords = true
    )

    fun snapshotBanksBackupExport(bankIds: Set<String>): BackupExportSnapshot = captureBackupExportSnapshot(
        kind = "shiti_quiz_selected_banks",
        selectedBanks = banks.filter { it.id in bankIds },
        includeWrongBook = false,
        includeSlashedQuestions = false,
        includeFavorites = false,
        includeStudyRecords = false
    )

    /** Flushes durable writes and encodes only the already-captured immutable snapshot. */
    fun encodeBackupExport(snapshot: BackupExportSnapshot): ByteArray {
        appContext?.let { context ->
            check(AndroidQuizStorage.open(context).flush()) { "本地数据尚未保存，请重试保存后再导出备份。" }
        }
        return buildBackupZip(
            kind = snapshot.kind,
            selectedBanks = snapshot.selectedBanks,
            includeWrongBook = snapshot.includeWrongBook,
            includeSlashedQuestions = snapshot.includeSlashedQuestions,
            includeFavorites = snapshot.includeFavorites,
            includeStudyRecords = snapshot.includeStudyRecords,
            backupSnapshot = snapshot
        )
    }

    private fun captureBackupExportSnapshot(
        kind: String,
        selectedBanks: List<QuizBank>,
        includeWrongBook: Boolean,
        includeSlashedQuestions: Boolean,
        includeFavorites: Boolean,
        includeStudyRecords: Boolean
    ): BackupExportSnapshot {
        val frozenBanks = selectedBanks.map { bank ->
            bank.copy(questions = bank.questions.map { it.snapshotForBackup() })
        }
        val frozenWrongBook = if (includeWrongBook) wrongBook.map { it.copy(
            question = it.question.snapshotForBackup(), lastAnswer = it.lastAnswer.toList()
        ) } else emptyList()
        val frozenFavorites = if (includeFavorites) favoriteQuestions.map { it.copy(
            question = it.question.snapshotForBackup()
        ) } else emptyList()
        val frozenRecords = if (includeStudyRecords) studyRecords.map { record -> record.copy(
            questionResults = record.questionResults.map { result -> result.copy(
                question = result.question.snapshotForBackup(),
                userAnswer = result.userAnswer.toList(),
                userBlankAnswers = result.userBlankAnswers.toList()
            ) }
        ) } else emptyList()
        val assetPaths = buildList {
            frozenBanks.forEach { bank -> bank.questions.forEach { question -> addAll(question.images.map { it.localPath }) } }
            frozenWrongBook.forEach { addAll(it.question.images.map { image -> image.localPath }) }
            frozenFavorites.forEach { addAll(it.question.images.map { image -> image.localPath }) }
            frozenRecords.forEach { record -> record.questionResults.forEach { result ->
                addAll(result.question.images.map { image -> image.localPath })
            } }
        }
        return BackupExportSnapshot(
            kind = kind,
            selectedBanks = frozenBanks,
            includeWrongBook = includeWrongBook,
            includeSlashedQuestions = includeSlashedQuestions,
            includeFavorites = includeFavorites,
            includeStudyRecords = includeStudyRecords,
            activeBankId = activeBankId,
            wrongBook = frozenWrongBook,
            slashedQuestions = if (includeSlashedQuestions) slashedQuestions.toList() else emptyList(),
            favoriteQuestions = frozenFavorites,
            studyRecords = frozenRecords,
            practiceSequentialProgress = if (includeStudyRecords) practiceSequentialProgress.toMap() else emptyMap(),
            practiceReciteSequentialProgress = if (includeStudyRecords) practiceReciteSequentialProgress.toMap() else emptyMap(),
            settings = if (includeStudyRecords) backupSettings().toMap() else emptyMap(),
            assetLease = BackupExportAssetLeaseRegistry.acquire(assetPaths)
        )
    }

    private fun Question.snapshotForBackup(): Question = copy(
        options = options.map { it.copy() },
        answer = answer.toList(),
        blankAnswers = blankAnswers.map { it.toList() },
        clozeItems = clozeItems.map { item -> item.copy(options = item.options.map { it.copy() }) },
        subQuestions = subQuestions.map { sub -> sub.copy(
            options = sub.options.map { it.copy() },
            answer = sub.answer.toList(),
            blankAnswers = sub.blankAnswers.map { it.toList() }
        ) },
        images = images.map { it.copy() },
        knowledgePoints = knowledgePoints.toList(),
        tags = tags.toList(),
        warnings = warnings.toList(),
        inkStrokes = inkStrokes.map { stroke -> stroke.copy(points = stroke.points.map { it.copy() }) }
    )

    /** Throws IllegalArgumentException for unsafe, unsupported or lossy input; has no side effects. */
    fun previewBackupBytes(bytes: ByteArray): BackupContentPreview = readValidatedBackup(bytes).preview

    /** Call on the repository's owning (UI) thread, with no concurrent content edits. */
    fun replaceContentFromBackupBytes(bytes: ByteArray): String {
        val context = appContext ?: return "恢复失败：原生仓库尚未初始化。"
        val incoming = runCatching { readValidatedBackup(bytes) }
            .getOrElse { return "恢复失败：${it.message ?: "备份不安全或数据损坏"}。" }
        val previous = currentBackupContent()
        val restorePracticeMetadata = capturePracticeRestoreMetadata()
        val prefs = AndroidQuizStorage.open(context).values()
        val previousPreferences = contentPreferenceKeys.associateWith { key -> prefs.getString(key, null) }
        val safetyDir = File(context.noBackupFilesDir, "cloud_restore_safety")
        val pending = File(safetyDir, "pending.json")
        val assetDir = File(context.filesDir, "question_assets/cloud_restore_${UUID.randomUUID()}")
        var journalWritten = false
        var persistenceAttempted = false
        try {
            check(!pending.exists()) { "存在未完成恢复，请重启应用完成本地回滚" }
            check(safetyDir.isDirectory || safetyDir.mkdirs()) { "无法创建安全备份目录" }
            // Unlike the append importer, verify that the safety ZIP itself loses nothing.
            val localFiles = contentQuestions(previous).flatMap { it.images }.map { File(it.localPath) }
                .filter { it.isFile }.distinctBy { it.absolutePath }
            check(localFiles.all { it.length() in 1..BACKUP_ENTRY_LIMIT.toLong() } &&
                localFiles.sumOf { it.length() } <= BACKUP_TOTAL_LIMIT) { "本地资产超过安全备份限制" }
            val safetyBytes = exportFullBackupZip()
            val safety = readValidatedBackup(safetyBytes)
            check(safety.preview.bankCount == previous.banks.size &&
                safety.preview.questionCount == previous.banks.sumOf { it.questions.size } &&
                safety.preview.wrongCount == previous.wrong.size &&
                safety.preview.favoriteCount == previous.favorites.size &&
                safety.preview.recordCount == previous.records.size &&
                safety.preview.slashedCount == previous.slashed.size) { "本地安全备份不完整" }
            val originalQuestions = contentQuestions(previous)
            val safetyQuestions = contentQuestions(safety.content)
            check(originalQuestions.size == safetyQuestions.size) { "安全备份记录明细不完整" }
            originalQuestions.zip(safetyQuestions).forEach { (original, saved) ->
                check(original.images.size == saved.images.size) { "安全备份图片不完整" }
                original.images.zip(saved.images).forEach { (image, savedImage) ->
                    val file = File(image.localPath)
                    if (file.isFile) check(safety.assets[savedImage.localPath]?.contentEquals(file.readBytes()) == true) {
                        "安全备份资产内容不一致"
                    }
                }
            }
            pruneCloudRestoreSafety(safetyDir, keep = 2)
            val token = "${System.currentTimeMillis()}_${UUID.randomUUID()}"
            val safetyFile = File(safetyDir, "$token.zip")
            writeSyncedFile(safetyFile, safetyBytes)
            readValidatedBackup(safetyFile.readBytes())
            val rollbackJson = JSONObject()
            previousPreferences.forEach { (key, value) -> rollbackJson.put(key, value ?: JSONObject.NULL) }
            rollbackJson.put("restoreAssetDirectory", assetDir.name)
            val journalBytes = rollbackJson.toString().toByteArray(Charsets.UTF_8)
            strictBackupJson(journalBytes, BACKUP_TOTAL_LIMIT)
            writeSyncedFile(File(safetyDir, "$token.preferences.json"), journalBytes)

            // New assets get a private, unique directory; old assets are never moved or deleted.
            val replacement = materializeBackupContent(incoming, assetDir)
            val replacementPreferences = contentPreferences(replacement)
            writeSyncedFile(pending, journalBytes)
            journalWritten = true
            persistenceAttempted = true
            check(writeContentPreferences(context, replacementPreferences)) { "内容持久化失败" }
            // All observable content/session changes abort together if publishing fails.
            Snapshot.withMutableSnapshot {
                publishBackupContent(replacement)
                resetPracticeState()
                clearExamState()
                check(pending.delete()) { "无法完成恢复事务日志" }
            }
            PendingQuestionInkSaves.discardAll()
            return "已覆盖恢复 ${replacement.banks.size} 个题库、${replacement.wrong.size} 条错题、" +
                "${replacement.favorites.size} 条收藏、${replacement.records.size} 条记录；本机设置与密钥保持不变。"
        } catch (failure: Exception) {
            restorePracticeMetadata()
            val rolledBack = !persistenceAttempted || runCatching {
                writeContentPreferences(context, previousPreferences)
            }.getOrDefault(false)
            if (journalWritten) {
                if (rolledBack) pending.delete()
                else if (!pending.exists()) runCatching {
                    val journal = JSONObject()
                    previousPreferences.forEach { (key, value) -> journal.put(key, value ?: JSONObject.NULL) }
                    journal.put("restoreAssetDirectory", assetDir.name)
                    writeSyncedFile(pending, journal.toString().toByteArray(Charsets.UTF_8))
                }
            }
            // A failed mutable snapshot never exposes replacement objects or resets sessions.
            assetDir.deleteRecursively()
            return "恢复失败：${failure.message ?: "恢复事务失败"}；原内容和原资产未替换。" +
                if (!rolledBack) "磁盘回滚未完成，已保留恢复日志，请重启应用重试。" else ""
        }
    }

    private val legacyContentPreferenceKeys = listOf(
        KEY_BANKS, KEY_ACTIVE_BANK_ID, KEY_WRONG_BOOK, KEY_SLASHED_QUESTIONS,
        KEY_FAVORITE_QUESTIONS, KEY_STUDY_RECORDS
    )
    private val contentPreferenceKeys = legacyContentPreferenceKeys + listOf(
        KEY_PRACTICE_SEQUENTIAL_PROGRESS, KEY_PRACTICE_RECITE_SEQUENTIAL_PROGRESS,
        KEY_EXAM_DRAFT
    )

    private data class BackupContent(
        val banks: List<QuizBank>,
        val wrong: List<WrongQuestionEntry>,
        val favorites: List<FavoriteQuestionEntry>,
        val records: List<StudyRecord>,
        val slashed: List<SlashedQuestionEntry>,
        val activeBankId: String?,
        val sequentialProgress: Map<String, Int> = emptyMap(),
        val reciteProgress: Map<String, Int> = emptyMap()
    )

    private data class ValidatedBackup(
        val content: BackupContent,
        val assets: Map<String, ByteArray>,
        val preview: BackupContentPreview
    )

    private fun currentBackupContent() = BackupContent(
        banks.toList(), wrongBook.toList(), favoriteQuestions.toList(), studyRecords.toList(),
        slashedQuestions.toList(), activeBankId,
        practiceSequentialProgress.toMap(), practiceReciteSequentialProgress.toMap()
    )

    // 这些会话字段不属于 Compose 状态，恢复事务失败时需要手动还原。
    private fun capturePracticeRestoreMetadata(): () -> Unit = captureTransientSessionState()

    private fun contentPreferences(content: BackupContent): Map<String, String?> = linkedMapOf(
        KEY_BANKS to contentCodec.banksToJson(content.banks), KEY_ACTIVE_BANK_ID to content.activeBankId,
        KEY_WRONG_BOOK to contentCodec.wrongBookToJson(content.wrong),
        KEY_SLASHED_QUESTIONS to contentCodec.slashedQuestionsToJson(content.slashed),
        KEY_FAVORITE_QUESTIONS to contentCodec.favoriteQuestionsToJson(content.favorites),
        KEY_STUDY_RECORDS to contentCodec.studyRecordsToJson(content.records),
        KEY_PRACTICE_SEQUENTIAL_PROGRESS to contentCodec.sequentialProgressToJson(content.sequentialProgress),
        KEY_PRACTICE_RECITE_SEQUENTIAL_PROGRESS to contentCodec.sequentialProgressToJson(content.reciteProgress),
        KEY_EXAM_DRAFT to null
    )

    private fun writeContentPreferences(context: Context, values: Map<String, String?>): Boolean {
        val storage = AndroidQuizStorage.open(context)
        if (!storage.isPrimary()) {
            // A journal left by an older release must be rolled back before the first migration.
            val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            values.forEach { (key, value) -> if (value == null) editor.remove(key) else editor.putString(key, value) }
            return editor.commit()
        }
        val catalog = if (KEY_BANKS in values) contentCodec.parseBanksJson(values[KEY_BANKS]).map {
            BankImportData(it.id, it.name, it.groupName, it.questions)
        } else null
        return storage.commit(values, catalog)
    }

    private fun publishBackupContent(content: BackupContent) {
        banks.clear()
        banks.addAll(content.banks)
        wrongBook.clear()
        wrongBook.addAll(content.wrong)
        favoriteQuestions.clear()
        favoriteQuestions.addAll(content.favorites)
        studyRecords.clear()
        studyRecords.addAll(content.records)
        slashedQuestions.clear()
        slashedQuestions.addAll(content.slashed)
        practiceSequentialProgress.clear()
        practiceSequentialProgress.putAll(content.sequentialProgress)
        practiceReciteSequentialProgress.clear()
        practiceReciteSequentialProgress.putAll(content.reciteProgress)
        activeBankId = content.activeBankId
    }

    fun recoverPendingCloudRestore(context: Context) {
        val pending = File(context.noBackupFilesDir, "cloud_restore_safety/pending.json")
        if (!pending.exists()) return
        val root = strictBackupJson(pending.readBytes(), BACKUP_TOTAL_LIMIT) as? JSONObject
            ?: error("Invalid cloud restore rollback journal")
        // 升级后仍可回滚旧版本遗留的恢复事务。旧日志未改写练习进度。
        val rollbackKeys = if (root.length() == legacyContentPreferenceKeys.size + 1) {
            legacyContentPreferenceKeys
        } else contentPreferenceKeys
        check(root.length() == rollbackKeys.size + 1 && rollbackKeys.all(root::has)) {
            "Incomplete cloud restore rollback journal"
        }
        val assetName = root.getString("restoreAssetDirectory")
        check(assetName.matches(Regex("cloud_restore_[0-9a-fA-F-]{36}"))) { "Invalid rollback asset directory" }
        val values = rollbackKeys.associateWith { key ->
            check(root.isNull(key) || root.get(key) is String) { "Invalid rollback preference" }
            if (root.isNull(key)) null else root.getString(key)
        }
        check(writeContentPreferences(context, values)) { "Cloud restore rollback could not be persisted" }
        val assets = File(context.filesDir, "question_assets/$assetName")
        check(!assets.exists() || assets.deleteRecursively()) { "Cloud restore assets could not be rolled back" }
        check(pending.delete()) { "Cloud restore rollback journal could not be removed" }
    }

    private fun writeSyncedFile(target: File, bytes: ByteArray) {
        check(!target.exists()) { "Safety file already exists" }
        val temp = File(target.parentFile, "${target.name}.${UUID.randomUUID()}.tmp")
        try {
            FileOutputStream(temp).use { output -> output.write(bytes); output.fd.sync() }
            check(temp.renameTo(target)) { "Cannot publish safety file" }
        } finally {
            temp.delete()
        }
    }

    private fun pruneCloudRestoreSafety(directory: File, keep: Int) {
        val backups = directory.listFiles()?.filter { it.name.endsWith(".zip") }
            ?.sortedByDescending { it.name } ?: emptyList()
        backups.drop(keep).forEach { backup ->
            val preferences = File(directory, backup.name.removeSuffix(".zip") + ".preferences.json")
            check(!preferences.exists() || preferences.delete()) { "Cannot prune safety preferences" }
            check(backup.delete()) { "Cannot prune safety backup" }
        }
        directory.listFiles()?.filter { it.name.endsWith(".tmp") }?.forEach { it.delete() }
    }

    private data class BackupZipEntry(
        val name: String, val size: Long, val crc: Long, val offset: Long,
        val compressedSize: Long, val payloadEnd: Long, val flags: Int
    )

    // ZipInputStream alone accepts a truncated/missing central directory. Verify both views.
    private fun validatedZipEntries(bytes: ByteArray): Map<String, ByteArray> {
        fun u16(offset: Int): Int {
            require(offset >= 0 && offset + 2 <= bytes.size) { "ZIP header truncated" }
            return (bytes[offset].toInt() and 255) or ((bytes[offset + 1].toInt() and 255) shl 8)
        }
        fun u32(offset: Int): Long = u16(offset).toLong() or (u16(offset + 2).toLong() shl 16)
        val end = (bytes.size - 22 downTo maxOf(0, bytes.size - 65557)).firstOrNull { offset ->
            u32(offset) == 0x06054b50L && offset + 22 + u16(offset + 20) == bytes.size
        } ?: throw IllegalArgumentException("ZIP central directory missing or truncated")
        require(u16(end + 4) == 0 && u16(end + 6) == 0 && u16(end + 8) == u16(end + 10)) {
            "Multi-volume ZIP is unsupported"
        }
        val count = u16(end + 10)
        require(count in 1..BACKUP_COUNT_LIMIT) { "ZIP entry count exceeded or empty ZIP" }
        val centralOffset = u32(end + 16)
        require(centralOffset + u32(end + 12) == end.toLong()) { "Invalid ZIP directory bounds" }
        var cursor = centralOffset.toInt()
        val directory = mutableListOf<BackupZipEntry>()
        val names = mutableSetOf<String>()
        var declaredTotal = 0L
        repeat(count) {
            require(cursor >= 0 && cursor + 46 <= end && u32(cursor) == 0x02014b50L) { "Invalid ZIP directory" }
            val flags = u16(cursor + 8)
            require((flags and 1) == 0 && (flags and 64) == 0) { "Encrypted ZIP is unsupported" }
            require(u16(cursor + 10) in listOf(0, 8) && u16(cursor + 34) == 0) { "Unsupported ZIP entry" }
            val size = u32(cursor + 24)
            declaredTotal += size
            require(declaredTotal <= BACKUP_TOTAL_LIMIT) { "ZIP size limit exceeded" }
            val nameLength = u16(cursor + 28)
            val next = cursor.toLong() + 46 + nameLength + u16(cursor + 30) + u16(cursor + 32)
            require(next <= end && nameLength > 0) { "Truncated ZIP entry name" }
            val name = decodeBackupUtf8(bytes.copyOfRange(cursor + 46, cursor + 46 + nameLength))
            val cleanName = name.removeSuffix("/")
            require(size <= if (cleanName.endsWith(".json", ignoreCase = true)) BACKUP_JSON_LIMIT else BACKUP_ENTRY_LIMIT) { "ZIP entry size limit exceeded" }
            require(name == name.trim() && SafeZipReader.isSafeEntryName(cleanName) && names.add(cleanName)) {
                "Unsafe or duplicate ZIP entry name"
            }
            val localOffset = u32(cursor + 42)
            require(localOffset < centralOffset && u32(localOffset.toInt()) == 0x04034b50L) { "Invalid ZIP local header" }
            val local = localOffset.toInt()
            require(u16(local + 6) == flags && u16(local + 8) == u16(cursor + 10)) { "ZIP local flags/method mismatch" }
            val localNameLength = u16(local + 26)
            val payloadStart = localOffset + 30 + localNameLength + u16(local + 28)
            require(payloadStart <= centralOffset && decodeBackupUtf8(bytes.copyOfRange(local + 30,
                local + 30 + localNameLength)) == name) { "ZIP local name mismatch" }
            val compressedSize = u32(cursor + 20)
            val payloadEnd = payloadStart + compressedSize
            require(payloadEnd <= centralOffset) { "ZIP entry overlaps central directory" }
            val crc = u32(cursor + 16)
            if ((flags and 8) == 0) require(u32(local + 14) == crc && u32(local + 18) == compressedSize &&
                u32(local + 22) == size) { "ZIP local sizes/CRC mismatch" }
            directory += BackupZipEntry(name, size, crc, localOffset, compressedSize, payloadEnd, flags)
            cursor = next.toInt()
        }
        require(cursor == end && directory.map { it.offset }.distinct().size == count &&
            directory.minOf { it.offset } == 0L) { "Ambiguous ZIP directory" }
        val ordered = directory.sortedBy { it.offset }
        ordered.forEachIndexed { index, entry ->
            val nextOffset = ordered.getOrNull(index + 1)?.offset ?: centralOffset
            val gap = nextOffset - entry.payloadEnd
            if ((entry.flags and 8) == 0) require(gap == 0L) { "Unindexed ZIP data" }
            else {
                val descriptor = entry.payloadEnd.toInt()
                val start = when (gap) {
                    12L -> descriptor
                    16L -> { require(u32(descriptor) == 0x08074b50L) { "Invalid ZIP data descriptor" }; descriptor + 4 }
                    else -> throw IllegalArgumentException("Invalid ZIP data descriptor length")
                }
                require(u32(start) == entry.crc && u32(start + 4) == entry.compressedSize && u32(start + 8) == entry.size) {
                    "ZIP data descriptor mismatch"
                }
            }
        }
        val entries = linkedMapOf<String, ByteArray>()
        var total = 0L
        ZipInputStream(bytes.inputStream()).use { zip ->
            ordered.forEach { expected ->
                val entry = zip.nextEntry ?: throw IllegalArgumentException("ZIP local entries missing")
                require(entry.name == expected.name) { "ZIP directory/local name mismatch" }
                val entryLimit = if (entry.name.endsWith(".json", ignoreCase = true)) BACKUP_JSON_LIMIT else BACKUP_ENTRY_LIMIT
                val data = SafeZipReader.readEntryBytes(zip, entry, entryLimit.toLong(), BACKUP_TOTAL_LIMIT - total)
                total += data.size
                require(data.size.toLong() == expected.size && entry.crc == expected.crc) { "ZIP entry size/CRC mismatch" }
                zip.closeEntry()
                if (entry.isDirectory) require(data.isEmpty()) { "ZIP directory contains data" }
                else entries[entry.name] = data
            }
            require(zip.nextEntry == null) { "ZIP entries absent from central directory" }
        }
        return entries
    }

    private fun decodeBackupUtf8(bytes: ByteArray): String = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes)).toString()

    private fun strictBackupJson(bytes: ByteArray, limit: Int = BACKUP_JSON_LIMIT): Any {
        require(bytes.isNotEmpty() && bytes.size <= limit) { "JSON empty or size limit exceeded" }
        val text = decodeBackupUtf8(bytes).removePrefix("\uFEFF")
        StrictBackupJsonSyntax(text).validate()
        return JSONTokener(text).nextValue()
    }

    // Android's org.json accepts comments, duplicate keys and trailing garbage: destructive
    // restore must reject these before using the existing canonical model parsers.
    private class StrictBackupJsonSyntax(private val text: String) {
        private var cursor = 0
        fun validate() {
            value(0)
            whitespace()
            require(cursor == text.length) { "Trailing JSON data" }
        }
        private fun whitespace() {
            while (cursor < text.length && text[cursor] in " \t\r\n") cursor++
        }
        private fun take(ch: Char): Boolean {
            whitespace()
            if (cursor >= text.length || text[cursor] != ch) return false
            cursor++
            return true
        }
        private fun value(depth: Int) {
            require(depth <= 64) { "JSON nesting limit exceeded" }
            whitespace()
            require(cursor < text.length) { "Truncated JSON" }
            when (text[cursor]) {
                '{' -> {
                    cursor++
                    val keys = mutableSetOf<String>()
                    if (!take('}')) {
                        do {
                            whitespace()
                            require(keys.add(string())) { "Duplicate JSON key" }
                            require(take(':')) { "Invalid JSON object" }
                            value(depth + 1)
                            if (take('}')) return
                            require(take(',')) { "Invalid JSON object separator" }
                        } while (true)
                    }
                }
                '[' -> {
                    cursor++
                    if (!take(']')) {
                        do {
                            value(depth + 1)
                            if (take(']')) return
                            require(take(',')) { "Invalid JSON array separator" }
                        } while (true)
                    }
                }
                '"' -> string()
                else -> {
                    val start = cursor
                    while (cursor < text.length && text[cursor] !in " \t\r\n,]}:") cursor++
                    val token = text.substring(start, cursor)
                    require(token in listOf("true", "false", "null") ||
                        token.matches(Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")) &&
                        token.toDoubleOrNull()?.isFinite() == true) { "Invalid JSON value" }
                }
            }
        }
        private fun string(): String {
            val start = cursor
            require(cursor < text.length && text[cursor++] == '"') { "JSON string expected" }
            while (cursor < text.length) {
                val ch = text[cursor++]
                require(ch >= ' ') { "Unescaped JSON control character" }
                if (ch == '"') return JSONTokener(text.substring(start, cursor)).nextValue() as String
                if (ch == '\\') {
                    require(cursor < text.length) { "Truncated JSON escape" }
                    val escaped = text[cursor++]
                    require(escaped in "\"\\/bfnrtu") { "Invalid JSON escape" }
                    if (escaped == 'u') {
                        require(cursor + 4 <= text.length && text.substring(cursor, cursor + 4)
                            .all { it in "0123456789abcdefABCDEF" }) { "Invalid Unicode escape" }
                        cursor += 4
                    }
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }
    }

    private fun readValidatedBackup(bytes: ByteArray): ValidatedBackup {
        try {
            require(bytes.isNotEmpty() && bytes.size <= if (looksLikeZip(bytes)) BACKUP_TOTAL_LIMIT else BACKUP_JSON_LIMIT) { "Backup empty or size limit exceeded" }
            val entries = if (looksLikeZip(bytes)) validatedZipEntries(bytes) else emptyMap()
            val json = if (entries.isEmpty()) bytes else entries["backup.json"] ?: run {
                val candidates = entries.filterKeys { it.endsWith(".json", ignoreCase = true) }
                require(candidates.size == 1) { "ZIP must contain one unambiguous backup JSON" }
                candidates.values.single()
            }
            val raw = strictBackupJson(json)
            val root = when (raw) {
                is JSONObject -> raw
                is JSONArray -> if (looksLikeBankArray(raw)) JSONObject().put("banks", raw)
                    else JSONObject().put("id", "bank_json_preview").put("name", "导入题库").put("questions", raw)
                else -> throw IllegalArgumentException("Backup JSON must be an object or array")
            }
            validateBackupFields(root, strings = listOf("kind", "app", "exportedBy", "activeBankId"),
                integers = listOf("version", "schemaVersion", "crossPlatformSchemaVersion"))
            listOf("version", "schemaVersion").forEach { key ->
                if (root.has(key) && !root.isNull(key)) require(root.getInt(key) in 1..3) { "Unsupported backup version" }
            }
            if (root.has("crossPlatformSchemaVersion")) require(root.getInt("crossPlatformSchemaVersion") == 1) {
                "Unsupported cross-platform schema"
            }
            require(!root.has("crossPlatform") || root.optJSONObject("crossPlatform") != null) { "Invalid canonical state" }
            val bankArray = if (root.has("questions")) {
                validateQuestionArray(root.getJSONArray("questions"))
                JSONArray().put(JSONObject().put("id", root.optString("id").ifBlank { "bank_json_preview" })
                    .put("name", root.optString("name", root.optString("bankName", root.optString("title", "导入题库"))))
                    .put("groupName", root.optString("groupName", root.optString("group", DEFAULT_BANK_GROUP_NAME)))
                    .put("questions", root.getJSONArray("questions")))
            } else optionalBackupArray(root, "banks")
            val canonical = root.optJSONObject("crossPlatform") ?: root
            require(root.has("banks") || root.has("questions") ||
                listOf("wrongBook", "favoriteQuestions", "studyRecords", "favorites", "records")
                    .any(canonical::has)) { "No recognized backup content" }
            val bankIds = mutableSetOf<String>()
            for (i in 0 until bankArray.length()) {
                val bank = bankArray.getJSONObject(i)
                validateBackupFields(bank, strings = listOf("id", "name", "groupName"))
                require(bank.opt("id") is String && bank.optString("id").isNotBlank() && bankIds.add(bank.getString("id"))) { "Missing/duplicate bank ID" }
                val questions = bank.getJSONArray("questions")
                validateQuestionArray(questions)
            }
            val parsedBanks = contentCodec.parseBanksJson(bankArray.toString())
            require(parsedBanks.size == bankArray.length()) { "Bank parsing would discard content" }
            val state = if (root.optJSONObject("crossPlatform") == null && isWebBackupJson(root) &&
                (root.optJSONObject("wrongBook") != null || root.has("favorites") || root.has("records"))) {
                canonicalizeLegacyWebContent(root, parsedBanks)
            } else canonical
            require(!state.has("favorites") && !state.has("records")) { "Unsupported or conflicting noncanonical state" }
            val wrongArray = optionalBackupArray(state, "wrongBook")
            val favoriteArray = optionalBackupArray(state, "favoriteQuestions")
            val recordArray = optionalBackupArray(state, "studyRecords")
            val slashedArray = optionalBackupArray(state, "slashedQuestions")
            validateBackupEntries(wrongArray, favoriteArray, recordArray, slashedArray)
            val wrong = contentCodec.parseWrongBookJson(wrongArray.toString())
            val favorites = contentCodec.parseFavoriteQuestionsJson(favoriteArray.toString())
            val records = contentCodec.parseStudyRecordsJson(recordArray.toString())
            val slashed = contentCodec.parseSlashedQuestionsJson(slashedArray.toString())
            require(wrong.size == wrongArray.length() && favorites.size == favoriteArray.length() &&
                records.size == recordArray.length() && slashed.size == slashedArray.length()) { "State parsing would discard content" }
            val repairs = parsedBanks.map(QuizContentSanitizer::sanitizeBankWithQuestionIdRepair).associateBy { it.bank.id }
            fun resolve(reference: Question, bankId: String?): Question {
                val repair = repairs[bankId]
                if (repair != null && reference.id in repair.affectedLegacyIds) {
                    val candidates = repair.repairs.filter { it.original.id == reference.id &&
                        QuizContentSanitizer.questionMigrationFingerprint(it.original) == QuizContentSanitizer.questionMigrationFingerprint(reference) }
                    require(candidates.size == 1) { "Ambiguous repaired question reference" }
                    return reference.copy(id = candidates.single().repaired.id)
                }
                return if (reference.id.isBlank()) reference.copy(id = UUID.randomUUID().toString()) else reference
            }
            // Preserve embedded snapshots, even when their source bank no longer exists.
            val repairedWrong = wrong.map { it.copy(question = resolve(it.question, it.bankId)) }.map(QuizContentSanitizer::sanitizeWrongEntry)
            val repairedFavorites = favorites.map { it.copy(question = resolve(it.question, it.bankId)) }.map(QuizContentSanitizer::sanitizeFavoriteEntry)
            require(repairedFavorites.map { it.bankId + "#" + it.question.id }.distinct().size == favorites.size) {
                "Duplicate favorites would be discarded on restart"
            }
            val repairedRecords = QuizContentSanitizer.ensureUniqueStudyRecordIds(records).map { record -> record.copy(questionResults = record.questionResults.map { result ->
                result.copy(question = resolve(result.question, result.sourceBankId ?: record.bankId))
            }) }
            val repairedSlashed = slashed.map { entry ->
                val repair = repairs[entry.bankId]
                require(repair != null) { "Slashed question source bank missing" }
                if (entry.questionKey in repair.affectedLegacyIds) require(repair.repairs.count {
                    it.original.id == entry.questionKey
                } == 1) { "Ambiguous slashed question ID" }
                entry.copy(questionKey = QuizContentSanitizer.resolveRepairedQuestionByLegacyId(entry.questionKey, repair)?.id ?: entry.questionKey)
            }
            val repairedBanks = parsedBanks.map { repairs.getValue(it.id).bank }
            require(QuizContentSanitizer.sanitizeSlashedEntries(repairedSlashed, repairedBanks).size == slashed.size) { "Slashed state would be discarded" }
            val content = BackupContent(repairedBanks, repairedWrong, repairedFavorites, repairedRecords, repairedSlashed,
                root.optString("activeBankId").takeIf { it in bankIds } ?: repairedBanks.firstOrNull()?.id,
                QuizContentSanitizer.sanitizeSequentialProgress(readBackupProgress(canonical, "practiceSequentialProgress"), repairedBanks),
                QuizContentSanitizer.sanitizeSequentialProgress(readBackupProgress(canonical, "practiceReciteSequentialProgress"), repairedBanks))
            val assets = entries.filterKeys { it.startsWith("assets/") }
            contentQuestions(content).forEach { validateBackupQuestionAssets(it, assets) }
            val sourceVersion = listOf("schemaVersion", "version").firstOrNull { root.has(it) && !root.isNull(it) }
                ?.let(root::getInt)
            return ValidatedBackup(content, assets, BackupContentPreview(
                bankCount = content.banks.size, questionCount = content.banks.sumOf { it.questions.size },
                wrongCount = content.wrong.size, favoriteCount = content.favorites.size, recordCount = content.records.size,
                sourceVersion = sourceVersion, sourceKind = root.optString("kind").ifBlank { "unversioned_content" },
                exportedBy = root.optString("exportedBy").ifBlank { null },
                exportedAt = parseBackupTimeMillis(root.opt("exportedAt")), assetCount = assets.size,
                slashedCount = content.slashed.size
            ))
        } catch (failure: Exception) {
            if (failure is IllegalArgumentException) throw failure
            throw IllegalArgumentException("Backup validation failed: ${failure.message}", failure)
        }
    }

    private fun optionalBackupArray(root: JSONObject, key: String): JSONArray {
        if (!root.has(key)) return JSONArray()
        return root.optJSONArray(key) ?: throw IllegalArgumentException("$key must be an array")
    }

    private fun readBackupProgress(root: JSONObject, key: String): Map<String, Int> {
        if (!root.has(key)) return emptyMap()
        val progress = root.getJSONObject(key)
        return progress.keys().asSequence().associateWith { scope ->
            val index = when (val value = progress.get(scope)) {
                is Int -> value.toLong()
                is Long -> value
                else -> -1L
            }
            require(scope.isNotBlank() && index in 0L..Int.MAX_VALUE.toLong()) { "Invalid practice progress" }
            index.toInt()
        }
    }

    private fun validateBackupFields(
        root: JSONObject,
        strings: List<String> = emptyList(),
        integers: List<String> = emptyList(),
        numbers: List<String> = emptyList(),
        booleans: List<String> = emptyList(),
        stringArrays: List<String> = emptyList()
    ) {
        strings.forEach { key ->
            require(!root.has(key) || root.isNull(key) || root.get(key) is String) { "$key must be a string" }
        }
        (integers + numbers).forEach { key ->
            if (root.has(key) && !root.isNull(key)) {
                val value = root.get(key)
                require(value is Number && value.toDouble().isFinite()) { "$key must be a finite number" }
                if (key in integers) {
                    require(value is Int || value is Long) { "$key must be an integer" }
                    val intKeys = listOf("version", "schemaVersion", "crossPlatformSchemaVersion", "order", "width", "height",
                        "total", "correct", "wrongCount", "rightCount", "reviewRightCount", "streakCorrectCount", "reviewLevel",
                        "durationSeconds", "duration")
                    if (key in intKeys) require(value.toLong() in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) { "$key exceeds integer range" }
                }
            }
        }
        booleans.forEach { key ->
            require(!root.has(key) || root.isNull(key) || root.get(key) is Boolean) { "$key must be boolean" }
        }
        stringArrays.forEach { key ->
            if (root.has(key)) {
                val array = root.getJSONArray(key)
                for (i in 0 until array.length()) require(array.get(i) is String) { "$key must contain only strings" }
            }
        }
    }

    private fun validateQuestionArray(array: JSONArray) {
        for (i in 0 until array.length()) validateBackupQuestion(array.getJSONObject(i))
        require(contentCodec.parseQuestionsArray(array).size == array.length()) { "Question parsing would discard content" }
    }

    private fun validateBackupQuestion(question: JSONObject) {
        validateBackupFields(question,
            strings = listOf("id", "number", "type", "question", "analysis", "category", "group", "volume", "subject", "grade",
                "difficulty", "source", "sourceFileId", "reviewStatus"),
            integers = listOf("version"), numbers = listOf("score", "aiConfidence"),
            stringArrays = listOf("knowledgePoints", "tags", "warnings"))
        require(!question.has("question") || question.opt("question") is String) { "Invalid question text" }
        if (question.has("type")) {
            val rawType = question.optString("type").trim()
            require(rawType.isEmpty() || QuestionTypeSupport.parseExternalType(rawType) != null) {
                "Unknown question type would fall back to single choice"
            }
        }
        val options = question.opt("options")
        if (question.has("options")) {
            require(options is JSONArray || options is JSONObject) { "Invalid question options" }
            fun option(value: Any) {
                require(value is String && value.isNotBlank() || value is JSONObject) { "Invalid option" }
                if (value is JSONObject) {
                    validateBackupFields(value, strings = listOf("key", "text", "value", "content", "label"))
                    require(listOf("text", "value", "content", "label").any { value.optString(it).isNotBlank() }) { "Empty option would be lost" }
                }
            }
            if (options is JSONArray) for (i in 0 until options.length()) option(options.get(i))
            if (options is JSONObject) options.keys().forEach { key -> require(key.isNotBlank()); option(options.get(key)) }
        }
        listOf("answer", "answers", "correctAnswer", "correctAnswers").forEach { key ->
            if (question.has(key)) {
                val value = question.get(key)
                require(value is String || value is JSONArray) { "Invalid answer" }
                if (value is JSONArray) for (i in 0 until value.length()) require(value.get(i) is String) { "Invalid answer element" }
            }
        }
        if (question.has("clozeItems")) {
            val items = question.getJSONArray("clozeItems")
            require(contentCodec.parseQuestionType(question.optString("type")) == QuestionType.CLOZE || items.length() == 0) { "Cloze items on non-cloze question" }
            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                validateBackupFields(item, strings = listOf("answer", "analysis"), integers = listOf("number"))
                require(item.getInt("number") > 0) { "Invalid cloze number" }
                val opts = item.getJSONArray("options")
                require(opts.length() >= 2) { "Incomplete cloze options" }
                for (j in 0 until opts.length()) {
                    val option = opts.getJSONObject(j)
                    validateBackupFields(option, strings = listOf("key", "text"))
                    require(option.optString("key").isNotBlank()) { "Invalid cloze option key" }
                }
            }
        }
        if (question.has("subQuestions")) {
            val subs = question.getJSONArray("subQuestions")
            val qType = contentCodec.parseQuestionType(question.optString("type"))
            require(subs.length() == 0 || qType == QuestionType.READING || qType == QuestionType.MATCHING) {
                "Sub-questions on non-composite question"
            }
            for (i in 0 until subs.length()) {
                val sub = subs.optJSONObject(i) ?: throw IllegalArgumentException(
                    "题目“${question.optString("question").take(36)}”的第 ${i + 1} 个子题必须是对象。"
                )
                validateBackupFields(sub, strings = listOf("id", "number", "type", "question", "analysis"))
                validateBackupSubQuestionType(question, sub, i)
                if (sub.has("options")) {
                    val opts = sub.getJSONArray("options")
                    for (j in 0 until opts.length()) {
                        val opt = opts.get(j)
                        require(opt is String || opt is JSONObject) { "Invalid sub-question option" }
                        if (opt is JSONObject) validateBackupFields(opt, strings = listOf("key", "text", "value", "content", "label"))
                    }
                }
                if (sub.has("blankAnswers")) {
                    val subBlanks = sub.getJSONArray("blankAnswers")
                    for (j in 0 until subBlanks.length()) {
                        val entry = subBlanks.get(j)
                        require(entry is String || entry is JSONArray) { "Invalid sub-question blank answer" }
                        if (entry is JSONArray) {
                            for (k in 0 until entry.length()) require(entry.get(k) is String) { "Invalid sub-question blank answer element" }
                        }
                    }
                }
            }
        }
        // Handwriting is optional metadata. Corrupt/oversized ink must never make the entire
        // bank restore fail: parseQuestion filters it and records an import warning.
        if (question.has("blankAnswers")) {
            val blanks = question.getJSONArray("blankAnswers")
            require(blanks.length() == 0 || contentCodec.parseQuestionType(question.optString("type")) == QuestionType.BLANK) {
                "Structured blank answers on non-blank question would be lost"
            }
            for (i in 0 until blanks.length()) {
                val value = blanks.get(i)
                require(value is String || value is JSONArray) { "Invalid structured blank answer" }
                if (value is JSONArray) {
                    for (j in 0 until value.length()) require(value.get(j) is String) { "Invalid blank answer element" }
                }
            }
        }
        val images = optionalBackupArray(question, "images")
        for (i in 0 until images.length()) {
            val image = images.getJSONObject(i)
            validateBackupFields(image, strings = listOf("id", "localPath", "dataUrl", "dataUri", "src", "url", "sourceName", "name", "alt"),
                integers = listOf("order", "width", "height", "sizeBytes"))
            require(listOf("localPath", "dataUrl", "dataUri", "src", "url").any { image.optString(it).isNotBlank() }) { "Image path missing" }
        }
        val parsed = contentCodec.parseQuestion(question)
        require(parsed.images.size == images.length()) { "Image parsing would discard content" }
        require(parsed.question.isNotBlank() || parsed.images.isNotEmpty()) { "Empty question snapshot" }
        if (options is JSONArray) require(parsed.options.size == options.length()) { "Option parsing would discard content" }
        if (options is JSONObject) require(parsed.options.size == options.length()) { "Option parsing would discard content" }
    }

    /**
     * Missing/null type keeps the legacy single-choice convention. Explicit unknown values
     * must identify the offending question and sub-question instead of falling back to SINGLE.
     */
    private fun validateBackupSubQuestionType(parent: JSONObject, sub: JSONObject, index: Int) {
        val raw = if (!sub.has("type") || sub.isNull("type")) "" else sub.optString("type").trim()
        if (raw.isBlank()) return
        require(QuestionTypeSupport.parseExternalType(raw) != null) {
            BackupQuestionTypeError.unsupportedSubQuestion(parent, sub, index, raw)
        }
    }

    private fun validateBackupEntries(wrong: JSONArray, favorites: JSONArray, records: JSONArray, slashed: JSONArray) {
        for (i in 0 until wrong.length()) {
            val entry = wrong.getJSONObject(i)
            validateBackupFields(entry, strings = listOf("bankId", "bankName", "source", "status"),
                integers = listOf("timestamp", "wrongCount", "rightCount", "reviewRightCount", "streakCorrectCount", "lastWrongAt",
                    "lastCorrectAt", "lastReviewedAt", "nextReviewAt", "reviewLevel"), stringArrays = listOf("lastAnswer"))
            require(entry.opt("bankId") is String && entry.optString("bankId").isNotBlank()) { "Wrong question bank ID missing" }
            listOf("wrongCount", "rightCount", "reviewRightCount", "streakCorrectCount").forEach { key ->
                require(!entry.has(key) || entry.getInt(key) >= 0) { "Negative wrong/review counter" }
            }
            require(!entry.has("reviewLevel") || entry.getInt("reviewLevel") in 0..5) { "Review level would be clamped" }
            require(!entry.has("status") || WrongStatus.values().any { it.label == entry.optString("status") }) { "Unknown wrong question status" }
            validateBackupQuestion(entry.getJSONObject("question"))
        }
        for (i in 0 until favorites.length()) {
            val entry = favorites.getJSONObject(i)
            validateBackupFields(entry, strings = listOf("bankId", "bankName"), integers = listOf("favoritedAt"))
            require(entry.opt("bankId") is String && entry.optString("bankId").isNotBlank()) { "Favorite bank ID missing" }
            validateBackupQuestion(entry.getJSONObject("question"))
        }
        for (i in 0 until records.length()) {
            val record = records.getJSONObject(i)
            validateBackupFields(record, strings = listOf("id", "bankId", "bankName", "source", "title", "scopeType", "scopeName"),
                integers = listOf("total", "correct", "timestamp", "durationSeconds", "startedAt"),
                numbers = listOf("earnedScore", "totalScore"), booleans = listOf("autoSubmitted"))
            require(record.opt("id") is String && record.optString("id").isNotBlank()) { "Record ID missing" }
            require(record.optInt("total") >= 0 && record.optInt("correct") in 0..record.optInt("total")) { "Invalid record counts" }
            val results = optionalBackupArray(record, "questionResults")
            for (j in 0 until results.length()) {
                val result = results.getJSONObject(j)
                validateBackupFields(result, strings = listOf("answerText", "sourceBankId", "sourceBankName"),
                    numbers = listOf("earnedScore", "maxScore"), booleans = listOf("correct", "autoScored"),
                    stringArrays = listOf("userAnswer", "userBlankAnswers"))
                validateBackupQuestion(result.getJSONObject("question"))
            }
            require(contentCodec.parseStudyQuestionResults(results).size == results.length()) { "Record detail parsing would discard content" }
        }
        for (i in 0 until slashed.length()) {
            val entry = slashed.getJSONObject(i)
            validateBackupFields(entry, strings = listOf("bankId", "questionKey"), integers = listOf("slashedAt"))
            require(entry.optString("bankId").isNotBlank() && entry.optString("questionKey").isNotBlank()) { "Invalid slashed reference" }
        }
    }

    private fun canonicalizeLegacyWebContent(root: JSONObject, importedBanks: List<QuizBank>): JSONObject {
        require(!root.has("favoriteQuestions") && !root.has("studyRecords")) { "Conflicting legacy/canonical content" }
        val result = JSONObject()
        fun bankQuestion(bankId: String, questionId: String): Question {
            val candidates = importedBanks.firstOrNull { it.id == bankId }?.questions?.filter { it.id == questionId }.orEmpty()
            require(candidates.size == 1) { "Legacy state references missing/ambiguous question" }
            return candidates.single()
        }
        val wrong = JSONArray()
        if (root.has("wrongBook")) {
            val source = root.getJSONObject("wrongBook")
            source.keys().forEach { bankId ->
                val entries = source.getJSONArray(bankId)
                for (i in 0 until entries.length()) {
                    val entry = entries.getJSONObject(i)
                    validateBackupFields(entry, strings = listOf("id", "status"),
                        integers = listOf("wrongCount", "rightCount", "reviewRightCount", "streakCorrectCount", "reviewLevel"))
                    val question = bankQuestion(bankId, entry.getString("id"))
                    val now = System.currentTimeMillis()
                    val time = if (entry.has("lastWrongAt")) requireBackupTime(entry.get("lastWrongAt")) else now
                    val item = JSONObject(entry.toString()).put("bankId", bankId)
                        .put("bankName", importedBanks.first { it.id == bankId }.name)
                        .put("question", contentCodec.questionToJson(question)).put("lastAnswer", JSONArray())
                        .put("source", "web-backup").put("timestamp", time).put("lastWrongAt", time)
                    listOf("lastCorrectAt", "lastReviewedAt", "nextReviewAt").forEach { key ->
                        if (entry.has(key) && !entry.isNull(key)) item.put(key, requireBackupTime(entry.get(key)))
                    }
                    wrong.put(item)
                }
            }
        }
        val favorites = JSONArray()
        if (root.has("favorites")) {
            val source = root.getJSONObject("favorites")
            source.keys().forEach { bankId ->
                val ids = source.getJSONArray(bankId)
                for (i in 0 until ids.length()) {
                    require(ids.get(i) is String) { "Legacy favorite ID must be a string" }
                    val question = bankQuestion(bankId, ids.getString(i))
                    favorites.put(JSONObject().put("bankId", bankId)
                        .put("bankName", importedBanks.first { it.id == bankId }.name)
                        .put("question", contentCodec.questionToJson(question)).put("favoritedAt", System.currentTimeMillis()))
                }
            }
        }
        val records = JSONArray()
        val sourceRecords = optionalBackupArray(root, "records")
        for (i in 0 until sourceRecords.length()) {
            val record = sourceRecords.getJSONObject(i)
            validateBackupFields(record, strings = listOf("id", "bankId", "bankName", "mode", "scopeType", "scopeName"),
                integers = listOf("total", "correct", "duration"), numbers = listOf("score", "totalScore"),
                booleans = listOf("autoSubmitted"))
            val bankId = record.optString("bankId").ifBlank { null }
            val details = optionalBackupArray(record, "details")
            val results = JSONArray()
            for (j in 0 until details.length()) {
                val detail = details.getJSONObject(j)
                validateBackupFields(detail, strings = listOf("questionId", "type", "category", "sourceBankId", "sourceBankName"),
                    numbers = listOf("score", "fullScore"), booleans = listOf("correct", "autoScored"),
                    stringArrays = listOf("chosen", "userBlankAnswers"))
                val sourceBankId = detail.optString("sourceBankId").ifBlank { bankId }
                val nested = detail.optJSONObject("nativeQuestion") ?: detail.optJSONObject("question")
                val question = when {
                    nested != null -> { validateBackupQuestion(nested); contentCodec.parseQuestion(nested) }
                    importedBanks.any { it.id == sourceBankId && it.questions.any { q -> q.id == detail.optString("questionId") } } ->
                        bankQuestion(sourceBankId.orEmpty(), detail.optString("questionId"))
                    else -> {
                        require(detail.opt("question") is String && detail.getString("question").isNotBlank()) { "Legacy record detail has no usable question" }
                        val snapshot = JSONObject(detail.toString()).put("id", detail.optString("questionId").ifBlank { "record_question_${i}_$j" })
                        validateBackupQuestion(snapshot)
                        contentCodec.parseQuestion(snapshot)
                    }
                }
                val answers = detail.optJSONArray("answer") ?: JSONArray(question.answer)
                for (a in 0 until answers.length()) require(answers.get(a) is String) { "Legacy record answer invalid" }
                results.put(JSONObject().put("question", contentCodec.questionToJson(question))
                    .put("userAnswer", detail.optJSONArray("chosen") ?: JSONArray())
                    .put("userBlankAnswers", detail.optJSONArray("userBlankAnswers") ?: JSONArray())
                    .put("correct", detail.optBoolean("correct"))
                    .put("answerText", if (MultiBlankSupport.hasStructuredAnswers(question))
                        MultiBlankSupport.expectedAnswerText(question.blankAnswers) else
                        (0 until answers.length()).joinToString(" / ") { answers.getString(it) })
                    .put("earnedScore", detail.opt("score")).put("maxScore", detail.opt("fullScore"))
                    .put("autoScored", detail.optBoolean("autoScored", true)).put("sourceBankId", sourceBankId)
                    .put("sourceBankName", detail.optString("sourceBankName").ifBlank {
                        importedBanks.firstOrNull { it.id == sourceBankId }?.name.orEmpty()
                    }))
            }
            val timestamp = when {
                record.has("timestamp") -> requireBackupTime(record.get("timestamp"))
                record.has("date") -> requireBackupTime(record.get("date"))
                else -> System.currentTimeMillis()
            }
            records.put(JSONObject().put("id", record.optString("id").ifBlank { "record_web_$i" })
                .put("bankId", bankId).put("bankName", record.optString("bankName"))
                .put("source", "web").put("title", record.optString("mode", "练习"))
                .put("total", record.optInt("total", results.length())).put("correct", record.optInt("correct"))
                .put("timestamp", timestamp).put("durationSeconds", record.opt("duration"))
                .put("autoSubmitted", record.optBoolean("autoSubmitted"))
                .put("startedAt", if (record.has("startedAt") && !record.isNull("startedAt")) requireBackupTime(record.get("startedAt")) else null)
                .put("earnedScore", record.opt("score")).put("totalScore", record.opt("totalScore"))
                .put("scopeType", record.opt("scopeType")).put("scopeName", record.opt("scopeName"))
                .put("questionResults", results))
        }
        return result.put("wrongBook", wrong).put("favoriteQuestions", favorites).put("studyRecords", records)
            .put("slashedQuestions", optionalBackupArray(root, "slashedQuestions"))
    }

    private fun requireBackupTime(value: Any): Long = parseBackupTimeMillis(value)
        ?: throw IllegalArgumentException("Invalid backup timestamp")

    private fun contentQuestions(content: BackupContent): List<Question> = buildList {
        content.banks.forEach { addAll(it.questions) }
        content.wrong.forEach { add(it.question) }
        content.favorites.forEach { add(it.question) }
        content.records.forEach { record -> record.questionResults.forEach { add(it.question) } }
    }

    private fun validateBackupQuestionAssets(question: Question, assets: Map<String, ByteArray>) {
        question.images.forEach { image ->
            val path = image.localPath.trim()
            when {
                path.startsWith("data:image/", ignoreCase = true) -> backupDataImage(path)
                path.startsWith("assets/") -> require(SafeZipReader.isSafeEntryName(path) && assets[path]?.isNotEmpty() == true) { "Referenced ZIP asset missing/unsafe" }
                else -> require(isRemoteBackupImage(path)) { "Backup image is not self-contained; export an asset ZIP instead" }
            }
        }
        val visibleQuestion = stripMarkdownCodeExamples(question.question)
        val embedded = embeddedDataImageRegex.findAll(visibleQuestion).toList()
        require(Regex("data:image/", RegexOption.IGNORE_CASE).findAll(visibleQuestion).count() == embedded.size) { "Invalid/unsupported embedded data image" }
        embedded.forEach { backupDataImage(it.groupValues[2]) }
        (listOf(visibleQuestion, stripMarkdownCodeExamples(question.analysis)) +
            question.options.map { stripMarkdownCodeExamples(it.text) } +
            question.subQuestions.flatMap { listOf(stripMarkdownCodeExamples(it.question), stripMarkdownCodeExamples(it.analysis)) +
                it.options.map { opt -> stripMarkdownCodeExamples(opt.text) } }).forEach { text ->
            backupMarkdownImageRegex.findAll(text).forEach { match ->
                val path = match.groupValues[1]
                when {
                    path.startsWith("assets/") -> throw IllegalArgumentException("Local inline images must use the standard structured images field")
                    path.startsWith("data:image/", ignoreCase = true) -> backupDataImage(path)
                    else -> require(isRemoteBackupImage(path)) { "Inline backup image is not self-contained" }
                }
            }
        }
    }

    /** Validate imported archive-backed images without restricting standalone JSON imports. */
    private fun validateZipAssetReferences(root: JSONObject, preview: JsonImportPreview?, assets: Map<String, ByteArray>) {
        preview?.banks.orEmpty().forEach { bank ->
            bank.questions.forEach { question ->
                val normalized = question.copy(images = question.images.map { image ->
                    val path = image.localPath.replace(92.toChar(), '/').removePrefix("/")
                    if (path.startsWith("assets/")) image.copy(localPath = path) else image
                })
                validateBackupQuestionAssets(normalized, assets)
            }
        }
        val pending = java.util.ArrayDeque<Any>()
        pending.add(root)
        while (pending.isNotEmpty()) {
            when (val value = pending.removeLast()) {
                is JSONObject -> {
                    value.optJSONArray("images")?.let { images ->
                        repeat(images.length()) { index ->
                            val image = images.optJSONObject(index) ?: return@repeat
                            val path = listOf("localPath", "dataUrl", "dataUri", "src", "url")
                                .firstNotNullOfOrNull { key -> image.optString(key).takeIf { it.isNotBlank() } }
                                .orEmpty()
                            val backupPath = path.replace(92.toChar(), '/').removePrefix("/")
                            if (backupPath.startsWith("assets/")) {
                                require(SafeZipReader.isSafeEntryName(backupPath) && assets[backupPath]?.isNotEmpty() == true) {
                                    "Referenced ZIP asset missing/unsafe"
                                }
                            }
                        }
                    }
                    val keys = value.keys()
                    while (keys.hasNext()) {
                        val nested = value.opt(keys.next())
                        if (nested is JSONObject || nested is JSONArray) pending.add(nested)
                    }
                }
                is JSONArray -> repeat(value.length()) { index ->
                    val nested = value.opt(index)
                    if (nested is JSONObject || nested is JSONArray) pending.add(nested)
                }
            }
        }
    }

    private val backupMarkdownImageRegex = Regex("""!\[[^\]]*\]\(\s*([^\s)]+)[^)]*\)""")
    private fun stripMarkdownCodeExamples(text: String): String {
        val chars = text.toCharArray()
        fun mask(start: Int, end: Int) {
            for (position in start until end) {
                if (chars[position].code != 10 && chars[position].code != 13) chars[position] = 32.toChar()
            }
        }
        var index = 0
        var fence: Char? = null
        var fenceLength = 0
        while (index < text.length) {
            val newline = text.indexOf(10.toChar(), index)
            val lineEnd = if (newline < 0) text.length else newline
            val contentEnd = if (lineEnd > index && text[lineEnd - 1].code == 13) lineEnd - 1 else lineEnd
            var markerAt = index
            while (markerAt < contentEnd && markerAt - index < 4 && text[markerAt].code == 32) markerAt++
            val indentation = markerAt - index
            val marker = if (indentation <= 3 && markerAt < contentEnd) text[markerAt] else null
            var markerLength = 0
            if (marker == 96.toChar() || marker == 126.toChar()) {
                while (markerAt + markerLength < contentEnd && text[markerAt + markerLength] == marker) markerLength++
            }
            val lineAfter = if (newline < 0) text.length else newline + 1
            if (fence == null) {
                if (markerLength >= 3) {
                    fence = marker
                    fenceLength = markerLength
                    mask(index, lineAfter)
                }
            } else {
                val closesFence = marker == fence && markerLength >= fenceLength &&
                    text.substring(markerAt + markerLength, contentEnd).all { it.code == 32 || it.code == 9 }
                mask(index, lineAfter)
                if (closesFence) {
                    fence = null
                    fenceLength = 0
                }
            }
            index = lineAfter
        }
        var cursor = 0
        while (cursor < chars.size) {
            if (chars[cursor].code != 96) {
                cursor++
                continue
            }
            val opener = cursor
            while (cursor < chars.size && chars[cursor].code == 96) cursor++
            val width = cursor - opener
            var precedingSlashes = 0
            var before = opener - 1
            while (before >= 0 && chars[before].code == 92) { precedingSlashes++; before-- }
            if (precedingSlashes % 2 == 1) continue
            var paragraphEnd = chars.size
            var lineCursor = cursor
            while (lineCursor < chars.size) {
                val code = chars[lineCursor].code
                if (code == 10 || code == 13) {
                    val nextLine = if (code == 13 && lineCursor + 1 < chars.size && chars[lineCursor + 1].code == 10) {
                        lineCursor + 2
                    } else lineCursor + 1
                    var probe = nextLine
                    while (probe < chars.size && (chars[probe].code == 32 || chars[probe].code == 9)) probe++
                    if (probe == chars.size || chars[probe].code == 10 || chars[probe].code == 13) {
                        paragraphEnd = nextLine
                        break
                    }
                    lineCursor = nextLine
                } else {
                    lineCursor++
                }
            }
            var candidate = cursor
            var closer = -1
            while (candidate < paragraphEnd) {
                if (chars[candidate].code != 96) {
                    candidate++
                    continue
                }
                val runStart = candidate
                while (candidate < chars.size && chars[candidate].code == 96) candidate++
                val runWidth = candidate - runStart
                if (runWidth == width) {
                    closer = runStart
                    break
                }
            }
            if (closer >= 0) {
                mask(opener, closer + width)
                cursor = closer + width
            }
        }
        return String(chars)
    }

    private fun backupDataImage(uri: String): ParsedDataImage {
        val data = parseDataImageUri(uri) ?: throw IllegalArgumentException("Invalid data image")
        val raw = uri.substringAfter(',').replace(Regex("\\s+"), "")
        require(raw.matches(Regex("[A-Za-z0-9+/]+={0,2}")) &&
            ('=' !in raw || raw.length % 4 == 0) && data.bytes.size <= BACKUP_ENTRY_LIMIT &&
            Base64.encodeToString(data.bytes, Base64.NO_WRAP).trimEnd('=') == raw.trimEnd('=')) { "Invalid base64 image encoding" }
        return data
    }

    private fun isRemoteBackupImage(path: String): Boolean = runCatching {
        val uri = java.net.URI(path)
        uri.scheme?.lowercase(Locale.ROOT) in listOf("http", "https") && !uri.host.isNullOrBlank() && uri.userInfo == null
    }.getOrDefault(false)

    private fun materializeBackupContent(backup: ValidatedBackup, assetDir: File): BackupContent {
        val installedImages = mutableMapOf<String, String>()
        var installedBytes = 0L
        fun save(key: String, bytes: ByteArray, extension: String): String = installedImages.getOrPut(key) {
            installedBytes += bytes.size
            check(bytes.isNotEmpty() && bytes.size <= BACKUP_ENTRY_LIMIT && installedBytes <= BACKUP_TOTAL_LIMIT) { "Restored asset size limit exceeded" }
            check(assetDir.isDirectory || assetDir.mkdirs()) { "Cannot create restore assets" }
            val file = File(assetDir, "${UUID.randomUUID()}.$extension")
            writeSyncedFile(file, bytes)
            check(file.readBytes().contentEquals(bytes)) { "Restored asset verification failed" }
            file.absolutePath
        }
        fun install(question: Question): Question {
            val images = question.images.map { image ->
                val path = image.localPath.trim()
                val installed = when {
                    path.startsWith("assets/") -> {
                        val extension = File(path).extension.replace(Regex("[^A-Za-z0-9]"), "").take(12).ifBlank { "bin" }
                        save(path, backup.assets.getValue(path), extension)
                    }
                    path.startsWith("data:image/", ignoreCase = true) -> {
                        val data = parseDataImageUri(path) ?: error("Validated data image became invalid")
                        save(path, data.bytes, data.extension)
                    }
                    else -> path
                }
                if (installed == path) image else image.copy(localPath = installed, sizeBytes = File(installed).length())
            }
            val withImages = question.copy(images = images)
            val visibleQuestion = stripMarkdownCodeExamples(question.question)
            if (!visibleQuestion.contains("data:image/", ignoreCase = true)) return withImages
            // Reuse the same Markdown-visible image semantics as validation and conversion.
            val directory = File(assetDir, "embedded_${UUID.randomUUID()}")
            check(directory.mkdirs()) { "Cannot create embedded image assets" }
            val matches = embeddedDataImageRegex.findAll(visibleQuestion).toList()
            val converted = convertEmbeddedDataImages(withImages, directory)
            val added = converted.images.drop(images.size)
            val remainingVisibleQuestion = stripMarkdownCodeExamples(converted.question)
            check(added.size == matches.size && !remainingVisibleQuestion.contains("data:image/", ignoreCase = true)) { "Embedded image conversion would lose data" }
            added.zip(matches).forEach { (image, match) ->
                val expected = parseDataImageUri(match.groupValues[2]) ?: error("Invalid embedded data image")
                val file = File(image.localPath)
                check(file.isFile && file.readBytes().contentEquals(expected.bytes)) { "Embedded asset conversion failed" }
                FileOutputStream(file, true).use { it.fd.sync() }
                installedBytes += expected.bytes.size
                check(installedBytes <= BACKUP_TOTAL_LIMIT) { "Restored asset size limit exceeded" }
            }
            return converted
        }
        val content = backup.content
        return content.copy(
            banks = content.banks.map { it.copy(questions = it.questions.map(::install)) },
            wrong = content.wrong.map { it.copy(question = install(it.question)) },
            favorites = content.favorites.map { it.copy(question = install(it.question)) },
            records = content.records.map { record -> record.copy(questionResults = record.questionResults.map {
                it.copy(question = install(it.question))
            }) }
        )
    }

    fun importBackupJson(context: Context, rawText: String): String {
        return importBackupBytes(
            context = context,
            fileName = "backup.json",
            bytes = rawText.toByteArray(Charsets.UTF_8)
        )
    }

    fun importBackupBytes(context: Context, fileName: String, bytes: ByteArray, restoreSettings: Boolean = false): String {
        return applyPreparedBackupImport(context, prepareBackupImport(context, fileName, bytes, restoreSettings))
    }

    /** Decode and stage immutable input off Main; publish repository state on its owning thread. */
    suspend fun importBackupBytesInBackground(context: Context, fileName: String, bytes: ByteArray, restoreSettings: Boolean = false): String {
        var staged: PreparedBackupImport.Content? = null
        var publicationStarted = false
        try {
            val prepared = withContext(Dispatchers.IO) {
                prepareBackupImport(context, fileName, bytes, restoreSettings).also {
                    staged = it as? PreparedBackupImport.Content
                }
            }
            return withContext(Dispatchers.Main.immediate) {
                publicationStarted = true
                applyPreparedBackupImport(context, prepared)
            }
        } finally {
            // Cancellation after staging must not leave an unused directory behind. Once
            // publication starts, its transaction decides whether recovery assets must stay.
            if (!publicationStarted) staged?.let { pending ->
                withContext(NonCancellable + Dispatchers.IO) { pending.assetDir.deleteRecursively() }
            }
        }
    }

    internal sealed interface PreparedBackupImport {
        data class Failure(val message: String) : PreparedBackupImport
        data class Content(
            val root: JSONObject,
            val bankRepairs: List<QuizContentSanitizer.BankQuestionIdRepair>,
            val zipAssets: Map<String, ByteArray>,
            val assetDir: File,
            val settings: Map<String, String>
        ) : PreparedBackupImport
    }

    /** Reads no live repository collections and never publishes observable state. */
    internal fun prepareBackupImport(context: Context, fileName: String, bytes: ByteArray, restoreSettings: Boolean): PreparedBackupImport {
        if (bytes.isEmpty()) return PreparedBackupImport.Failure("导入失败：文件内容为空。")
        val isZip = isZipBackup(fileName, bytes)
        val limit = if (isZip) BACKUP_TOTAL_LIMIT else BACKUP_JSON_LIMIT
        if (bytes.size > limit) return PreparedBackupImport.Failure("导入失败：备份超过 ${limit / (1024 * 1024)} MiB。")
        if (File(context.noBackupFilesDir, "cloud_restore_safety/pending.json").exists()) {
            return PreparedBackupImport.Failure("导入失败：请重启应用，完成上次恢复回滚后重试。")
        }
        return if (isZip) {
            prepareBackupZip(context, bytes, restoreSettings)
        } else {
            prepareBackupJson(context, bytes.toString(Charsets.UTF_8), emptyMap(), restoreSettings)
        }
    }

    internal fun isZipBackup(fileName: String, bytes: ByteArray): Boolean =
        fileName.endsWith(".zip", ignoreCase = true) || looksLikeZip(bytes)

    fun parseImportJsonBank(rawText: String): QuizBank? {
        return parseImportJsonPreview(rawText)?.banks?.singleOrNull()
    }

    fun parseImportJsonPreview(rawText: String): JsonImportPreview? {
        return runCatching { parseStandaloneJsonPreview(rawText) }.getOrNull()
    }

    private fun parseStandaloneJsonPreview(rawText: String): JsonImportPreview? {
        val text = rawText.trim()
        if (text.isBlank()) return null

        return if (text.startsWith("[")) {
            val array = JSONArray(text)
            if (looksLikeBankArray(array)) {
                val parsedBanks = contentCodec.parseBanksJson(array.toString())
                if (parsedBanks.isEmpty()) return null
                JsonImportPreview(
                    banks = parsedBanks,
                    kind = "multi_bank_array",
                    message = "检测到多题库 JSON：共 ${parsedBanks.size} 个题库，将只导入题库内容。"
                )
            } else {
                val bank = parseStandaloneQuestionArrayBank(array) ?: return null
                JsonImportPreview(
                    banks = listOf(bank),
                    kind = "question_array",
                    message = "检测到题目数组 JSON：共 ${bank.questions.size} 题，将导入为一个新题库。"
                )
            }
        } else {
            val root = JSONObject(text)
            val banksArray = root.optJSONArray("banks")
            val standaloneBank = parseStandaloneBankJsonObject(root)
            when {
                standaloneBank != null -> JsonImportPreview(
                    banks = listOf(standaloneBank),
                    kind = "single_bank",
                    message = "检测到 JSON 单题库：${standaloneBank.name}，共 ${standaloneBank.questions.size} 题。"
                )
                banksArray != null -> {
                    val parsedBanks = contentCodec.parseBanksJson(banksArray.toString())
                    if (parsedBanks.isEmpty()) return null
                    val webBackup = isWebBackupJson(root)
                    JsonImportPreview(
                        banks = parsedBanks,
                        kind = if (webBackup) "web_backup" else "multi_bank_backup",
                        message = if (webBackup) {
                            "检测到 Web 备份包：共 ${parsedBanks.size} 个题库；将同步可映射的错题本、收藏夹和学习记录，平台专用设置不会跨端覆盖。"
                        } else {
                            "检测到多题库 JSON：共 ${parsedBanks.size} 个题库，将只导入题库内容。"
                        }
                    )
                }
                else -> null
            }
        }
    }

    private fun parseStandaloneJsonBanks(rawText: String): List<QuizBank> {
        return parseStandaloneJsonPreview(rawText)?.banks.orEmpty()
    }

    private fun looksLikeBankArray(array: JSONArray): Boolean {
        if (array.length() == 0) return false
        val firstObject = array.optJSONObject(0) ?: return false
        return firstObject.optJSONArray("questions") != null
    }

    private fun isWebBackupJson(root: JSONObject): Boolean {
        if (!root.has("banks")) return false
        val kind = root.optString("kind")
        if (kind.startsWith("shiti_quiz_web") || root.has("crossPlatform")) return true
        if (kind.startsWith("shiti_quiz")) return false
        if (root.optJSONArray("favoriteQuestions") != null || root.optJSONArray("studyRecords") != null) return false
        val appName = root.optString("app")
        return appName.equals("拾题", ignoreCase = true) ||
            root.has("schemaVersion") ||
            root.has("exportType") ||
            root.has("settings") ||
            root.has("favorites") ||
            root.has("records")
    }

    private fun parseStandaloneQuestionArrayBank(array: JSONArray): QuizBank? {
        val questions = contentCodec.parseQuestionsArray(array)
        if (questions.isEmpty()) return null
        return QuizContentSanitizer.sanitizeBank(
            QuizBank(
                id = "bank_json_${System.currentTimeMillis()}",
                name = "导入题库",
                groupName = DEFAULT_BANK_GROUP_NAME,
                questions = questions
            )
        )
    }

    private fun parseStandaloneBankJsonObject(root: JSONObject): QuizBank? {
        val questionsArray = root.optJSONArray("questions") ?: return null
        val questions = contentCodec.parseQuestionsArray(questionsArray)
        if (questions.isEmpty()) return null

        val rawName = listOf(
            root.optString("name"),
            root.optString("bankName"),
            root.optString("title")
        ).firstOrNull { it.isNotBlank() }.orEmpty()
        val rawGroupName = listOf(
            root.optString("groupName"),
            root.optString("group"),
            root.optString("category")
        ).firstOrNull { it.isNotBlank() }.orEmpty()

        return QuizContentSanitizer.sanitizeBank(
            QuizBank(
                id = root.optString("id").ifBlank { "bank_json_${System.currentTimeMillis()}" },
                name = rawName.ifBlank { "导入题库" },
                groupName = rawGroupName.ifBlank { DEFAULT_BANK_GROUP_NAME },
                questions = questions
            )
        )
    }

    private fun buildBackupZip(
        kind: String,
        selectedBanks: List<QuizBank>,
        includeWrongBook: Boolean,
        includeSlashedQuestions: Boolean,
        includeFavorites: Boolean,
        includeStudyRecords: Boolean,
        backupSnapshot: BackupExportSnapshot? = null
    ): ByteArray {
        val assetMapping = mutableMapOf<String, BackupAsset>()
        val root = buildBackupJson(
            kind = kind,
            selectedBanks = selectedBanks,
            includeWrongBook = includeWrongBook,
            includeSlashedQuestions = includeSlashedQuestions,
            includeFavorites = includeFavorites,
            includeStudyRecords = includeStudyRecords,
            assetMapping = assetMapping,
            backupSnapshot = backupSnapshot
        )
        val assets = assetMapping.values.toList()
        if (assets.size > BACKUP_ASSET_COUNT_LIMIT) {
            throw BackupExportException("一个备份最多包含 $BACKUP_ASSET_COUNT_LIMIT 张不同的图片。请分批导出题库。")
        }
        val jsonBytes = root.toString(2).toByteArray(Charsets.UTF_8)
        if (jsonBytes.size > BACKUP_JSON_LIMIT) {
            throw BackupExportException("备份中的题库和学习记录过大。请分批导出题库。")
        }
        var totalSize = jsonBytes.size.toLong()
        for (asset in assets) {
            if (!asset.file.isFile) throw BackupExportException("备份所需的图片已无法读取。请检查题库图片后重试。")
            val size = asset.file.length()
            if (size > BACKUP_ENTRY_LIMIT) {
                throw BackupExportException("单张图片超过 20 MiB。请压缩图片或更换后重试。")
            }
            totalSize += size
        }
        if (totalSize > BACKUP_TOTAL_LIMIT) {
            throw BackupExportException("备份内容超过 100 MiB。请分批导出题库。")
        }
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("backup.json"))
            zip.write(jsonBytes)
            zip.closeEntry()

            for (asset in assets) {
                zip.putNextEntry(ZipEntry(asset.backupPath))
                asset.file.inputStream().use { input -> input.copyTo(zip) }
                zip.closeEntry()
            }
        }
        if (output.size() > BACKUP_TOTAL_LIMIT) throw BackupExportException("备份文件超过 100 MiB。请分批导出题库。")
        return output.toByteArray()
    }

    private fun buildBackupJson(
        kind: String,
        selectedBanks: List<QuizBank>,
        includeWrongBook: Boolean,
        includeSlashedQuestions: Boolean,
        includeFavorites: Boolean,
        includeStudyRecords: Boolean,
        assetMapping: MutableMap<String, BackupAsset>?,
        backupSnapshot: BackupExportSnapshot? = null
    ): JSONObject {
        if (backupSnapshot == null) {
            appContext?.let { context ->
                check(AndroidQuizStorage.open(context).flush()) { "本地数据尚未保存，请重试保存后再导出备份。" }
            }
        }
        val root = JSONObject()
        root.put("app", "拾题")
        root.put("kind", kind)
        root.put("version", 3)
        root.put("schemaVersion", 3)
        root.put("crossPlatformSchemaVersion", 1)
        root.put("exportedBy", "native")
        root.put("exportedAt", System.currentTimeMillis())
        root.put("activeBankId", if (backupSnapshot == null) activeBankId else backupSnapshot.activeBankId)
        root.put("banks", JSONArray(contentCodec.banksToJson(selectedBanks, assetMapping)))
        if (includeWrongBook) root.put("wrongBook", JSONArray(contentCodec.wrongBookToJson(backupSnapshot?.wrongBook ?: wrongBook, assetMapping)))
        if (includeSlashedQuestions) root.put("slashedQuestions", JSONArray(contentCodec.slashedQuestionsToJson(backupSnapshot?.slashedQuestions ?: slashedQuestions)))
        if (includeFavorites) root.put("favoriteQuestions", JSONArray(contentCodec.favoriteQuestionsToJson(backupSnapshot?.favoriteQuestions ?: favoriteQuestions, assetMapping)))
        if (includeStudyRecords) {
            root.put("settings", JSONObject(backupSnapshot?.settings ?: backupSettings()))
            root.put("studyRecords", JSONArray(contentCodec.studyRecordsToJson(backupSnapshot?.studyRecords ?: studyRecords, assetMapping)))
            root.put("practiceSequentialProgress", JSONObject(contentCodec.sequentialProgressToJson(backupSnapshot?.practiceSequentialProgress ?: practiceSequentialProgress)))
            root.put("practiceReciteSequentialProgress", JSONObject(contentCodec.sequentialProgressToJson(backupSnapshot?.practiceReciteSequentialProgress ?: practiceReciteSequentialProgress)))
        }
        return root
    }

    private fun prepareBackupZip(context: Context, bytes: ByteArray, restoreSettings: Boolean): PreparedBackupImport {
        val entries = runCatching { validatedZipEntries(bytes) }
            .getOrElse { return PreparedBackupImport.Failure("导入失败：ZIP 备份无法读取。") }
        val jsonBytes = entries["backup.json"]
            ?: entries.entries.firstOrNull { it.key.endsWith(".json", ignoreCase = true) }?.value
            ?: return PreparedBackupImport.Failure("导入失败：ZIP 备份中没有 backup.json。")
        val assetEntries = entries.filterKeys { it.startsWith("assets/") }
        return prepareBackupJson(
            context, jsonBytes.toString(Charsets.UTF_8), assetEntries, restoreSettings, validateZipAssets = true
        )
    }

    private fun parseBackupTimeMillis(value: Any?, fallback: Long? = null): Long? {
        if (value == null || value == JSONObject.NULL) return fallback
        if (value is Number) return value.toLong().takeIf { it > 0 } ?: fallback
        val raw = value.toString().trim()
        if (raw.isBlank()) return fallback
        raw.toLongOrNull()?.takeIf { it > 0 }?.let { return it }
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd HH:mm:ss"
        )
        patterns.forEach { pattern ->
            val parsed = runCatching {
                java.text.SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }.parse(raw)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return fallback
    }

    private fun prepareBackupJson(
        context: Context,
        rawText: String,
        zipAssets: Map<String, ByteArray>,
        restoreSettings: Boolean = false,
        validateZipAssets: Boolean = false
    ): PreparedBackupImport {
        val text = rawText.trim()
        if (text.isBlank()) return PreparedBackupImport.Failure("导入失败：文件内容为空。")

        val root = runCatching {
            if (text.startsWith("[")) {
                val array = JSONArray(text)
                if (looksLikeBankArray(array)) {
                    JSONObject().put("banks", array)
                } else {
                    JSONObject()
                        .put("name", "导入题库")
                        .put("groupName", DEFAULT_BANK_GROUP_NAME)
                        .put("questions", array)
                }
            } else {
                JSONObject(text)
            }
        }.getOrElse { return PreparedBackupImport.Failure("导入失败：不是有效的 JSON / ZIP 备份文件。") }

        val settingsToRestore = if (restoreSettings) {
            root.optJSONObject("settings")?.let { values ->
                AndroidSettingsStore.safeBackupValues(values.keys().asSequence().mapNotNull { key ->
                    val value = values.opt(key)
                    if (value is String || value is Boolean || value is Number) key to value.toString() else null
                }.toMap())
            }.orEmpty()
        } else emptyMap()
        val isWebBackup = isWebBackupJson(root)
        val crossPlatformRoot = root.optJSONObject("crossPlatform")
        val canonicalStateRoot = crossPlatformRoot ?: root
        val preview = runCatching { parseStandaloneJsonPreview(text) }
            .getOrElse { return PreparedBackupImport.Failure("导入失败：题库数据无法解析。") }
        if (preview == null) {
            val noBanks = !root.has("banks") || root.optJSONArray("banks")?.length() == 0
            val canonicalRecords = canonicalStateRoot.optJSONArray("studyRecords")
            val validRecords = canonicalRecords != null && canonicalRecords.length() > 0 && runCatching {
                validateBackupEntries(JSONArray(), JSONArray(), canonicalRecords, JSONArray())
            }.isSuccess
            val legacyRecords = root.optJSONArray("records")
            val validLegacyRecords = isWebBackup && crossPlatformRoot == null && legacyRecords != null &&
                (0 until legacyRecords.length()).any { legacyRecords.optJSONObject(it) != null }
            if (!noBanks || root.has("questions") || (!validRecords && !validLegacyRecords)) {
                return PreparedBackupImport.Failure("导入失败：备份中没有可用题库或学习记录。")
            }
        }

        if (validateZipAssets) {
            val validAssets = runCatching {
                validateZipAssetReferences(root, preview, zipAssets)
            }.isSuccess
            if (!validAssets) return PreparedBackupImport.Failure("导入失败：ZIP 备份引用的图片缺失或无效。")
        }

        val assetDir = File(context.filesDir, "question_assets/backup_${UUID.randomUUID()}")
        try {
            check(assetDir.isDirectory || assetDir.mkdirs()) { "无法创建备份图片目录" }
            stageImportedZipAssets(zipAssets, assetDir)
            val repairs = preview?.banks.orEmpty()
                .map { normalizeImportedBankAssets(it, zipAssets, assetDir) }
                .map(QuizContentSanitizer::sanitizeBankWithQuestionIdRepair)
            return PreparedBackupImport.Content(root, repairs, zipAssets, assetDir, settingsToRestore)
        } catch (_: Exception) {
            assetDir.deleteRecursively()
            return PreparedBackupImport.Failure("导入失败：备份图片无法写入，请检查可用存储空间后重试。")
        }
    }

    /** Must run on the repository's owning (UI) thread, after background preparation completes. */
    internal fun applyPreparedBackupImport(context: Context, prepared: PreparedBackupImport): String {
        if (prepared is PreparedBackupImport.Failure) return prepared.message
        prepared as PreparedBackupImport.Content
        val root = prepared.root
        val zipAssets = prepared.zipAssets
        val assetDir = prepared.assetDir
        val settingsToRestore = prepared.settings
        var retainAssets = false
        try {
            appContext = context.applicationContext
            if (File(context.noBackupFilesDir, "cloud_restore_safety/pending.json").exists()) {
                return "导入失败：请重启应用，完成上次恢复回滚后重试。"
            }
            // 导入副本会重置当前练习；先把已作答题目和顺序进度结算保留，记录会随本次合并一起保存。
            if (!finishPracticeSessionIfNeeded()) {
                return "导入失败：当前练习记录或进度尚未保存，请重试保存后再导入。"
            }
            val preferences = AndroidQuizStorage.open(context).values()
            val previous = (contentPreferenceKeys + settingsToRestore.keys).associateWith { preferences.getString(it, null) }
            var writeAttempted = false
            val message = try {
                Snapshot.withMutableSnapshot {
                    val result = mergeBackupCopy(root, prepared.bankRepairs, zipAssets, assetDir)
                    if (settingsToRestore.isNotEmpty()) applyBackupSettings(settingsToRestore)
                    val replacement = contentPreferences(currentBackupContent()) + settingsToRestore
                    writeAttempted = true
                    check(writeContentPreferences(context, replacement)) { "无法保存本地变更" }
                    if (settingsToRestore.isEmpty()) result else "$result 已恢复 ${settingsToRestore.size} 项学习与外观偏好，本机接口和密钥保留。"
                }
            } catch (_: Exception) {
                val rolledBack = !writeAttempted || runCatching { writeContentPreferences(context, previous) }.getOrDefault(false)
                retainAssets = !rolledBack
                return if (rolledBack) "导入失败：无法保存备份副本，请检查文件和可用存储空间后重试。"
                else "导入失败：磁盘写入状态无法确认，请释放存储空间并重启应用后检查。"
            }
            retainAssets = true
            resetPracticeState()
            resetExam()
            return message
        } finally {
            // Includes failures while settling the old session or draining pending writes,
            // before the import transaction starts. Keep assets if disk rollback is uncertain.
            if (!retainAssets) assetDir.deleteRecursively()
        }
    }

    private fun mergeBackupCopy(
        root: JSONObject,
        importedBankRepairs: List<QuizContentSanitizer.BankQuestionIdRepair>,
        zipAssets: Map<String, ByteArray>,
        assetDir: File
    ): String {
        val crossPlatformRoot = root.optJSONObject("crossPlatform")
        val canonicalStateRoot = crossPlatformRoot ?: root
        val importedBanks = importedBankRepairs.map { it.bank }
        val importedRepairByBankId = importedBankRepairs.associateBy { it.bank.id }
        val idMap = mutableMapOf<String, String>()
        val now = System.currentTimeMillis()
        val importedNamesByGroup = mutableMapOf<String, MutableSet<String>>()
        val addedBanks = importedBanks.mapIndexed { index, bank ->
            val newId = "bank_${now}_$index"
            idMap[bank.id] = newId
            val cleanGroupName = QuizContentSanitizer.normalizeBankGroupName(bank.groupName)
            val reservedNames = importedNamesByGroup.getOrPut(cleanGroupName) { mutableSetOf() }
            val cleanName = uniqueImportedBankName(
                rawName = bank.name,
                groupName = cleanGroupName,
                reservedNames = reservedNames
            )
            reservedNames += cleanName
            bank.copy(
                id = newId,
                name = cleanName,
                groupName = cleanGroupName
            )
        }
        val existingGroups = banks.mapTo(mutableSetOf()) { QuizContentSanitizer.normalizeBankGroupName(it.groupName) }
        banks.addAll(addedBanks)
        importPracticeProgress(canonicalStateRoot, idMap, addedBanks, existingGroups)
        val importedActiveBankId = root.optString("activeBankId")
        val mappedActiveBankId = idMap[importedActiveBankId]
        if (mappedActiveBankId != null) activeBankId = mappedActiveBankId
        else if (activeBankId == null && addedBanks.isNotEmpty()) activeBankId = addedBanks.first().id

        // 旧 Web 备份没有 crossPlatform 时，按旧对象结构映射状态。
        var importedStateCount = 0
        if (crossPlatformRoot == null && isWebBackupJson(root)) {
            // Web wrongBook: {bankId: [{id, wrongCount, rightCount, lastWrongAt, lastCorrectAt, status}]}
            val webWrongBookObj = root.optJSONObject("wrongBook")
            if (webWrongBookObj != null) {
                val importedWrongBook = mutableListOf<WrongQuestionEntry>()
                val bankIdKeys = webWrongBookObj.keys()
                while (bankIdKeys.hasNext()) {
                    val originalBankId = bankIdKeys.next()
                    val mappedBankId = idMap[originalBankId] ?: continue
                    val mappedBank = addedBanks.firstOrNull { it.id == mappedBankId } ?: continue
                    val entries = webWrongBookObj.optJSONArray(originalBankId) ?: continue
                    for (k in 0 until entries.length()) {
                        val entry = entries.optJSONObject(k) ?: continue
                        val qid = entry.optString("id")
                        val repair = importedRepairByBankId[originalBankId]
                        val repairedQuestion = QuizContentSanitizer.resolveRepairedQuestionByLegacyId(qid, repair)
                        val question = repairedQuestion
                            ?.let { repaired -> mappedBank.questions.firstOrNull { it.id == repaired.id } }
                            ?: mappedBank.questions.firstOrNull { it.id == qid }
                            ?: continue
                        importedWrongBook.add(
                            WrongQuestionEntry(
                                bankId = mappedBankId,
                                bankName = mappedBank.name,
                                question = question,
                                lastAnswer = emptyList(),
                                source = "web-backup",
                                timestamp = parseBackupTimeMillis(entry.opt("lastWrongAt"), System.currentTimeMillis()) ?: System.currentTimeMillis(),
                                wrongCount = entry.optInt("wrongCount", 1),
                                rightCount = entry.optInt("rightCount", 0),
                                reviewRightCount = entry.optInt("reviewRightCount", 0),
                                streakCorrectCount = entry.optInt("streakCorrectCount", 0),
                                lastWrongAt = parseBackupTimeMillis(entry.opt("lastWrongAt"), System.currentTimeMillis()) ?: System.currentTimeMillis(),
                                lastCorrectAt = if (entry.has("lastCorrectAt") && !entry.isNull("lastCorrectAt")) parseBackupTimeMillis(entry.opt("lastCorrectAt")) else null,
                                status = entry.optString("status", "未掌握").ifBlank { "未掌握" },
                                lastReviewedAt = if (entry.has("lastReviewedAt") && !entry.isNull("lastReviewedAt")) parseBackupTimeMillis(entry.opt("lastReviewedAt")) else null,
                                nextReviewAt = if (entry.has("nextReviewAt") && !entry.isNull("nextReviewAt")) parseBackupTimeMillis(entry.opt("nextReviewAt")) else null,
                                reviewLevel = entry.optInt("reviewLevel", 0)
                            )
                        )
                    }
                }
                wrongBook.addAll(0, importedWrongBook)
                importedStateCount += importedWrongBook.size
            }
            // Web favorites: {bankId: [questionId, ...]}
            val webFavoritesObj = root.optJSONObject("favorites")
            if (webFavoritesObj != null) {
                val importedFavorites = mutableListOf<FavoriteQuestionEntry>()
                val bankIdKeys = webFavoritesObj.keys()
                while (bankIdKeys.hasNext()) {
                    val originalBankId = bankIdKeys.next()
                    val mappedBankId = idMap[originalBankId] ?: continue
                    val mappedBank = addedBanks.firstOrNull { it.id == mappedBankId } ?: continue
                    val qids = webFavoritesObj.optJSONArray(originalBankId) ?: continue
                    for (k in 0 until qids.length()) {
                        val qid = qids.optString(k)
                        val repair = importedRepairByBankId[originalBankId]
                        val repairedQuestion = QuizContentSanitizer.resolveRepairedQuestionByLegacyId(qid, repair)
                        val question = repairedQuestion
                            ?.let { repaired -> mappedBank.questions.firstOrNull { it.id == repaired.id } }
                            ?: mappedBank.questions.firstOrNull { it.id == qid }
                            ?: continue
                        importedFavorites.add(FavoriteQuestionEntry(question = question, bankId = mappedBankId, bankName = mappedBank.name, favoritedAt = System.currentTimeMillis()))
                    }
                }
                favoriteQuestions.addAll(0, importedFavorites)
                importedStateCount += importedFavorites.size
            }
            // Web records: resolve questionId back to the imported bank so record details remain usable.
            val webRecords = root.optJSONArray("records")
            if (webRecords != null) {
                val importedRecords = mutableListOf<StudyRecord>()
                for (k in 0 until webRecords.length()) {
                    val rec = webRecords.optJSONObject(k) ?: continue
                    val originalBankId = rec.optString("bankId")
                    val mappedBankId = idMap[originalBankId] ?: originalBankId
                    val mappedBank = addedBanks.firstOrNull { it.id == mappedBankId }
                    val details = rec.optJSONArray("details")
                    val questionResults = if (details != null) {
                        buildList {
                            for (d in 0 until details.length()) {
                                val detail = details.optJSONObject(d) ?: continue
                                val nestedQuestion = (detail.optJSONObject("nativeQuestion") ?: detail.optJSONObject("question"))
                                    ?.let { runCatching { contentCodec.parseQuestion(it) }.getOrNull() }
                                val questionId = detail.optString("questionId")
                                val originalSourceBankId = detail.optString("sourceBankId").ifBlank { originalBankId }
                                val mappedSourceBankId = idMap[originalSourceBankId] ?: originalSourceBankId
                                val detailSourceBank = addedBanks.firstOrNull { it.id == mappedSourceBankId }
                                val repair = importedRepairByBankId[originalSourceBankId]
                                val resolvedQuestion = nestedQuestion?.let { reference ->
                                    val repaired = QuizContentSanitizer.resolveRepairedQuestion(reference, repair)
                                    normalizeImportedQuestionAssets(reference.copy(id = repaired?.id ?: reference.id), zipAssets, assetDir)
                                }
                                    ?: QuizContentSanitizer.resolveRepairedQuestionByLegacyId(questionId, repair)
                                        ?.let { repaired -> detailSourceBank?.questions?.firstOrNull { it.id == repaired.id } }
                                    ?: detailSourceBank?.questions?.firstOrNull { it.id == questionId }
                                    ?: Question(
                                        id = questionId.ifBlank { "record_question_${k}_$d" },
                                        type = contentCodec.parseQuestionType(detail.optString("type")),
                                        question = detail.optString("question"),
                                        answer = detail.optJSONArray("answer")?.let { arr ->
                                            buildList { for (i in 0 until arr.length()) add(arr.optString(i)) }
                                        }.orEmpty(),
                                        blankAnswers = contentCodec.parseNestedStringArray(detail.optJSONArray("blankAnswers")),
                                        category = detail.optString("category")
                                    )
                                val chosen = detail.optJSONArray("chosen")?.let { arr ->
                                    buildList { for (i in 0 until arr.length()) add(arr.optString(i)) }
                                }.orEmpty()
                                val referenceAnswer = detail.optJSONArray("answer")?.let { arr ->
                                    buildList { for (i in 0 until arr.length()) add(arr.optString(i)) }
                                }.orEmpty()
                                add(
                                    StudyQuestionResult(
                                        question = resolvedQuestion,
                                        userAnswer = chosen,
                                        userBlankAnswers = contentCodec.parseOrderedStringArray(detail.optJSONArray("userBlankAnswers")).ifEmpty {
                                            if (MultiBlankSupport.hasStructuredAnswers(resolvedQuestion)) chosen else emptyList()
                                        },
                                        correct = detail.optBoolean("correct"),
                                        answerText = if (MultiBlankSupport.hasStructuredAnswers(resolvedQuestion)) {
                                            MultiBlankSupport.expectedAnswerText(resolvedQuestion.blankAnswers)
                                        } else {
                                            referenceAnswer.joinToString(" / ")
                                        },
                                        earnedScore = if (detail.has("score") && !detail.isNull("score")) detail.optDouble("score") else null,
                                        maxScore = if (detail.has("fullScore") && !detail.isNull("fullScore")) detail.optDouble("fullScore") else null,
                                        autoScored = detail.optBoolean("autoScored", true),
                                        sourceBankId = detailSourceBank?.id ?: mappedSourceBankId.ifBlank { mappedBankId },
                                        sourceBankName = detailSourceBank?.name ?: detail.optString("sourceBankName")
                                            .ifBlank { mappedBank?.name.orEmpty() }
                                    )
                                )
                            }
                        }
                    } else emptyList()
                    importedRecords.add(
                        StudyRecord(
                            id = rec.optString("id", "rec_${System.currentTimeMillis()}_$k"),
                            bankId = mappedBankId.ifBlank { null },
                            bankName = rec.optString("bankName").ifBlank { mappedBank?.name.orEmpty() },
                            source = "web",
                            title = rec.optString("mode", "练习"),
                            total = rec.optInt("total", questionResults.size),
                            correct = rec.optInt("correct", questionResults.count { it.correct }),
                            timestamp = parseBackupTimeMillis(rec.opt("timestamp"), null)
                                ?: parseBackupTimeMillis(rec.opt("date"), System.currentTimeMillis())
                                ?: System.currentTimeMillis(),
                            durationSeconds = rec.optInt("duration").takeIf { it > 0 },
                            autoSubmitted = rec.optBoolean("autoSubmitted"),
                            startedAt = if (rec.has("startedAt") && !rec.isNull("startedAt")) parseBackupTimeMillis(rec.opt("startedAt")) else null,
                            earnedScore = if (rec.has("score") && !rec.isNull("score")) rec.optDouble("score") else null,
                            totalScore = if (rec.has("totalScore") && !rec.isNull("totalScore")) rec.optDouble("totalScore") else null,
                            questionResults = questionResults,
                            scopeType = rec.optString("scopeType").ifBlank { null },
                            scopeName = rec.optString("scopeName").ifBlank { null }
                        )
                    )
                }
                addImportedStudyRecords(importedRecords)
                importedStateCount += importedRecords.size
            }
            return if (importedStateCount > 0) {
                "已导入 ${addedBanks.size} 个题库；已同步错题本、收藏夹和记录。"
            } else {
                "已导入 ${addedBanks.size} 个题库。"
            }
        }

        val importedWrongBook = canonicalStateRoot.optJSONArray("wrongBook")?.let { array ->
            runCatching { contentCodec.parseWrongBookJson(array.toString()) }.getOrDefault(emptyList())
        }.orEmpty()
        val mappedWrongBook = importedWrongBook.mapNotNull { entry ->
            val mappedBankId = idMap[entry.bankId] ?: return@mapNotNull null
            val mappedBank = addedBanks.firstOrNull { it.id == mappedBankId }
            val mappedBankName = mappedBank?.name ?: entry.bankName
            val originalBankId = entry.bankId
            val repair = importedRepairByBankId[originalBankId]
            val mappedQuestion = QuizContentSanitizer.resolveRepairedQuestion(entry.question, repair)
                ?.let { repaired -> mappedBank?.questions?.firstOrNull { it.id == repaired.id } }
                ?: mappedBank?.questions?.firstOrNull { it.id == entry.question.id }
                ?: normalizeImportedQuestionAssets(entry.question, zipAssets, assetDir)
            QuizContentSanitizer.sanitizeWrongEntry(
                entry.copy(
                    bankId = mappedBankId,
                    bankName = mappedBankName,
                    question = mappedQuestion
                )
            )
        }
        wrongBook.addAll(0, mappedWrongBook)

        val importedSlashedQuestions = canonicalStateRoot.optJSONArray("slashedQuestions")?.let { array ->
            runCatching { contentCodec.parseSlashedQuestionsJson(array.toString()) }.getOrDefault(emptyList())
        }.orEmpty()
        val mappedSlashedQuestions = importedSlashedQuestions.mapNotNull { entry ->
            val mappedBankId = idMap[entry.bankId] ?: return@mapNotNull null
            val mappedBank = addedBanks.firstOrNull { it.id == mappedBankId } ?: return@mapNotNull null
            val repair = importedRepairByBankId[entry.bankId]
            val repairedQuestionKey = QuizContentSanitizer.resolveRepairedQuestionByLegacyId(entry.questionKey, repair)?.id ?: entry.questionKey
            if (mappedBank.questions.none { question -> QuizContentSanitizer.questionKey(question) == repairedQuestionKey }) return@mapNotNull null
            entry.copy(bankId = mappedBankId, questionKey = repairedQuestionKey)
        }.let { QuizContentSanitizer.sanitizeSlashedEntries(it, addedBanks) }
        slashedQuestions.addAll(0, mappedSlashedQuestions)

        val importedFavorites = canonicalStateRoot.optJSONArray("favoriteQuestions")?.let { array ->
            runCatching { contentCodec.parseFavoriteQuestionsJson(array.toString()) }.getOrDefault(emptyList())
        }.orEmpty()
        val mappedFavorites = importedFavorites.mapNotNull { entry ->
            val mappedBankId = idMap[entry.bankId] ?: return@mapNotNull null
            val mappedBank = addedBanks.firstOrNull { it.id == mappedBankId }
            val mappedBankName = mappedBank?.name ?: entry.bankName
            val originalBankId = entry.bankId
            val repair = importedRepairByBankId[originalBankId]
            val mappedQuestion = QuizContentSanitizer.resolveRepairedQuestion(entry.question, repair)
                ?.let { repaired -> mappedBank?.questions?.firstOrNull { it.id == repaired.id } }
                ?: mappedBank?.questions?.firstOrNull { it.id == entry.question.id }
                ?: normalizeImportedQuestionAssets(entry.question, zipAssets, assetDir)
            QuizContentSanitizer.sanitizeFavoriteEntry(
                entry.copy(
                    bankId = mappedBankId,
                    bankName = mappedBankName,
                    question = mappedQuestion
                )
            )
        }
        favoriteQuestions.addAll(0, mappedFavorites)

        val importedRecords = canonicalStateRoot.optJSONArray("studyRecords")?.let { array ->
            runCatching { contentCodec.parseStudyRecordsJson(array.toString()) }.getOrDefault(emptyList())
        }.orEmpty()
        val mappedRecords = importedRecords.map { record ->
            val mappedBankId = record.bankId?.let { originalId -> idMap[originalId] ?: originalId }
            val mappedBank = mappedBankId?.let { id -> addedBanks.firstOrNull { it.id == id } }
            val mappedBankName = mappedBank?.name ?: record.bankName
            record.copy(
                bankId = mappedBankId,
                bankName = mappedBankName,
                questionResults = record.questionResults.map { result ->
                    val mappedSourceBankId = result.sourceBankId?.let { originalId -> idMap[originalId] ?: originalId }
                        ?: mappedBankId
                    val mappedSourceBank = mappedSourceBankId?.let { id -> addedBanks.firstOrNull { it.id == id } }
                    val originalSourceBankId = result.sourceBankId ?: record.bankId
                    val repair = originalSourceBankId?.let { importedRepairByBankId[it] }
                    // 记录里的题目是交卷时的快照，只调整引用的编号和图片路径。
                    val repaired = QuizContentSanitizer.resolveRepairedQuestion(result.question, repair)
                    val snapshot = result.question.copy(id = repaired?.id ?: result.question.id)
                    val mappedQuestion = normalizeImportedQuestionAssets(snapshot, zipAssets, assetDir)
                    result.copy(
                        question = mappedQuestion,
                        sourceBankId = mappedSourceBank?.id ?: mappedSourceBankId,
                        sourceBankName = mappedSourceBank?.name ?: result.sourceBankName
                    )
                }
            )
        }
        addImportedStudyRecords(mappedRecords)

        return "已导入 ${addedBanks.size} 个题库" +
            if (mappedWrongBook.isNotEmpty() || mappedSlashedQuestions.isNotEmpty() || mappedFavorites.isNotEmpty() || mappedRecords.isNotEmpty()) {
                "，同时恢复 ${mappedWrongBook.size} 条错题、${mappedSlashedQuestions.size} 条斩题、${mappedFavorites.size} 条收藏、${mappedRecords.size} 条记录。"
            } else {
                "。"
            }
    }

    private fun remapBankAssets(bank: QuizBank, zipAssets: Map<String, ByteArray>, assetDir: File): QuizBank {
        return bank.copy(questions = bank.questions.map { remapQuestionAssets(it, zipAssets, assetDir) })
    }

    private fun importPracticeProgress(
        state: JSONObject,
        bankIds: Map<String, String>,
        addedBanks: List<QuizBank>,
        existingGroups: Set<String>
    ) {
        for ((field, destination) in listOf(
            "practiceSequentialProgress" to practiceSequentialProgress,
            "practiceReciteSequentialProgress" to practiceReciteSequentialProgress
        )) {
            val saved = runCatching { readBackupProgress(state, field) }.getOrDefault(emptyMap())
            val mapped = saved.mapNotNull { (key, index) ->
                val (scope, types) = QuizContentSanitizer.decodeSequentialProgressKey(key) ?: return@mapNotNull null
                val newScope = if (scope.startsWith("GROUP:")) {
                    val group = QuizContentSanitizer.normalizeBankGroupName(scope.removePrefix("GROUP:"))
                    // 已有分组的题序由本机题库决定，保留该组原有游标。
                    if (group in existingGroups) return@mapNotNull null
                    "GROUP:$group"
                } else {
                    val newId = bankIds[scope.removePrefix("BANK:")] ?: return@mapNotNull null
                    "BANK:$newId"
                }
                QuizContentSanitizer.encodeSequentialProgressKey(newScope, types) to index
            }.toMap()
            destination.putAll(QuizContentSanitizer.sanitizeSequentialProgress(mapped, addedBanks))
        }
    }

    private fun normalizeImportedBankAssets(bank: QuizBank, zipAssets: Map<String, ByteArray>, assetDir: File): QuizBank {
        return bank.copy(questions = bank.questions.map { normalizeImportedQuestionAssets(it, zipAssets, assetDir) })
    }

    fun normalizeImportedQuestionAssets(question: Question, zipAssets: Map<String, ByteArray>, assetDir: File): Question {
        val convertedQuestionText = convertEmbeddedDataImages(question, assetDir)
        val convertedStructuredImages = convertDataUriQuestionImages(convertedQuestionText, assetDir)
        return remapQuestionAssets(convertedStructuredImages, zipAssets, assetDir)
    }

    private fun stageImportedZipAssets(zipAssets: Map<String, ByteArray>, assetDir: File) {
        zipAssets.forEach { (path, bytes) ->
            require(path.startsWith("assets/") && SafeZipReader.isSafeEntryName(path)) { "Invalid backup asset path" }
            val outFile = File(assetDir, path)
            val parent = checkNotNull(outFile.parentFile)
            check(parent.isDirectory || parent.mkdirs()) { "Cannot create backup asset directory" }
            outFile.writeBytes(bytes)
            check(outFile.isFile && outFile.length() == bytes.size.toLong()) { "Backup asset write incomplete" }
        }
    }

    private fun remapQuestionAssets(question: Question, zipAssets: Map<String, ByteArray>, assetDir: File): Question {
        if (question.images.isEmpty() || zipAssets.isEmpty()) return question
        return question.copy(
            images = question.images.map { image ->
                val backupPath = image.localPath.replace("\\", "/").removePrefix("/")
                val imageBytes = zipAssets[backupPath]
                if (imageBytes == null) {
                    image
                } else {
                    // ZIP 中不同子目录的同名图片必须保留各自归属；所有写入已在发布题库前完成。
                    val outFile = File(assetDir, backupPath)
                    check(outFile.isFile && outFile.length() == imageBytes.size.toLong()) { "Backup asset missing after staging" }
                    image.copy(localPath = outFile.absolutePath, sizeBytes = outFile.length())
                }
            }
        )
    }

    private val embeddedDataImageRegex = Regex(
        """!\[([^\]]*)\]\((data:image/([A-Za-z0-9.+-]+);base64,([A-Za-z0-9+/=\r\n]+))\)""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private fun convertEmbeddedDataImages(question: Question, assetDir: File): Question {
        val rawQuestion = question.question
        if (!rawQuestion.contains("data:image/", ignoreCase = true)) return question
        val matches = embeddedDataImageRegex.findAll(stripMarkdownCodeExamples(rawQuestion)).toList()
        if (matches.isEmpty()) return question

        var nextOrder = (question.images.maxOfOrNull { it.order } ?: question.images.size) + 1
        val addedImages = mutableListOf<QuestionImage>()
        val replacements = matches.map { match ->
            val alt = match.groupValues[1].ifBlank { "题目图片$nextOrder" }
            val mimeSuffix = match.groupValues[3].lowercase(Locale.ROOT)
            val base64Text = match.groupValues[4].replace(Regex("""\s+"""), "")
            val bytes = runCatching { Base64.decode(base64Text, Base64.DEFAULT) }.getOrNull()
            val replacement = if (bytes == null || bytes.isEmpty()) {
                "【$alt】"
            } else {
                val ext = imageExtensionForMimeSuffix(mimeSuffix)
                val safeQuestionId = question.id.ifBlank { "question" }.replace(Regex("[^A-Za-z0-9_.-]"), "_")
                val imageId = "web_${safeQuestionId}_${nextOrder}_${System.currentTimeMillis()}"
                    .replace(Regex("[^A-Za-z0-9_.-]"), "_")
                    .take(96)
                val outFile = File(assetDir, "$imageId.$ext")
                val saved = runCatching { outFile.writeBytes(bytes) }.isSuccess
                if (saved) {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    addedImages.add(
                        QuestionImage(
                            id = imageId,
                            localPath = outFile.absolutePath,
                            sourceName = "$alt.$ext",
                            order = nextOrder,
                            width = bounds.outWidth.takeIf { it > 0 },
                            height = bounds.outHeight.takeIf { it > 0 },
                            sizeBytes = outFile.length()
                        )
                    )
                    nextOrder++
                    "\n【$alt】\n"
                } else {
                    "【$alt】"
                }
            }
            match to replacement
        }
        val cleaned = StringBuilder(rawQuestion)
        replacements.asReversed().forEach { (match, replacement) ->
            cleaned.replace(match.range.first, match.range.last + 1, replacement)
        }
        val cleanedQuestion = cleaned.toString().replace(Regex("""\n{3,}"""), "\n\n").trim()

        if (addedImages.isEmpty()) return question
        return question.copy(
            question = cleanedQuestion,
            images = question.images + addedImages
        )
    }

    private fun convertDataUriQuestionImages(question: Question, assetDir: File): Question {
        if (question.images.isEmpty()) return question
        var changed = false
        val convertedImages = question.images.mapIndexed { index, image ->
            val dataUri = image.localPath.trim()
            if (!dataUri.startsWith("data:image/", ignoreCase = true)) {
                image
            } else {
                val parsed = parseDataImageUri(dataUri)
                if (parsed == null) {
                    image
                } else {
                    val safeImageId = image.id.ifBlank { "json_image_${index + 1}" }
                        .replace(Regex("[^A-Za-z0-9_.-]"), "_")
                        .take(96)
                        .ifBlank { "json_image_${index + 1}" }
                    val outFile = File(assetDir, "$safeImageId.${parsed.extension}")
                    val saved = runCatching { outFile.writeBytes(parsed.bytes) }.isSuccess
                    if (saved) {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(parsed.bytes, 0, parsed.bytes.size, bounds)
                        changed = true
                        image.copy(
                            localPath = outFile.absolutePath,
                            sourceName = image.sourceName.ifBlank { "题目图片${index + 1}.${parsed.extension}" },
                            order = image.order.takeIf { it > 0 } ?: (index + 1),
                            width = image.width ?: bounds.outWidth.takeIf { it > 0 },
                            height = image.height ?: bounds.outHeight.takeIf { it > 0 },
                            sizeBytes = outFile.length()
                        )
                    } else {
                        image
                    }
                }
            }
        }
        return if (changed) question.copy(images = convertedImages) else question
    }

    private data class ParsedDataImage(
        val extension: String,
        val bytes: ByteArray
    )

    private fun parseDataImageUri(dataUri: String): ParsedDataImage? {
        val match = Regex(
            "^data:image/([A-Za-z0-9.+-]+);base64,([A-Za-z0-9+/=\\r\\n\\s]+)$",
            RegexOption.IGNORE_CASE
        ).find(dataUri.trim()) ?: return null
        val mimeSuffix = match.groupValues[1].lowercase(Locale.ROOT)
        if (!isAllowedDataImageMimeSuffix(mimeSuffix)) return null
        val base64Text = match.groupValues[2].replace(Regex("\\s+"), "")
        val bytes = runCatching { Base64.decode(base64Text, Base64.DEFAULT) }.getOrNull()
        if (bytes == null || bytes.isEmpty()) return null
        return ParsedDataImage(
            extension = imageExtensionForMimeSuffix(mimeSuffix),
            bytes = bytes
        )
    }

    private fun imageExtensionForMimeSuffix(mimeSuffix: String): String {
        return when (mimeSuffix.lowercase(Locale.ROOT)) {
            "jpeg", "jpg" -> "jpg"
            "png" -> "png"
            "gif" -> "gif"
            "webp" -> "webp"
            "bmp" -> "bmp"
            else -> "bin"
        }
    }

    private fun isAllowedDataImageMimeSuffix(mimeSuffix: String): Boolean {
        return when (mimeSuffix.lowercase(Locale.ROOT)) {
            "jpeg", "jpg", "png", "gif", "webp", "bmp" -> true
            else -> false
        }
    }

    private fun looksLikeZip(bytes: ByteArray): Boolean {
        return bytes.size >= 4 &&
            bytes[0] == 'P'.code.toByte() &&
            bytes[1] == 'K'.code.toByte() &&
            bytes[2] == 3.toByte() &&
            bytes[3] == 4.toByte()
    }


    fun clearAllLocalData(context: Context): String {
        appContext = context.applicationContext
        val pending = File(context.noBackupFilesDir, "cloud_restore_safety/pending.json")
        if (pending.exists()) return "清除失败：请重启应用，完成上次恢复回滚后重试。"
        val previous = currentBackupContent()
        val cleared = BackupContent(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), null)
        val prefs = AndroidQuizStorage.open(context).values()
        val previousPreferences = contentPreferenceKeys.associateWith { prefs.getString(it, null) }
        val committed = runCatching { writeContentPreferences(context, contentPreferences(cleared)) }.getOrDefault(false)
        if (!committed) {
            runCatching { writeContentPreferences(context, previousPreferences) }
            return "清除失败：无法保存本地变更，请检查可用存储空间后重试。"
        }
        PendingQuestionInkSaves.discardAll()
        publishBackupContent(cleared)
        resetRememberedWrongBookState()
        resetPracticeState()
        resetExam()
        persist()
        return if (removeClearedQuestionPictures(context, previous)) "已清除本地全部数据。"
        else "部分题图文件清理失败。题库和学习记录已清除。"
    }

    private fun removeClearedQuestionPictures(context: Context, before: BackupContent): Boolean {
        val declaredRoot = context.filesDir.absoluteFile.toPath().normalize()
        val canonicalRoot = runCatching { context.filesDir.canonicalFile.toPath() }.getOrElse { return false }
        val managedDirectories = setOf("question_assets", "review_images")
        val paths = contentQuestions(before).flatMap { it.images }.map { it.localPath }.distinct()
        var removed = true
        for (path in paths) {
            val file = File(path)
            if (!file.isAbsolute) continue
            try {
                val absolute = file.absoluteFile.toPath().normalize()
                val relative = when {
                    absolute.startsWith(declaredRoot) -> declaredRoot.relativize(absolute)
                    absolute.startsWith(canonicalRoot) -> canonicalRoot.relativize(absolute)
                    else -> continue
                }
                if (relative.nameCount < 2 || relative.getName(0).toString() !in managedDirectories) continue
                val target = file.canonicalFile
                // 只清理已保存题目引用的应用私有文件。预览、识别任务和备份目录另行管理。
                if (target.toPath() != canonicalRoot.resolve(relative) || !target.isFile) continue
                if (!BackupExportAssetLeaseRegistry.deferDeleteOrDelete(target)) removed = false
            } catch (_: java.io.IOException) {
                removed = false
            } catch (_: SecurityException) {
                removed = false
            } catch (_: java.nio.file.InvalidPathException) {
                // 外部或旧数据中的路径无法定位到应用管理的文件。
            }
        }
        return removed
    }


    private fun uniqueImportedBankName(
        rawName: String,
        groupName: String,
        reservedNames: Set<String> = emptySet()
    ): String {
        val cleanGroupName = QuizContentSanitizer.normalizeBankGroupName(groupName)
        val baseName = rawName.ifBlank { "导入题库" }
        val existingNames = banks
            .filter { QuizContentSanitizer.normalizeBankGroupName(it.groupName) == cleanGroupName }
            .map { it.name }
            .toSet()
            .plus(reservedNames)
        if (baseName !in existingNames) return baseName
        var index = 2
        var candidate: String
        do {
            candidate = "$baseName 导入$index"
            index += 1
        } while (candidate in existingNames)
        return candidate
    }


    private fun addImportedStudyRecords(records: List<StudyRecord>) {
        studyRecords.addAll(0, QuizContentSanitizer.ensureUniqueStudyRecordIds(records, studyRecords.map { it.id }))
    }


    companion object {
        private const val BACKUP_ENTRY_LIMIT = 20 * 1024 * 1024
        internal const val BACKUP_JSON_LIMIT = 150 * 1024 * 1024
        internal const val BACKUP_TOTAL_LIMIT = 100 * 1024 * 1024
        private const val BACKUP_ASSET_COUNT_LIMIT = 1000
        private const val BACKUP_COUNT_LIMIT = BACKUP_ASSET_COUNT_LIMIT + 1 // 包括 backup.json
    }
}
