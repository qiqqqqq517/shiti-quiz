package com.shiti.quiz.ai

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import okio.buffer
import okio.source
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AiStructuredContentErrorPolicyTest {
    @Test
    fun malformedSuccessfulAnalysisDoesNotExposeAndroidJsonErrorInputOrCause() {
        val requestCount = AtomicInteger()
        val content = """{"items":[{"analysis":"$SENSITIVE_MARKER" x}]}"""
        val fixtureError = runCatching { JSONObject(content) }.exceptionOrNull()
            ?: error("FIXTURE: Android JSON parser must reject malformed content")
        assertTrue(fixtureError is JSONException)
        assertTrue("FIXTURE: Android JSONException must include the synthetic input marker",
            fixtureError.message.orEmpty().contains(SENSITIVE_MARKER))
        val envelope = JSONObject().put(
            "choices",
            JSONArray().put(JSONObject().put("message", JSONObject().put("content", content)))
        ).toString().toByteArray(Charsets.UTF_8)
        val executor = Executors.newSingleThreadExecutor()
        try {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout = 5000
                val received = executor.submit {
                    server.accept().use { socket ->
                        requestCount.incrementAndGet()
                        socket.soTimeout = 5000
                        val input = socket.getInputStream().source().buffer()
                        val headers = mutableListOf<String>()
                        while (true) {
                            val line = input.readUtf8LineStrict()
                            if (line.isEmpty()) break
                            headers += line
                        }
                        val length = headers.first { it.startsWith("Content-Length:", true) }
                            .substringAfter(':').trim().toInt()
                        input.skip(length.toLong())
                        socket.getOutputStream().apply {
                            write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ".toByteArray())
                            write(envelope.size.toString().toByteArray())
                            write("\r\nConnection: close\r\n\r\n".toByteArray())
                            write(envelope)
                            flush()
                        }
                    }
                }
                val failure = runCatching {
                    ShitiAiClient.generateAnalysis(
                        apiBaseUrl = "http://127.0.0.1:" + server.localPort,
                        apiKey = "",
                        modelName = "fixture-model",
                        questions = listOf(sampleQuestion()),
                        timeoutSeconds = 15
                    )
                }.exceptionOrNull()
                val thrown = failure ?: error("FIXTURE: malformed HTTP 200 content must be rejected")
                received.get(5, TimeUnit.SECONDS)
                assertEquals("FIXTURE: exactly one successful response must reach the public parser", 1, requestCount.get())
                var current: Throwable? = thrown
                while (current != null) {
                    assertFalse("AI structured-content error exposed the Android JSON input",
                        current.message.orEmpty().contains(SENSITIVE_MARKER))
                    current = current.cause
                }
            }
        } finally {
            executor.shutdownNow()
        }
    }

    private fun sampleQuestion() = Question(
        id = "question-1",
        number = "1",
        type = QuestionType.SINGLE,
        question = "水的化学式是？",
        options = listOf(Option("A", "H2O"), Option("B", "CO2")),
        answer = listOf("A")
    )

    private companion object {
        const val SENSITIVE_MARKER = "SYNTHETIC-API-KEY"
    }
}
