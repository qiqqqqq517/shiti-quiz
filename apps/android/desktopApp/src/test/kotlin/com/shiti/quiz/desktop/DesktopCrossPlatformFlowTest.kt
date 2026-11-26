package com.shiti.quiz.desktop

import com.shiti.quiz.compose.study.StudyMode
import com.shiti.quiz.compose.study.StudySelectionConfig
import com.shiti.quiz.compose.study.StudySession
import com.shiti.quiz.compose.study.selectStudyQuestions
import com.shiti.quiz.compose.study.studyQuestionKey
import com.shiti.quiz.data.BackupCodec
import com.shiti.quiz.data.DatabaseFactory
import com.shiti.quiz.data.DesktopDatabaseDriverFactory
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 独立临时数据库上的真实服务验收；不启动 Compose、窗口或外部服务。 */
class DesktopCrossPlatformFlowTest {
    private fun <T> withDatabase(file: File, action: (QuizDatabase) -> T): T {
        val driver = DesktopDatabaseDriverFactory(file).createDriver()
        return try {
            action(DatabaseFactory.create(driver))
        } finally {
            driver.close()
        }
    }

    private fun correctAnswers(question: Question): List<String> = when {
        question.type == QuestionType.CLOZE -> question.clozeItems.map { it.answer }
        question.blankAnswers.isNotEmpty() -> question.blankAnswers.map { it.first() }
        else -> question.answer
    }

    private fun assertMaterializedPictureAndInk(question: Question, root: File): ByteArray {
        val image = question.images.single()
        val file = File(image.localPath).canonicalFile
        assertTrue(file.toPath().startsWith(root.canonicalFile.toPath()))
        assertTrue(file.isFile)
        val decoded = assertNotNull(ImageIO.read(file))
        assertEquals(1, decoded.width)
        assertEquals(1, decoded.height)
        assertEquals(0xFF2855B1.toInt(), decoded.getRGB(0, 0))
        val stroke = question.inkStrokes.single()
        assertEquals("pen", stroke.tool)
        assertEquals(2.6f, stroke.widthDp)
        assertEquals(listOf(0.15f to 18f, 0.35f to 28f, 0.6f to 18f), stroke.points.map { it.x to it.yDp })
        return file.readBytes()
    }

