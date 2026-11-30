package com.shiti.quiz.ai

import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import okio.buffer
import okio.source
import org.json.JSONObject

class AiClientErrorPolicyTest {
    @Test fun nestedHttpErrorDoesNotExposeKeyOrSignedUrl() = checkHttpError(
        JSONObject().put("error", JSONObject().put("message", SECRETS)).toString()
    )
    @Test fun topLevelHttpMessageDoesNotExposeKeyOrSignedUrl() = checkHttpError(
        JSONObject().put("message", SECRETS).toString()
    )
    @Test fun rawHttpErrorDoesNotExposeKeyOrSignedUrl() = checkHttpError(SECRETS)
    @Test fun longHttpErrorIsSafeAndStillExplainsStatus() = checkHttpError(
        JSONObject().put("error", JSONObject().put("message", SECRETS + "界".repeat(5000))).toString()
    )

    @Test fun protocolIOExceptionDoesNotExposePeerControlledStatusLineOrCause() {
        val executor = Executors.newSingleThreadExecutor()
        try {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout = 5000
                val task = executor.submit {
                    server.accept().use { socket ->
                        socket.soTimeout = 5000
                        val input = socket.getInputStream().source().buffer()
                        var length = 0L
                        while (true) {
                            val line = input.readUtf8LineStrict()
                            if (line.isEmpty()) break
                            if (line.startsWith("Content-Length:", true)) length = line.substringAfter(':').trim().toLong()
                        }
                        input.skip(length)
                        socket.getOutputStream().apply { write(("NOT-HTTP $SECRETS\r\n\r\n").toByteArray()); flush() }
                    }
                }
                val error = assertFailsWith<IllegalStateException> {
                    ShitiAiClient.testConnection("http://127.0.0.1:${server.localPort}", KEY, "fixture")
                }
                task.get(5, TimeUnit.SECONDS)
                assertSafe(error)
                assertTrue(error.message.orEmpty().contains("网络"))
            }
        } finally { executor.shutdownNow() }
    }

    private fun checkHttpError(body: String) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            exchange.requestBody.use { it.readBytes() }
            val bytes = body.toByteArray()
            exchange.sendResponseHeaders(401, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
            exchange.close()
        }
        server.start()
        try {
            val error = assertFailsWith<IllegalStateException> {
                ShitiAiClient.testConnection("http://127.0.0.1:${server.address.port}", KEY, "fixture")
            }
            assertSafe(error)
            assertTrue(error.message.orEmpty().contains("401"))
            assertTrue(error.message.orEmpty().contains("API Key"))
        } finally { server.stop(0) }
    }
    private fun assertSafe(error: Throwable) {
        var current: Throwable? = error
        while (current != null) {
            val text = current.message.orEmpty()
            for (secret in listOf(KEY, "SYNTHETIC-SIGNATURE", "SYNTHETIC-PASSWORD")) assertFalse(text.contains(secret), "shared AI error contains synthetic credential")
            assertFalse(text.contains("?"), "shared AI error contains URL query")
            assertTrue(text.length <= 320)
            current = current.cause
        }
    }
    companion object {
        private const val KEY = "SYNTHETIC-API-KEY"
        private const val SECRETS = "Bearer $KEY https://user:SYNTHETIC-PASSWORD@storage.fixture.invalid/get?signature=SYNTHETIC-SIGNATURE"
    }
}
