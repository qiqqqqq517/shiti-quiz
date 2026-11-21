package com.shiti.quiz.state

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.model.QuestionType
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.Base64
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BackupRoundTripBoundaryTest {
    private val repository = QuizRepository
    private val context get() = RuntimeEnvironment.getApplication()
    private val pngText = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a9l8AAAAASUVORK5CYII="
    private val png = Base64.getDecoder().decode(pngText)

    @Before fun setUp() {
        repository.resetForTesting()
        assertTrue(context.getSharedPreferences("shiti_quiz_native", 0).edit().clear().commit())
        repository.init(context)
    }

    @After fun tearDown() = repository.resetForTesting()

    private fun single(index: Int) = Question(
        id = "audit-q$index",
        number = index.toString(),
        type = QuestionType.SINGLE,
        question = "第${index}题，请选择甲。",
        options = listOf(Option("A", "甲"), Option("B", "乙")),
        answer = listOf("A")
    )

    private fun zipEntries(bytes: ByteArray): Int = ZipInputStream(bytes.inputStream()).use { zip ->
        var count = 0
        while (zip.nextEntry != null) {
            count++
            zip.closeEntry()
        }
        count
    }

    @Test fun completeExportRemainsImportableWhenTheThousandthImageIsAdded() {
        val imageDir = File(context.filesDir, "question_assets/audit-pngs").apply { check(mkdirs()) }
        val questions = (1..1001).map { index ->
            val picture = File(imageDir, "q$index.png").apply { writeBytes(png) }
            single(index).copy(images = listOf(QuestionImage("audit-img$index", picture.absolutePath, picture.name,
                1, 1, 1, picture.length())))
        }
        repository.importBank(context, "一千张小图题库", questions.take(1000))
        val bankId = repository.banks.single().id
        val exported = repository.exportFullBackupZip()
        assertEquals(1001, zipEntries(exported))
        assertTrue(exported.size < 2 * 1024 * 1024)
        assertEquals(1000, repository.previewBackupBytes(exported).assetCount)

        val local = repository.importBackupBytes(context, "audit-full-backup.zip", exported)
        assertTrue(local, local.startsWith("已导入"))
        assertEquals(1000, repository.activeBank()?.questions?.size)
        assertTrue(repository.appendQuestionsToBank(context, bankId, questions.takeLast(1)))
        val error = assertThrows(IllegalArgumentException::class.java) { repository.exportBanksBackupZip(setOf(bankId)) }
        assertTrue(error.message.orEmpty().contains("1000"))
    }

    @Test fun clearingLocalDataRemovesManagedQuestionPictures() {
        val question = single(1).copy(question = "请看配图。 ![图](data:image/png;base64,$pngText)")
        repository.importBank(context, "图片题库", listOf(question))
        val saved = File(repository.banks.single().questions.single().images.single().localPath)
        assertTrue(saved.canonicalFile.toPath().startsWith(File(context.filesDir, "question_assets").canonicalFile.toPath()))
        assertArrayEquals(png, saved.readBytes())
        val activeDraft = File(context.filesDir, "question_assets/review-draft/preview.png").apply {
            check(requireNotNull(parentFile).mkdirs())
            writeBytes(png)
        }
        val unrelatedPicture = File(context.filesDir, "user-picture.png").apply { writeBytes(png) }
        val current = repository.banks.single().questions.single()
        assertTrue(repository.updateQuestion(context, repository.banks.single().id, current.copy(images = current.images +
            QuestionImage(localPath = unrelatedPicture.absolutePath, order = 2))))
        val sampleBackup = repository.exportFullBackupZip()
        assertTrue(repository.replaceContentFromBackupBytes(sampleBackup).startsWith("已覆盖恢复"))
        val safetyBackup = File(context.noBackupFilesDir, "cloud_restore_safety").listFiles()!!.single { it.extension == "zip" }
        val currentAssets = repository.banks.single().questions.single().images.map { File(it.localPath) }

        repository.clearAllLocalData(context)
        repository.resetForTesting()
        repository.init(context)
        assertTrue(repository.banks.isEmpty())
        currentAssets.forEach { image -> assertFalse("已清除全部本地数据后，应用导入的图片仍存在", image.exists()) }
        assertTrue(activeDraft.isFile)
        assertTrue(unrelatedPicture.isFile)
        assertTrue(saved.isFile)
        assertEquals(2, repository.previewBackupBytes(safetyBackup.readBytes()).assetCount)
        assertTrue(repository.replaceContentFromBackupBytes(safetyBackup.readBytes()).startsWith("已覆盖恢复"))
        repository.banks.single().questions.single().images.forEach { assertArrayEquals(png, File(it.localPath).readBytes()) }
    }

    @Test fun fullBackupRestoresSequentialProgressOnCleanInstall() {
        val questions = (1..3).map(::single)
        repository.importBank(context, "顺序练习题库", questions)
        repository.setPracticeReciteModeEnabled(context, false)
        repository.setPracticeOptionShuffleEnabled(context, false)
        val bankId = repository.banks.single().id
        assertTrue(repository.startSequentialPracticeSession(1, setOf(QuestionType.SINGLE), QuizRepository.SEQUENTIAL_START_FIRST))
        assertEquals("audit-q1", repository.currentPracticeQuestion()?.id)
        repository.toggleAnswer("A", multiple = false)
        assertTrue(repository.submitPracticeQuestion()?.correct == true)
        repository.completePracticeSession()
        assertEquals(1, repository.sequentialPracticeProgressValue("BANK:$bankId"))
        repository.setPracticeReciteModeEnabled(context, true)
        assertTrue(repository.startSequentialPracticeSession(3, setOf(QuestionType.SINGLE), QuizRepository.SEQUENTIAL_START_FIRST))
        repository.goToPracticeQuestion(2)
        repository.endPracticeSessionSavingSequentialProgress()
        assertEquals(2, repository.sequentialPracticeProgressValue("BANK:$bankId", reciteMode = true))
        repository.resetForTesting()
        repository.init(context)
        assertEquals(1, repository.sequentialPracticeProgressValue("BANK:$bankId", reciteMode = false))

        val exported = repository.exportFullBackupZip()
        assertEquals(1, repository.previewBackupBytes(exported).recordCount)
        repository.clearAllLocalData(context)
        val restored = repository.replaceContentFromBackupBytes(exported)
        assertTrue(restored, restored.startsWith("已覆盖恢复"))
        repository.resetForTesting()
        repository.init(context)
        assertEquals(1, repository.studyRecords.size)
        assertEquals(2, repository.sequentialPracticeProgressValue("BANK:$bankId", reciteMode = true))
        repository.setPracticeReciteModeEnabled(context, false)
        assertTrue(repository.startSequentialPracticeSession(1, setOf(QuestionType.SINGLE)))
        assertEquals("清除数据并覆盖恢复后，按上次进度应从第 2 题开始", "audit-q2", repository.currentPracticeQuestion()?.id)
    }

    @Test fun importingAsCopyRemapsFilteredProgressToNewBankWithoutReplacingExistingGroupProgress() {
        val questions = listOf(single(1), single(2).copy(type = QuestionType.JUDGE), single(3))
        val group = "同名分组"
        repository.importBank(context, "待备份", questions, groupName = group)
        val original = repository.banks.single().id
        val types = setOf(QuestionType.SINGLE)
        repository.setPracticeReciteModeEnabled(context, false)
        repository.setPracticeOptionShuffleEnabled(context, false)
        assertTrue(repository.startSequentialPracticeSession(1, types, QuizRepository.SEQUENTIAL_START_FIRST))
        repository.toggleAnswer("A", multiple = false)
        assertTrue(repository.submitPracticeQuestion()?.correct == true)
        repository.completePracticeSession()
        assertTrue(repository.setPracticeGroupScope(context, group))
        assertTrue(repository.startSequentialPracticeSession(1, types, QuizRepository.SEQUENTIAL_START_FIRST))
        repository.toggleAnswer("A", multiple = false)
        assertTrue(repository.submitPracticeQuestion()?.correct == true)
        repository.completePracticeSession()
        val archive = repository.exportFullBackupZip()
        repository.resetSequentialPracticeProgress(context)
        assertEquals(0, repository.sequentialPracticeProgressValue("FILTER:SINGLE:GROUP:$group"))

        val result = repository.importBackupBytes(context, "local-copy.zip", archive)
        assertTrue(result, result.startsWith("已导入"))
        val copied = repository.banks.single { it.id != original }.id
        assertEquals(0, repository.sequentialPracticeProgressValue("FILTER:SINGLE:GROUP:$group"))
        assertTrue(repository.setPracticeBankScope(context, copied))
        assertTrue(repository.startSequentialPracticeSession(1, types))
        assertEquals("audit-q3", repository.currentPracticeQuestion()?.id)
    }

    @Test fun malformedProgressIsRejectedBeforeReplacingContent() {
        repository.importBank(context, "原题库", (1..3).map(::single))
        val original = repository.banks.single()
        val archive = JSONObject(repository.exportFullBackupJson()).put("practiceSequentialProgress",
            JSONObject().put("BANK:${original.id}", "1"))
        val bytes = archive.toString().toByteArray()

        assertThrows(IllegalArgumentException::class.java) { repository.previewBackupBytes(bytes) }
        assertTrue(repository.replaceContentFromBackupBytes(bytes).startsWith("恢复失败"))
        assertEquals(listOf(original), repository.banks)
        assertFalse(File(context.noBackupFilesDir, "cloud_restore_safety").exists())
    }
}