    @Test
    fun phoneBackupFlowsThroughDesktopStudyZipExchangeAndDatabaseReopening() {
        val temporary = Files.createTempDirectory("shiti-background-parity-").toFile()
        try {
            val fixture = assertNotNull(javaClass.getResourceAsStream("/fixtures/phone-ui-smoke-fixture.json"))
                .use { it.readBytes() }
            val sourceFile = File(temporary, "source/quiz.sqlite")
            val sourceAssets = File(temporary, "source/question_assets")
            var examId = ""
            var practiceId = ""
            var originalImage = byteArrayOf()

            val archive = withDatabase(sourceFile) { database ->
                val catalog = QuestionBankStore(database)
                val study = StudyStore(database)
                val codec = BackupCodec(database, sourceAssets)
                val preview = codec.preview(fixture)
                assertEquals(2, preview.bankCount)
                assertEquals(6, preview.questionCount)
                assertEquals(2, preview.wrongCount)
                assertEquals(2, preview.favoriteCount)
                assertEquals(1, preview.slashedCount)
                assertEquals(2, preview.recordCount)
                codec.restore(fixture, replace = true)

                val banks = catalog.banks()
                val sources = banks.flatMap { bank -> catalog.bankQuestions(bank.id).map {
                    StudyQuestionRef(bank.id, bank.name, bank.groupName, it)
                } }
                // This legacy backup fixture contains six types, independently of later enum additions.
                assertEquals(setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.JUDGE,
                    QuestionType.BLANK, QuestionType.CLOZE, QuestionType.SHORT), sources.map { it.question.type }.toSet())
                assertEquals(2, sources.map { it.groupName }.distinct().size)
                val single = sources.single { it.question.id == "smoke-single" }
                originalImage = assertMaterializedPictureAndInk(single.question, sourceAssets)
                val blank = sources.single { it.question.type == QuestionType.BLANK }.question
                assertEquals(listOf(listOf("1", "一"), listOf("8", "八")), blank.blankAnswers)
                val cloze = sources.single { it.question.type == QuestionType.CLOZE }.question
                assertEquals(2, cloze.clozeItems.size)
                assertTrue(cloze.clozeItems.all { item -> item.options.map { it.key } == listOf("A", "B", "C", "D") })

                val slashed = study.slashed().map { "${it.bankId}#${it.questionKey}" }.toSet()
                val selected = selectStudyQuestions(sources, StudySelectionConfig(exam = true), slashedKeys = slashed)
                assertEquals(setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.BLANK, QuestionType.CLOZE),
                    selected.refs.map { it.question.type }.toSet())
                assertEquals(4, selected.refs.size)
                assertTrue(selected.refs.none { studyQuestionKey(it) in slashed || it.question.type == QuestionType.SHORT })

                val initialWrongCount = study.wrongEntries().single { it.question.id == single.question.id }.wrongCount
                var exam = StudySession.create(selected.refs, StudyMode.EXAM, "后台跨端考试", scopeType = "ALL",
                    durationMinutes = 5, startedAt = 10_000L, nowNanos = 1_000L)
                selected.refs.forEachIndexed { index, ref ->
                    val answer = if (ref.question.id == single.question.id) listOf("A") else correctAnswers(ref.question)
                    exam = exam.withAnswer(index, answer, nowNanos = 2_000L)
                    assertNull(exam.feedbackAt(index))
                }
                assertEquals(4, exam.answeredCount)
                exam = exam.prepareFinish(atMillis = 15_000L, atNanos = 5_000_001_000L)
                val pending = assertNotNull(exam.pendingRecord)
                examId = pending.id
                assertEquals(3, pending.correct)
                assertTrue(selected.refs.indices.all { exam.feedbackAt(it) == null })
                var settlements = 0
                exam = exam.settle { record -> settlements++; study.settleExam(record) }
                exam = exam.settle { record -> settlements++; study.settleExam(record) }
                assertEquals(1, settlements)
                assertTrue(exam.finished)
                assertTrue(selected.refs.indices.all { exam.feedbackAt(it) != null })
                assertFalse(study.settleExam(pending))
                assertEquals(initialWrongCount + 1, study.wrongEntries().single { it.question.id == single.question.id }.wrongCount)
                assertEquals(3, study.records().size)

                val favorite = study.favorites().single { it.question.type == QuestionType.CLOZE }
                val ref = sources.single { it.bankId == favorite.bankId && it.question.id == favorite.question.id }
                var practice = StudySession.create(listOf(ref), StudyMode.INSTANT, scopeType = "BANK", source = "收藏练习")
                    .withAnswer(0, correctAnswers(ref.question))
                    .submitCurrent { source, answers -> study.recordSubmission(source, answers, "收藏练习") }
                    .prepareFinish()
                practiceId = assertNotNull(practice.pendingRecord).id
                practice = practice.settle(study::saveRecord)
                assertTrue(practice.finished)
                val savedPractice = study.records().single { it.id == practiceId }
                assertEquals("收藏练习", savedPractice.source)
                assertEquals(ref.bankId, savedPractice.bankId)
                assertEquals(ref.bankId, savedPractice.questionResults.single().sourceBankId)
                assertEquals(ref.bankName, savedPractice.questionResults.single().sourceBankName)
                assertEquals(4, study.records().size)

                codec.exportZip().also {
                    assertEquals(1, codec.preview(it).assetCount)
                    assertEquals(4, codec.preview(it).recordCount)
                }
            }
            assertTrue(sourceFile.isFile && sourceFile.length() > 0)
            withDatabase(sourceFile) { database ->
                assertEquals(4, StudyStore(database).records().size)
                assertTrue(StudyStore(database).records().any { it.id == examId })
            }

            val restoredFile = File(temporary, "restored/quiz.sqlite")
            val restoredAssets = File(temporary, "restored/question_assets")
            withDatabase(restoredFile) { database ->
                BackupCodec(database, restoredAssets).restore(archive, replace = true)
                val restored = QuestionBankStore(database).bankQuestions("smoke-bank-math").single { it.id == "smoke-single" }
                assertContentEquals(originalImage, assertMaterializedPictureAndInk(restored, restoredAssets))
                assertFalse(restored.images.single().localPath.startsWith(sourceAssets.absolutePath))
            }
            withDatabase(restoredFile) { database ->
                val catalog = QuestionBankStore(database)
                val study = StudyStore(database)
                assertEquals(2, catalog.banks().size)
                assertEquals(6, catalog.banks().sumOf { catalog.bankQuestions(it.id).size })
                assertEquals(2, study.wrongEntries().size)
                assertEquals(2, study.favorites().size)
                assertEquals(1, study.slashed().size)
                assertEquals(4, study.records().size)
                val exam = study.records().single { it.id == examId }
                assertEquals("考试", exam.source)
                assertEquals(4, exam.total)
                assertEquals(3, exam.correct)
                assertTrue(exam.questionResults.all { it.autoScored && it.sourceBankId != null })
                assertEquals("收藏练习", study.records().single { it.id == practiceId }.source)
                assertEquals(1, study.progress("BANK:smoke-bank-math"))
                assertEquals(1, study.progress("GROUP:冒烟分组·综合题", recite = true))
                val restored = catalog.bankQuestions("smoke-bank-math").single { it.id == "smoke-single" }
                assertContentEquals(originalImage, assertMaterializedPictureAndInk(restored, restoredAssets))
            }
            assertTrue(restoredFile.isFile && restoredFile.length() > 0)
        } finally {
            temporary.deleteRecursively()
        }
    }
}
