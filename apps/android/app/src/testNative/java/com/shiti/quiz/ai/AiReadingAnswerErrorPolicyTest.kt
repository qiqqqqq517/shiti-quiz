package com.shiti.quiz.ai

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.SubQuestion
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AiReadingAnswerErrorPolicyTest {
    private val service: AiFeatureService = DefaultAiFeatureService()

    @Test
    fun validJsonReadingAnswerArrayIsAcceptedThroughPublicVariantService() = runBlocking {
        val content = readingVariantsContent("[\"A\"]")

        val variants = withFixture(content) { profile ->
            service.variants(profile, readingQuestion(), count = 1)
        }

        assertEquals("one valid reading variant should be returned", 1, variants.size)
        assertEquals("the public service should preserve the reading type", QuestionType.READING, variants.single().type)
        assertEquals("the valid JSON answer array should normalize to its option key", listOf("A"), variants.single().subQuestions.single().answer)
        assertEquals("the parent answer should be re-encoded from the accepted sub-answer", listOf("A"), variants.single().answer)
    }

    @Test
    fun trailingUnclosedCommentRejectsReadingAnswerWithoutLeakingAndroidJsonInput() = runBlocking {
        val fixtureAnswer = "[\"A\"] /* $SENSITIVE_MARKER"
        val fixtureError = runCatching {
            val tokenizer = JSONTokener(fixtureAnswer)
            tokenizer.nextValue()
            tokenizer.nextClean()
        }.exceptionOrNull() ?: error("FIXTURE: Android JSONTokener must reject the unclosed trailing comment")
        assertTrue(
            "FIXTURE: Android JSONException must include the synthetic input marker",
            fixtureError is JSONException && fixtureError.message.orEmpty().contains(SENSITIVE_MARKER)
        )

        val result = withFixture(readingVariantsContent(fixtureAnswer)) { profile ->
            runCatching { service.variants(profile, readingQuestion(), count = 1) }
        }
        val thrown = result.exceptionOrNull()
            ?: error("the public variant service must reject a reading answer with trailing garbage")
        val messages = throwableMessages(thrown)

        messages.forEach { message ->
            assertFalse(
                "AI structured-content error exposed the Android JSON input",
                message.contains(SENSITIVE_MARKER)
            )
        }
        val userVisiblePrompt = thrown.message.orEmpty()
        assertFalse(
            "the user-visible variant error prompt exposed the synthetic marker",
            userVisiblePrompt.contains(SENSITIVE_MARKER)
        )
    }

    @Test
    fun nonJsonReadingArraysAreRejectedThroughPublicVariantService() = runBlocking {
        val invalidAnswers = listOf(
            """["A"] /* closed comment */""",
            "['A']",
            "[A]",
            """["A",]""",
            """["A";"B"]"""
        )
        invalidAnswers.forEach { answer ->
            val result = withFixture(readingVariantsContent(answer)) { profile ->
                runCatching { service.variants(profile, readingQuestion(), count = 1) }
            }
            assertTrue("reading answers must use strict JSON string array syntax: $answer", result.isFailure)
        }
    }

    private fun readingVariantsContent(answer: String): String =
        """{"questions":[{"type":"reading","question":"新阅读材料","options":[],"answer":[${JSONObject.quote(answer)}],"subQuestions":[{"type":"single","question":"材料观点？","options":[{"key":"A","text":"甲"},{"key":"B","text":"乙"}],"answer":["A"]}],"analysis":"解析"}]}"""

    private fun readingQuestion() = Question(
        id = "reading-source",
        number = "1",
        type = QuestionType.READING,
        question = "原阅读材料",
        subQuestions = listOf(
            SubQuestion(
                id = "reading-sub-source",
                number = "1",
                type = QuestionType.SINGLE,
                question = "原小题题干",
                options = listOf(Option("A", "甲"), Option("B", "乙")),
                answer = listOf("A")
            )
        ),
        answer = listOf("A")
    )

    private suspend fun <T> withFixture(content: String, block: suspend (AiProfile) -> T): T {
        val envelope = """{"choices":[{"finish_reason":"stop","message":{"content":${org.json.JSONObject.quote(content)}}}]}"""
            .toByteArray(Charsets.UTF_8)
        val executor = Executors.newSingleThreadExecutor()
        try {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                val response = executor.submit {
                    server.accept().use { socket ->
                        socket.soTimeout = 5000
                        val input = socket.getInputStream().bufferedReader(Charsets.UTF_8)
                        while (input.readLine()?.isNotEmpty() == true) {
                            // Consume request headers before sending the fixture response.
                        }
                        socket.getOutputStream().apply {
                            write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ".toByteArray())
                            write(envelope.size.toString().toByteArray())
                            write("\r\nConnection: close\r\n\r\n".toByteArray())
                            write(envelope)
                            flush()
                        }
                    }
                }
                val profile = AiProfile("http://127.0.0.1:${server.localPort}", "", "fixture-model")
                return block(profile).also { response.get(5, TimeUnit.SECONDS) }
            }
        } finally {
            executor.shutdownNow()
        }
    }

    private fun throwableMessages(error: Throwable): List<String> {
        val messages = mutableListOf<String>()
        val visited = mutableSetOf<Throwable>()

        fun visit(current: Throwable?) {
            if (current == null || !visited.add(current)) return
            messages += current.message.orEmpty()
            current.suppressed.forEach(::visit)
            visit(current.cause)
        }

        visit(error)
        return messages
    }

    private companion object {
        const val SENSITIVE_MARKER = "SYNTHETIC-API-KEY"
    }
}
