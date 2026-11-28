package com.shiti.quiz.ui.screens

import com.shiti.quiz.ai.AiSingleQuestionAnalysis
import com.shiti.quiz.core.study.AnswerEvaluator
import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.SubQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PracticeTemporaryReferenceBoundaryTest {
    private val options = listOf(Option("A", "甲"), Option("B", "乙"), Option("C", "丙"))
    private fun suggestion(answer: String) = AiSingleQuestionAnalysis("q", answer, null, "解析", "HIGH", false, "")
    private fun cloze() = Question(
        id = "q", type = QuestionType.CLOZE, question = "___(1) ___(2)",
        clozeItems = listOf(ClozeItem(1, options), ClozeItem(2, listOf(Option("X", "丁"), Option("Y", "戊"))))
    )
    private fun reading() = Question(
        id = "q", type = QuestionType.READING, question = "阅读材料", subQuestions = listOf(
            SubQuestion(type = QuestionType.SINGLE, question = "单选", options = options),
            SubQuestion(type = QuestionType.MULTIPLE, question = "多选", options = options),
            SubQuestion(type = QuestionType.JUDGE, question = "判断", options = listOf(Option("A", "正确"), Option("B", "错误"))),
            SubQuestion(type = QuestionType.ORDERING, question = "排序", options = options)
        )
    )

    @Test fun clozeUsesEachSlotsOwnOptionsAndDoesNotWriteStandardAnswers() {
        val source = cloze()
        assertFalse(practiceQuestionHasUsableReferenceAnswer(source))
        val reference = practiceTemporaryAiReferenceAnswer(source, suggestion("A;X"))
        assertEquals(listOf("A", "X"), reference)
        assertTrue(AnswerEvaluator.evaluate(source, reference, temporaryReferenceAnswer = reference).correct)
        assertTrue(source.answer.isEmpty())
        assertTrue(source.clozeItems.all { it.answer.isEmpty() })
        val repeated = source.copy(clozeItems = listOf(ClozeItem(1, options), ClozeItem(2, options)))
        assertEquals(listOf("A", "A"), practiceTemporaryAiReferenceAnswer(repeated, suggestion("A;A")))
    }

    @Test fun clozeRejectsWrongCountKeysAndUnusableOptions() {
        val source = cloze()
        listOf("A", "A;X;Y", "A;B", "Z;X", "A;X because").forEach {
            assertTrue(it, practiceTemporaryAiReferenceAnswer(source, suggestion(it)).isEmpty())
        }
        val invalid = listOf(options.take(1), options + Option("A", "重复"), options + Option("D", ""))
        invalid.forEach { choices ->
            assertTrue(practiceTemporaryAiReferenceAnswer(source.copy(clozeItems = listOf(ClozeItem(1, choices))), suggestion("A")).isEmpty())
        }
    }

    @Test fun readingMapsEveryObjectiveSubquestionAndKeepsSourceUnchanged() {
        val source = reading()
        assertFalse(practiceQuestionHasUsableReferenceAnswer(source))
        val reference = practiceTemporaryAiReferenceAnswer(source, suggestion("""["B","AC","错误","BA"]"""))
        assertEquals(listOf("B", "AC", "错误", "BA"), reference)
        val result = AnswerEvaluator.evaluate(source, reference, temporaryReferenceAnswer = reference)
        assertTrue(result.autoScored)
        assertTrue(result.correct)
        assertTrue(source.subQuestions.all { it.answer.isEmpty() })
    }

    @Test fun readingJudgeWithoutExplicitOptionsUsesTemporaryReferenceOnly() {
        val source = Question(
            id = "q", type = QuestionType.READING, question = "阅读材料",
            subQuestions = listOf(SubQuestion(type = QuestionType.JUDGE, question = "材料中的结论成立。"))
        )
        val reference = practiceTemporaryAiReferenceAnswer(source, suggestion("""["正确"]"""))
        assertEquals(listOf("正确"), reference)
        assertTrue(AnswerEvaluator.evaluate(source, listOf("正确"), temporaryReferenceAnswer = reference).correct)
        assertFalse(AnswerEvaluator.evaluate(source, listOf("错误"), temporaryReferenceAnswer = reference).correct)
        assertTrue(source.subQuestions.single().answer.isEmpty())
        assertTrue(source.subQuestions.single().options.isEmpty())
        assertTrue(practiceTemporaryAiReferenceAnswer(source, suggestion("""["不能判断"]""")).isEmpty())
    }

    @Test fun readingRequiresStrictJsonCompleteCountAndKnownKeys() {
        val source = reading()
        listOf(
            """["B","AC","错误"]""", """["B","AC","错误","BA","A"]""",
            """["Z","AC","错误","BA"]""", """["B","AZ","错误","BA"]""",
            """["B","AC","错误","AA"]""", """["B","AC","错误",null]""",
            """["B","AC","错误",1]""", """["B","AC","错误",["B","A"]]""",
            """["B","AC","错误",""]""", """["B","AC","错误","BA"] trailing""",
            """['B','AC','错误','BA']""", """[B,AC,错误,BA]""",
            """["B","AC","错误","BA",]""", """{"answers":["B","AC","错误","BA"]}"""
        ).forEach { raw -> assertTrue(raw, practiceTemporaryAiReferenceAnswer(source, suggestion(raw)).isEmpty()) }
    }

    @Test fun readingRejectsSubjectiveMissingOrMalformedSubquestions() {
        val source = reading()
        listOf(
            source.subQuestions[0].copy(type = QuestionType.SHORT),
            source.subQuestions[0].copy(type = QuestionType.BLANK, blankAnswers = listOf(emptyList())),
            source.subQuestions[0].copy(question = ""),
            source.subQuestions[0].copy(options = emptyList()),
            source.subQuestions[0].copy(options = options + Option("A", "重复"))
        ).forEach { sub ->
            assertTrue(practiceTemporaryAiReferenceAnswer(source.copy(subQuestions = listOf(sub)), suggestion("""["A"]""")).isEmpty())
        }
        assertTrue(practiceTemporaryAiReferenceAnswer(source.copy(subQuestions = emptyList()), suggestion("[]")).isEmpty())
        assertTrue(practiceTemporaryAiReferenceAnswer(source.copy(subQuestions = List(65) { source.subQuestions[0] }), suggestion("[]")).isEmpty())
    }

    @Test fun nestedImageContentIsRejectedBeforeTemporaryGrading() {
        val source = reading()
        assertNull(practiceTemporaryAiContextIssue(source))
        listOf(
            source.copy(images = listOf(QuestionImage(localPath = "question.png"))),
            source.copy(question = "[[SHITI_IMAGE:img_0001]]"),
            source.copy(analysis = "<img src='question.png'>"),
            source.copy(subQuestions = listOf(source.subQuestions[0].copy(options = listOf(Option("A", "![题图](image.png)"), Option("B", "乙")))))
        ).forEach { imageQuestion ->
            assertNotNull(practiceTemporaryAiContextIssue(imageQuestion))
            assertTrue(practiceTemporaryAiReferenceAnswer(imageQuestion, suggestion("""["A"]""")).isEmpty())
        }
        val clozeImage = cloze().copy(clozeItems = listOf(ClozeItem(1, listOf(Option("A", "[[SHITI_IMAGE:img_0001]]"), Option("B", "乙")))))
        assertNotNull(practiceTemporaryAiContextIssue(clozeImage))
    }

    @Test fun unreviewedUncertainOrStaleAnalysisCannotGrade() {
        val source = cloze()
        val good = suggestion("A;X")
        listOf(
            good.copy(questionId = "other"), good.copy(needsReview = true),
            good.copy(confidence = "LOW"), good.copy(confidence = "unknown")
        ).forEach { assertTrue(practiceTemporaryAiReferenceAnswer(source, it).isEmpty()) }
        assertEquals(listOf("A", "X"), practiceTemporaryAiReferenceAnswer(source, good.copy(confidence = " medium ")))
    }

    @Test fun objectiveTemporaryReferenceNeverSilentlyDropsUnknownKeys() {
        listOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE).forEach { type ->
            val source = Question(id = "q", type = type, question = "选择", options = options)
            listOf("AZ", "A;Z", "A because").forEach {
                assertTrue(practiceTemporaryAiReferenceAnswer(source, suggestion(it)).isEmpty())
            }
            assertEquals(listOf("A"), practiceTemporaryAiReferenceAnswer(source, suggestion("A")))
        }
    }

    @Test fun blankTemporaryReferencesUseExplicitStemSlotsBeforeOldStructure() {
        val source = Question(id = "q", type = QuestionType.BLANK, question = "___ 与 ___")
        listOf(source, source.copy(blankAnswers = listOf(emptyList()))).forEach { blank ->
            val reference = practiceTemporaryAiReferenceAnswer(blank, suggestion("甲；乙"))
            assertEquals(listOf("甲", "乙"), reference)
            assertTrue(AnswerEvaluator.evaluate(blank, reference, temporaryReferenceAnswer = reference).correct)
            assertTrue(practiceTemporaryAiReferenceAnswer(blank, suggestion("甲")).isEmpty())
            assertTrue(practiceTemporaryAiReferenceAnswer(blank, suggestion("甲；乙；丙")).isEmpty())
        }
    }
}
