package com.shiti.quiz.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.shiti.quiz.importer.model.InkPoint
import com.shiti.quiz.importer.model.InkStroke
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.SubQuestion
import java.io.File
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackupCodecTest {
    @Test fun importsTheSameFlexibleJsonQuestionShapesAsThePhone() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val root = createTempDir(prefix = "shiti-json-import-")
        try {
            val database = DatabaseFactory.create(driver)
            val codec = BackupCodec(database, root)
            val json = """{"name":"兼容题库","questions":[{"type":"single_choice","question":"题干","options":{"A":"甲","B":"乙"},"correctAnswer":"A"},{"type":"short","question":"代码题","answer":"  if (x) {\n    return 9007199254740993;\n  }"},{"type":"blank","question":"分数","answer":"1/2"},{"type":"blank","question":"整数","correctAnswer":9007199254740993}]}"""
            codec.restore(json.toByteArray(), replace = false)
            val questions = QuestionBankStore(database).banks().single().let { QuestionBankStore(database).bankQuestions(it.id) }
            assertEquals(listOf("甲", "乙"), questions[0].options.map { it.text })
            assertEquals(listOf("A"), questions[0].answer)
            assertEquals("  if (x) {\n    return 9007199254740993;\n  }", questions[1].answer.single())
            assertEquals(listOf("1/2"), questions[2].answer)
            assertEquals(listOf("9007199254740993"), questions[3].answer)
        } finally { driver.close(); root.deleteRecursively() }
    }

    @Test fun zipRoundTripPreservesImagesInkCollectionsRecordsAndProgress() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val root = createTempDir(prefix = "shiti-backup-")
        try {
            val database = DatabaseFactory.create(driver)
            val catalog = QuestionBankStore(database)
            val study = StudyStore(database)
            val image = File(root, "original.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val question = Question(id = "q", type = QuestionType.BLANK, question = "空 __", answer = listOf("42"),
                images = listOf(QuestionImage(id = "img", localPath = image.absolutePath)),
                inkStrokes = listOf(InkStroke(points = listOf(InkPoint(0.2f, 12f), InkPoint(0.4f, 24f)))))
            catalog.replaceBank("bank", "题库", "分组", listOf(question))
            val ref = StudyQuestionRef("bank", "题库", question = question)
            study.recordSubmission(ref, listOf("0"))
            study.toggleFavorite(ref)
            study.setSlashed("bank", "q", true)
            study.saveProgress("BANK:bank", 1)
            study.setSetting("dark_theme_enabled", "true")
            study.saveRecord(StudyRecord(id = "record", bankId = "bank", bankName = "题库", questionResults = listOf(StudyAnswerResult(question, listOf("0"), correct = false, answerText = "42"))))
            val codec = BackupCodec(database, File(root, "restored"))
            val bytes = codec.exportZip()
            assertEquals(1, codec.preview(bytes).assetCount)
            image.delete()
            codec.restore(bytes, replace = true)
            val restored = catalog.bankQuestions("bank").single()
            assertEquals(question.inkStrokes, restored.inkStrokes)
            assertTrue(File(restored.images.single().localPath).isFile)
            assertEquals(byteArrayOf(1, 2, 3).toList(), File(restored.images.single().localPath).readBytes().toList())
            assertEquals(1, study.wrongEntries().size)
            assertEquals(1, study.favorites().size)
            assertEquals(1, study.records().size)
            assertEquals(1, study.progress("BANK:bank"))
            assertEquals("true", study.setting("dark_theme_enabled"))
            assertFalse(codec.exportJson().contains("apiKey"))
            codec.restore(bytes, replace = false)
            assertEquals(2, catalog.banks().size)
            assertEquals(2, study.records().map { it.id }.distinct().size)
        } finally { driver.close(); root.deleteRecursively() }
    }

    @Test fun invalidBackupNeverReplacesExistingContent() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val root = createTempDir(prefix = "shiti-invalid-backup-")
        try {
            val database = DatabaseFactory.create(driver)
            val catalog = QuestionBankStore(database)
            catalog.replaceBank("keep", "保留", "默认", emptyList())
            val codec = BackupCodec(database, root)
            assertFails { codec.restore("{\"schemaVersion\":99,\"banks\":[]}".toByteArray(), true) }
            assertFails { codec.restore("{\"schemaVersion\":3,\"banks\":[{\"id\":\"b\",\"name\":\"题库\",\"questions\":[{\"id\":\"q\",\"type\":\"SINGLE\",\"question\":\"题干\",\"images\":[{\"id\":\"i\",\"localPath\":\"assets/missing.png\"}]}]}]}".toByteArray(), true) }
            assertEquals(listOf("keep"), catalog.banks().map { it.id })
        } finally { driver.close(); root.deleteRecursively() }
    }

    @Test fun importingACopyKeepsTheExistingGroupsSequentialProgress() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val root = createTempDir(prefix = "shiti-group-progress-")
        try {
            val database = DatabaseFactory.create(driver)
            val catalog = QuestionBankStore(database)
            val study = StudyStore(database)
            val codec = BackupCodec(database, root)
            catalog.replaceBank("local", "本机", "公共分组", emptyList())
            study.saveProgress("GROUP:公共分组", 7)
            study.saveProgress("FILTER:GROUP:公共分组|SINGLE", 3, true)
            val json = """{"banks":[{"id":"incoming","name":"导入","groupName":"公共分组","questions":[]}],"practiceSequentialProgress":{"GROUP:公共分组":1,"GROUP:全新分组":2},"practiceReciteSequentialProgress":{"FILTER:GROUP:公共分组|SINGLE":1}}"""
            codec.restore(json.toByteArray(), replace = false)
            assertEquals(7, study.progress("GROUP:公共分组"))
            assertEquals(3, study.progress("FILTER:GROUP:公共分组|SINGLE", true))
            assertEquals(2, study.progress("GROUP:全新分组"))
        } finally { driver.close(); root.deleteRecursively() }
    }

    @Test fun malformedLearningStateIsRejectedBeforeReplacingExistingData() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val root = createTempDir(prefix = "shiti-invalid-study-")
        try {
            val database = DatabaseFactory.create(driver)
            val catalog = QuestionBankStore(database)
            catalog.replaceBank("keep", "保留", "默认", emptyList())
            val codec = BackupCodec(database, root)
            val json = """{"banks":[],"studyRecords":[{"id":"broken","total":"不是数字","correct":0,"timestamp":1}]}"""
            assertFails { codec.restore(json.toByteArray(), replace = true) }
            assertEquals(listOf("keep"), catalog.banks().map { it.id })
        } finally { driver.close(); root.deleteRecursively() }
    }

    @Test fun importingPhoneFilteredProgressRemapsBankIdsAndKeepsExistingGroupCursors() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val root = createTempDir(prefix = "shiti-phone-progress-")
        try {
            val database = DatabaseFactory.create(driver)
            val catalog = QuestionBankStore(database)
            val study = StudyStore(database)
            catalog.replaceBank("local", "本机", "分组", emptyList())
            study.saveProgress("FILTER:SINGLE:GROUP:分组", 7)
            val json = """{"schemaVersion":3,"crossPlatformSchemaVersion":1,"exportedBy":"native","activeBankId":"phone","banks":[{"id":"phone","name":"手机题库","groupName":"分组","questions":[]}],"crossPlatform":{"practiceSequentialProgress":{"FILTER:SINGLE:BANK:phone":2,"FILTER:SINGLE:GROUP:分组":1},"practiceReciteSequentialProgress":{"FILTER:BLANK,SINGLE:BANK:phone":3}}}"""
            val codec = BackupCodec(database, root)
            codec.restore(json.toByteArray(), replace = false)
            val importedBankId = catalog.banks().single { it.name == "手机题库" }.id
            assertEquals(2, study.progress("FILTER:SINGLE:BANK:$importedBankId"))
            assertEquals(3, study.progress("FILTER:BLANK,SINGLE:BANK:$importedBankId", true))
            assertEquals(7, study.progress("FILTER:SINGLE:GROUP:分组"))
            assertEquals(0, study.progress("FILTER:SINGLE:BANK:phone"))
            catalog.deleteBank(importedBankId)
            assertEquals(0, study.progress("FILTER:SINGLE:BANK:$importedBankId"))
            assertEquals(0, study.progress("FILTER:BLANK,SINGLE:BANK:$importedBankId", true))
        } finally { driver.close(); root.deleteRecursively() }
    }

    @Test fun phoneCanonicalContentAndCompleteSettingsRoundTripWithoutCredentials() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val root = createTempDir(prefix = "shiti-phone-fields-")
        try {
            val database = DatabaseFactory.create(driver)
            val study = StudyStore(database)
            study.setSetting("practice_auto_next_enabled", "true")
            study.setSetting("question_font_size_mode", "large")
            val codec = BackupCodec(database, root)
            val phoneJson = """{"app":"拾题","kind":"shiti_quiz_full_backup","version":3,"schemaVersion":3,"crossPlatformSchemaVersion":1,"exportedBy":"native","activeBankId":"bank","banks":[{"id":"bank","name":"手机题库","groupName":"手机分组","questions":[{"id":"q","number":"1","type":"BLANK","question":"填空","answer":["甲","乙"],"blankAnswers":[["甲"],["乙"]]}]}],"wrongBook":[],"favoriteQuestions":[],"slashedQuestions":[],"studyRecords":[{"id":"record","bankId":"bank","bankName":"手机题库","source":"考试","title":"完整记录","total":1,"correct":1,"timestamp":10000,"durationSeconds":60,"autoSubmitted":true,"startedAt":1000,"earnedScore":2.5,"totalScore":3.0,"scopeType":"GROUP","scopeName":"手机分组","questionResults":[{"question":{"id":"q","type":"BLANK","question":"填空","answer":["甲","乙"],"blankAnswers":[["甲"],["乙"]]},"userAnswer":["甲","乙"],"userBlankAnswers":["甲","乙"],"correct":true,"answerText":"甲、乙","earnedScore":2.5,"maxScore":3.0,"autoScored":true,"sourceBankId":"bank","sourceBankName":"手机题库"}]}],"practiceSequentialProgress":{"GROUP:手机分组":2},"practiceReciteSequentialProgress":{"FILTER:BLANK:GROUP:手机分组":1}}"""
            codec.restore(phoneJson.toByteArray(), replace = true)
            assertEquals("true", study.setting("practice_auto_next_enabled"))
            val record = study.records().single()
            assertEquals(listOf("甲", "乙"), record.questionResults.single().userBlankAnswers)
            assertEquals(2.5, record.earnedScore)
            assertEquals("GROUP", record.scopeType)
            val settings = mapOf("desktop_theme_mode" to "dark", "question_font_size_mode" to "large", "practice_auto_next_enabled" to "false", "practice_setup_state" to "{\"count\":10}", "wrong_book_remembered_scope_key" to "group:手机分组")
            settings.forEach { (key, value) -> study.setSetting(key, value) }
            database.quizDatabaseQueries.insertLegacyState("ai_api_key", "must-not-export")
            database.quizDatabaseQueries.insertLegacyState("webdav_password", "must-not-export")
            val exported = codec.exportJson()
            val exportedRoot = JSONObject(exported)
            assertEquals(3, exportedRoot.getInt("schemaVersion"))
            assertEquals(1, exportedRoot.getInt("crossPlatformSchemaVersion"))
            assertEquals("手机分组", exportedRoot.getJSONArray("banks").getJSONObject(0).getString("groupName"))
            settings.forEach { (key, value) -> assertEquals(value, exportedRoot.getJSONObject("settings").getString(key)) }
            assertFalse(exported.contains("must-not-export"))
            codec.restore(exported.toByteArray(), replace = true)
            assertEquals(record, study.records().single())
            settings.forEach { (key, value) -> assertEquals(value, study.setting(key)) }
            assertEquals(2, study.progress("GROUP:手机分组"))
            assertEquals(1, study.progress("FILTER:BLANK:GROUP:手机分组", true))
        } finally { driver.close(); root.deleteRecursively() }
    }

    @Test fun newQuestionTypesAndReadingSubQuestionsRoundTripViaFlexibleJsonAndZip() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val root = createTempDir(prefix = "shiti-extended-types-")
        try {
            val database = DatabaseFactory.create(driver)
            val catalog = QuestionBankStore(database)
            val codec = BackupCodec(database, root)
            val reading = Question(
                id = "read-1",
                number = "1",
                type = QuestionType.READING,
                question = "材料正文",
                answer = listOf("A", "[\"A\",\"B\"]"),
                subQuestions = listOf(
                    SubQuestion(
                        id = "sub-1",
                        number = "1",
                        type = QuestionType.SINGLE,
                        question = "第一小题",
                        options = listOf(Option("A", "甲"), Option("B", "乙")),
                        answer = listOf("A"),
                        analysis = "子题解析1"
                    ),
                    SubQuestion(
                        id = "sub-2",
                        number = "2",
                        type = QuestionType.INDEFINITE,
                        question = "第二小题",
                        options = listOf(Option("A", "X"), Option("B", "Y"), Option("C", "Z")),
                        answer = listOf("A", "B")
                    )
                )
            )
            val ordering = Question(
                id = "ord-1",
                number = "2",
                type = QuestionType.ORDERING,
                question = "排序题",
                options = listOf(Option("A", "1"), Option("B", "2"), Option("C", "3")),
                answer = listOf("C", "A", "B")
            )
            val wordBank = Question(
                id = "wb-1",
                number = "3",
                type = QuestionType.WORD_BANK,
                question = "词库 (1) ___ (2) ___",
                options = listOf(Option("A", "one"), Option("B", "two"), Option("C", "three")),
                answer = listOf("B", "A")
            )
            val matching = Question(
                id = "match-1",
                number = "4",
                type = QuestionType.MATCHING,
                question = "匹配",
                options = listOf(Option("A", "右1"), Option("B", "右2")),
                answer = listOf("B", "A"),
                subQuestions = listOf(
                    SubQuestion(id = "m1", number = "1", type = QuestionType.SINGLE, question = "左1", answer = listOf("B")),
                    SubQuestion(id = "m2", number = "2", type = QuestionType.SINGLE, question = "左2", answer = listOf("A"))
                )
            )
            catalog.replaceBank("ext", "扩展题型", "分组", listOf(reading, ordering, wordBank, matching))
            val zip = codec.exportZip()
            codec.restore(zip, replace = true)
            val restored = catalog.bankQuestions("ext")
            assertEquals(listOf(QuestionType.READING, QuestionType.ORDERING, QuestionType.WORD_BANK, QuestionType.MATCHING), restored.map { it.type })
            assertEquals(reading.subQuestions, restored[0].subQuestions)
            assertEquals(listOf("C", "A", "B"), restored[1].answer)
            assertEquals(listOf("B", "A"), restored[2].answer)
            assertEquals(matching.subQuestions, restored[3].subQuestions)
        } finally { driver.close(); root.deleteRecursively() }
    }
}
