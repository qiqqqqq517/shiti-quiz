package com.shiti.quiz.data

import com.shiti.quiz.core.study.StudyAnswerResult
import com.shiti.quiz.core.study.StudyRecord

import com.shiti.quiz.data.testing.withDatabase
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import java.time.Instant
import java.time.ZoneId

class StudyStoreTest {
    @Test fun wrongAnswersAndFavoritesAreIsolatedByBankAndPersistAcrossStoreInstances() = withDatabase { ctx ->
        val database = ctx.database
        val study = ctx.study
        val question = Question(id = "same", type = QuestionType.SINGLE, question = "题干", answer = listOf("A"))
        val first = StudyQuestionRef("first", "甲", question = question)
        val second = StudyQuestionRef("second", "乙", question = question)
        study.recordSubmission(first, listOf("B"))
        study.toggleFavorite(first)
        study.setSlashed("second", "same", true)
        assertEquals("first", StudyStore(database).wrongEntries().single().bankId)
        assertTrue(StudyStore(database).isFavorited("first", "same"))
        assertFalse(study.isFavorited("second", "same"))
        assertTrue(study.isSlashed("second", "same"))
        study.recordSubmission(second, listOf("A"))
        assertEquals(1, study.wrongEntries().size)
        study.recordSubmission(first, listOf("A"))
        assertEquals("复习中", study.wrongEntries().single().status)
        study.recordSubmission(first, listOf("A"))
        assertEquals("已掌握", study.wrongEntries().single().status)
        study.recordSubmission(first, listOf("B"))
        assertEquals(0, study.wrongEntries().single().streakCorrectCount)
        assertEquals("未掌握", study.wrongEntries().single().status)
    }

    @Test fun subjectiveAndUnansweredReferenceQuestionsDoNotCreateWrongEntries() = withDatabase { ctx ->
        val study = ctx.study
        listOf(QuestionType.SHORT, QuestionType.SINGLE).forEach { type ->
            val result = study.recordSubmission(StudyQuestionRef("bank", "题库", question = Question(type = type, question = "无答案")), listOf("A"))
            assertFalse(result.autoScored)
        }
        assertTrue(study.wrongEntries().isEmpty())
    }

    @Test fun manuallyMasteringAndResettingWrongAnswersKeepsThePhoneReviewScheduleAndCounters() = withDatabase { ctx ->
        val study = ctx.study
        val question = Question(id = "q", type = QuestionType.SINGLE, question = "题干", answer = listOf("A"))
        val ref = StudyQuestionRef("bank", "题库", question = question)
        study.recordSubmission(ref, listOf("B"))
        study.recordSubmission(ref, listOf("A"))
        val before = study.wrongEntries().single()
        study.markMastered("bank", "q")
        val mastered = study.wrongEntries().single()
        val zone = ZoneId.systemDefault()
        val reviewDay = Instant.ofEpochMilli(requireNotNull(mastered.lastReviewedAt)).atZone(zone).toLocalDate().plusDays(3)
        val expected = reviewDay.atStartOfDay(zone).toInstant().toEpochMilli()
        assertEquals(expected, mastered.nextReviewAt)
        assertEquals(2, mastered.reviewLevel)
        assertEquals(before.reviewRightCount, mastered.reviewRightCount)
        assertTrue(requireNotNull(mastered.lastCorrectAt) >= requireNotNull(before.lastCorrectAt))
        study.markMastered("bank", "q", false)
        val reset = study.wrongEntries().single()
        assertEquals("未掌握", reset.status)
        assertEquals(0, reset.reviewLevel)
        assertEquals(0, reset.streakCorrectCount)
        assertEquals(before.reviewRightCount, reset.reviewRightCount)
        assertTrue(requireNotNull(reset.nextReviewAt) <= System.currentTimeMillis())
    }

    @Test fun examSettlementIsAtomicAndIdempotent() = withDatabase { ctx ->
        val study = ctx.study
        val question = Question(id = "q", type = QuestionType.SINGLE, question = "题干", answer = listOf("A"))
        val result = StudyAnswerResult(question, listOf("B"), correct = false, answerText = "A", sourceBankId = "bank", sourceBankName = "题库")
        val record = StudyRecord(id = "exam", bankId = "bank", bankName = "题库", source = "考试", questionResults = listOf(result), total = 1)
        assertTrue(study.settleExam(record))
        assertFalse(study.settleExam(record))
        assertEquals(1, study.records().size)
        assertEquals(1, study.wrongEntries().single().wrongCount)
    }

