package com.shiti.quiz.ai

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.ui.screens.applyAiAnswerSuggestion
import com.shiti.quiz.ui.screens.applyAiReviewSuggestion
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import okio.buffer
import okio.source
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 用本地假服务端验证「AI 识别成题」「AI 补答案」的请求与解析链路，
 * 不依赖真实模型账号。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ShitiAiImportPathsTest {
    private class FakeServer(val content: String) : AutoCloseable {
        private val executor = Executors.newSingleThreadExecutor()
        private val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).also { it.soTimeout = 8000 }
        val port: Int get() = server.localPort
        private val task: Future<String> = executor.submit<String> {
            server.accept().use { socket ->
                socket.soTimeout = 8000
                val reader = socket.getInputStream().source().buffer()
                val headers = mutableListOf<String>()
                while (true) {
                    val line = reader.readUtf8LineStrict()
                    if (line.isEmpty()) break
                    headers += line
                }
                val length = headers.first { it.startsWith("Content-Length:", true) }
                    .substringAfter(':').trim().toInt()
                val body = reader.readUtf8(length.toLong())
                val payload = JSONObject()
                    .put("choices", org.json.JSONArray().put(JSONObject().put("message", JSONObject().put("content", content))))
                    .toString()
                    .toByteArray()
                socket.getOutputStream().apply {
                    write(
                        ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n" +
                            "Content-Length: ${payload.size}\r\nConnection: close\r\n\r\n").toByteArray()
                    )
                    write(payload)
                    flush()
                }
                body
            }
        }

        override fun close() {
            runCatching { task.get(10, TimeUnit.SECONDS) }
            runCatching { server.close() }
            executor.shutdownNow()
        }
    }

    @Test
    fun recognizeQuestionsParsesStructuredPayload() {
        val content = """
            {"mode":"direct_questions","notes":["已按题号切分"],"questions":[
              {"question":"地球平均半径约为多少？","type":"single",
               "options":[{"key":"A","text":"6371 千米"},{"key":"B","text":"5000 千米"}],"answer":[]}
            ]}
        """.trimIndent()
        FakeServer(content).use { fake ->
            val result = ShitiAiClient.recognizeQuestions(
                apiBaseUrl = "http://127.0.0.1:${fake.port}",
                apiKey = "",
                modelName = "fake-local",
                rawText = "1. 地球平均半径约为多少？A 6371 千米 B 5000 千米",
                answerText = ""
            )
            assertEquals(1, result.questions.size)
            assertEquals(QuestionType.SINGLE, result.questions.first().type)
            assertEquals(2, result.questions.first().options.size)
        }
    }

    @Test
    fun recognizeRejectsMixedValidAndInvalidChoiceTokens() {
        FakeServer(structuredChoicePayload("""["A","unknown"]""")).use { fake ->
            val error = assertThrows(IllegalStateException::class.java) {
                ShitiAiClient.recognizeQuestions("http://127.0.0.1:${fake.port}", "", "fake-local", "1. 选择正确选项。")
            }
            assertTrue(error.message.orEmpty().contains("答案格式无效"))
        }
    }

    @Test
    fun recognizePreservesAllChoiceKeysFromValidCompactedAndSeparatedTokens() {
        FakeServer(structuredChoicePayload("""["AB，C"]""")).use { fake ->
            val result = ShitiAiClient.recognizeQuestions(
                "http://127.0.0.1:${fake.port}", "", "fake-local", "1. 选择正确选项。"
            )
            assertEquals(listOf("A", "B", "C"), result.questions.single().answer)
        }
    }

    @Test
    fun refactorFallsBackToTheCleanedTextWhenChoiceAnswerIsInvalid() {
        val cleaned = "1. 选择正确选项。"
        val body = JSONObject(structuredChoicePayload("""["A","unknown"]"""))
            .put("cleanedText", cleaned).toString()
        FakeServer(body).use { fake ->
            val result = ShitiAiClient.refactorQuestions(
                "http://127.0.0.1:${fake.port}", "", "fake-local", cleaned, "", emptyList(), emptyList()
            )
            assertTrue(result.usedCleanTextFallback)
            assertTrue(result.questions.isEmpty())
            assertEquals(cleaned, result.cleanedText)
        }
    }

    private fun structuredChoicePayload(answer: String): String =
        """{"mode":"direct_questions","questions":[{"type":"multiple","question":"选择正确选项。",
            "options":[{"key":"A","text":"甲"},{"key":"B","text":"乙"},{"key":"C","text":"丙"}],"answer":$answer}]}"""

    @Test
    fun generateAnswersParsesItems() {
        val question = Question(
            id = "q1",
            number = "1",
            type = QuestionType.SINGLE,
            question = "水的化学式是？",
            options = listOf(Option("A", "H2O"), Option("B", "CO2"))
        )
        val content = """{"items":[{"questionId":"q1","answer":["A"],"confidence":0.9}]}"""
        FakeServer(content).use { fake ->
            val suggestions = ShitiAiClient.generateAnswers(
                apiBaseUrl = "http://127.0.0.1:${fake.port}",
                apiKey = "",
                modelName = "fake-local",
                questions = listOf(question)
            )
            assertEquals(1, suggestions.size)
            assertTrue(suggestions.first().answer.contains("A"))
            assertTrue(suggestions.first().hasAnswer)
        }
    }

    @Test
    fun partialBlankResponseDoesNotShiftLaterAnswersOrChangeThePreview() {
        val question = Question(id = "blank", type = QuestionType.BLANK, question = "按顺序填写：____、____、____。")
        val result = requestAnswers(question, """{"items":[{"questionId":"blank","blankAnswers":[["甲"],[],["丙"]]}]}""")
        assertEquals(listOf(listOf("甲"), emptyList<String>(), listOf("丙")), result.blankAnswers)
        assertEquals(question, applyAiAnswerSuggestion(question, result))
    }

    @Test
    fun fillOnlyAcceptsCompleteAnswersThatDoNotRequireReview() {
        val question = Question(id = "blank", type = QuestionType.BLANK, question = "按顺序填写：____、____。")
        val complete = requestAnswers(question, """{"items":[{"questionId":"blank","blankAnswers":[["甲"],["乙"]]}]}""")
        assertEquals(listOf(listOf("甲"), listOf("乙")), applyAiAnswerSuggestion(question, complete).blankAnswers)
        assertEquals(question, applyAiAnswerSuggestion(question, complete.copy(needHumanReview = true)))
        assertEquals(question, applyAiAnswerSuggestion(question, complete.copy(blankAnswers = emptyList())))
    }

    @Test
    fun outOfRangeChoicesAreNotSilentlyRemovedBeforeApplyingAiAnswers() {
        val question = Question(
            id = "choice", type = QuestionType.MULTIPLE, question = "选择两项",
            options = listOf(Option("A", "甲"), Option("B", "乙"))
        )
        val result = requestAnswers(question, """{"items":[{"questionId":"choice","answer":["A","C"]}]}""")
        assertEquals(question, applyAiAnswerSuggestion(question, result))
    }

    @Test
    fun reviewRejectsNonexistentOptionsAndKeepsValidChangesAvailable() {
        val question = Question(
            id = "choice", type = QuestionType.SINGLE, question = "哪一项匹配？",
            options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A")
        )
        FakeServer("""{"items":[{"questionId":"choice","riskLevel":"needs_confirm","canApply":true,"suggestedAnswer":["C"]}]}""").use { fake ->
            val suggestion = ShitiAiClient.reviewQuestions("http://127.0.0.1:${fake.port}", "", "fake-local", listOf(question)).single()
            assertEquals(question, applyAiReviewSuggestion(question, suggestion))
            assertEquals(question, applyAiReviewSuggestion(question, suggestion.copy(suggestedAnswer = listOf("A", "B"))))
            assertEquals(listOf("B"), applyAiReviewSuggestion(question, suggestion.copy(suggestedAnswer = listOf("B"))).answer)
        }
    }

    private fun requestAnswers(question: Question, response: String): AiAnswerSuggestion = FakeServer(response).use { fake ->
        ShitiAiClient.generateAnswers("http://127.0.0.1:${fake.port}", "", "fake-local", listOf(question)).single()
    }
}