    @Test fun mirroringLegacyPreferencesReplacesExistingQuestionRowsWithoutForeignKeyPragmas() = withDatabase { ctx ->
        val catalog = ctx.catalog
        catalog.replaceBank("old", "旧题库", "组", listOf(Question(id = "reused", type = QuestionType.SINGLE, question = "旧题")))
        catalog.migrateLegacySnapshotIfNeeded("first-mirror", listOf(BankImportData("new", "新题库", "组",
            listOf(Question(id = "reused", type = QuestionType.SINGLE, question = "新题")))), emptyMap(), 1L)
        assertTrue(catalog.bankQuestions("old").isEmpty())
        assertEquals("新题", catalog.bankQuestions("new").single().question)
    }

    @Test fun bankEditsAndDeletesKeepLearningReferencesConsistent() = withDatabase { ctx ->
        val study = ctx.study
        val catalog = ctx.catalog
        val question = Question(id = "q", type = QuestionType.SINGLE, question = "原题", answer = listOf("A"))
        catalog.replaceBank("bank", "原库", "组", listOf(question))
        val ref = StudyQuestionRef("bank", "原库", question = question)
        study.recordSubmission(ref, listOf("B"))
        study.toggleFavorite(ref)
        study.setSlashed("bank", "q", true)
        study.saveProgress("BANK:bank", 2)
        study.saveRecord(StudyRecord(bankId = "bank", bankName = "原库", questionResults = listOf(StudyAnswerResult(question, listOf("B"), correct = false, answerText = "A"))))
        assertTrue(catalog.updateBankInfo("bank", "新库", "新组"))
        assertEquals("新库", study.wrongEntries().single().bankName)
        assertTrue(catalog.updateQuestion("bank", question.copy(question = "新题")))
        assertEquals("新题", study.favorites().single().question.question)
        catalog.deleteBank("bank")
        assertTrue(study.wrongEntries().isEmpty())
        assertTrue(study.favorites().isEmpty())
        assertTrue(study.slashed().isEmpty())
        assertTrue(study.records().isEmpty())
        assertEquals(0, study.progress("BANK:bank"))
    }

    @Test fun clearingLearningDataRemovesContentAndRememberedScopeButKeepsPreferences() = withDatabase { ctx ->
        val database = ctx.database
        val study = ctx.study
        val catalog = ctx.catalog
        val question = Question(id = "q", type = QuestionType.SINGLE, question = "题干", answer = listOf("A"))
        catalog.replaceBank("bank", "题库", "组", listOf(question))
        val ref = StudyQuestionRef("bank", "题库", question = question)
        study.recordSubmission(ref, listOf("B")); study.toggleFavorite(ref); study.setSlashed("bank", "q", true)
        study.saveRecord(StudyRecord(id = "record", bankId = "bank")); study.saveProgress("BANK:bank", 2)
        study.saveProgress("GROUP:组", 3, true)
        study.setSetting("desktop_theme_mode", "dark")
        study.setSetting("wrong_book_remembered_scope_key", "bank:bank")
        database.quizDatabaseQueries.insertLegacyState("active_bank_id", "bank")
        database.quizDatabaseQueries.insertLegacyState("ai_api_key", "preserved")
        database.quizDatabaseQueries.insertQuestion("orphan", "missing-bank", "1", "SINGLE", "旧版本残留", "[]")
        study.clearLearningData()
        assertTrue(catalog.banks().isEmpty()); assertTrue(catalog.bankQuestions("bank").isEmpty())
        assertTrue(catalog.bankQuestions("missing-bank").isEmpty())
        assertTrue(study.wrongEntries().isEmpty()); assertTrue(study.favorites().isEmpty()); assertTrue(study.slashed().isEmpty())
        assertTrue(study.records().isEmpty()); assertEquals(0, study.progress("BANK:bank")); assertEquals(0, study.progress("GROUP:组", true))
        assertEquals("", study.setting("active_bank_id")); assertEquals("", study.setting("wrong_book_remembered_scope_key"))
        assertEquals("dark", study.setting("desktop_theme_mode")); assertEquals("preserved", study.setting("ai_api_key"))
    }

    @Test fun clearingLearningDataRemovesPracticeContinuationMetadata() = withDatabase { ctx ->
        val study = ctx.study
        val key = StudyStateCodec.PRACTICE_CONTINUATION_KEY
        study.saveProgressWithMetadata("BANK:bank", 2, false, key,
            """{"version":1,"scope":"BANK:bank","mode":"INSTANT","nextIndex":2}""")
        study.saveProgressWithMetadata("GROUP:组", 3, true, key,
            """{"version":1,"scope":"GROUP:组","mode":"RECITE","nextIndex":3}""")
        study.setSetting("desktop_theme_mode", "dark")

        study.clearLearningData()

        assertEquals("", study.setting(key))
        assertEquals("", study.setting("$key.practice:BANK:bank"))
        assertEquals("", study.setting("$key.recite:GROUP:组"))
        assertTrue(study.progressMetadataSnapshot(key).isEmpty())
        assertEquals("dark", study.setting("desktop_theme_mode"))
    }
}
