package com.shiti.quiz.cloud.mineru

import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import javax.net.SocketFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import okhttp3.Dns
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
import org.json.JSONObject

class MinerUClientSecurityTest {
    @Test fun uploadErrorBodyIsNotReadWithoutBound() = withPdf { pdf ->
        var bytesRead = 0L
        val source = object : Source {
            override fun read(sink: Buffer, byteCount: Long): Long {
                if (bytesRead >= 32_768) throw AssertionError("error body read past 32 KiB")
                val count = minOf(byteCount, 8192L)
                sink.write(ByteArray(count.toInt()) { 'x'.code.toByte() })
                bytesRead += count
                return count
            }
            override fun timeout() = Timeout.NONE
            override fun close() = Unit
        }.buffer()
        val body = object : ResponseBody() {
            override fun contentType(): MediaType? = null
            override fun contentLength() = -1L
            override fun source(): BufferedSource = source
        }
        val miner = MinerUClient(stubClient { response(it, 503, body) })
        val failure = assertFailsWith<MinerUException> { miner.uploadSignedFile(SIGNED_URL, pdf) }
        assertTrue(failure.message.orEmpty().contains("503"))
        assertTrue(bytesRead <= 16_384, "upload errors must not drain an unbounded body")
    }

    @Test fun httpJsonAndRawErrorsDoNotExposeCredentials() {
        val bodies = listOf(JSONObject().put("msg", SECRETS).toString(), SECRETS)
        for (body in bodies) {
            val miner = MinerUClient(stubClient { response(it, 401, body.toResponseBody()) })
            val error = assertFailsWith<MinerUException> {
                miner.requestPreciseUpload("test.pdf", TOKEN, MinerUSettings(), "fixture")
            }
            assertSafe(error)
            assertTrue(error.message.orEmpty().contains("Token"))
        }
    }

    @Test fun logicalCodeAndMessageAreSafeAndBounded() {
        val root = JSONObject().put("code", SECRETS).put("msg", SECRETS + "界".repeat(5000))
        val miner = MinerUClient(stubClient { response(it, 200, root.toString().toResponseBody()) })
        assertSafe(assertFailsWith<MinerUException> {
            miner.requestPreciseUpload("test.pdf", TOKEN, MinerUSettings(), "fixture")
        })
    }

    @Test fun failedTaskErrorCodeAndMessageAreSafeForHostState() {
        val result = JSONObject().put("state", "failed").put("err_code", SECRETS).put("err_msg", SECRETS)
        val root = JSONObject().put("code", 0).put("data", result)
        val miner = MinerUClient(stubClient { response(it, 200, root.toString().toResponseBody()) })
        val status = miner.queryFree("fixture")
        assertSafeText(status.errorMessage.orEmpty())
        assertSafeText(status.errorCode.orEmpty())
        assertEquals("failed", status.state)
        assertTrue(!status.errorMessage.isNullOrBlank())
    }

    @Test fun preciseFailedTaskErrorIsSafeForHostState() {
        val result = JSONObject().put("state", "failed").put("err_msg", SECRETS)
        val root = JSONObject().put("code", 0).put("data", JSONObject().put("extract_result", result))
        val miner = MinerUClient(stubClient { response(it, 200, root.toString().toResponseBody()) })
        assertSafeText(miner.queryPrecise("fixture", TOKEN, "test.pdf").errorMessage.orEmpty())
    }

    @Test fun freeTaskHostStateCannotEchoSecretsOrArbitraryServerText() {
        for (state in listOf(SECRETS, "unknown-server-state", "", "界".repeat(1000))) {
            val root = JSONObject().put("code", 0).put("data", JSONObject().put("state", state).put("err_msg", SECRETS))
            val miner = MinerUClient(stubClient { response(it, 200, root.toString().toResponseBody()) })
            val status = miner.queryFree("fixture")
            assertEquals("unknown", status.state)
            assertSafeText(status.state)
            assertSafeText(status.errorMessage.orEmpty())
        }
    }

    @Test fun preciseTaskHostStateCannotEchoSecretsOrArbitraryServerText() {
        for (state in listOf(SECRETS, "unknown-server-state", "", "界".repeat(1000))) {
            val result = JSONObject().put("state", state).put("err_msg", SECRETS)
            val root = JSONObject().put("code", 0).put("data", JSONObject().put("extract_result", result))
            val miner = MinerUClient(stubClient { response(it, 200, root.toString().toResponseBody()) })
            val status = miner.queryPrecise("fixture", TOKEN, "test.pdf")
            assertEquals("unknown", status.state)
            assertSafeText(status.state)
            assertSafeText(status.errorMessage.orEmpty())
        }
    }

    @Test fun finiteTaskStatesPreserveBothHostsExistingStateTransitions() {
        for (state in listOf("waiting-file", "uploading", "pending", "running", "converting", "done", "failed")) {
            val result = JSONObject().put("state", state)
            val root = JSONObject().put("code", 0).put("data", result)
            val free = MinerUClient(stubClient { response(it, 200, root.toString().toResponseBody()) })
            assertEquals(state, free.queryFree("fixture").state)
            val preciseRoot = JSONObject().put("code", 0).put("data", JSONObject().put("extract_result", result))
            val precise = MinerUClient(stubClient { response(it, 200, preciseRoot.toString().toResponseBody()) })
            assertEquals(state, precise.queryPrecise("fixture", TOKEN, "test.pdf").state)
        }
    }

    @Test fun specialUse192DnsAndLiteralsNeverOpenSocket() = withPdf { pdf ->
        for (literal in listOf("192.0.0.1", "192.0.0.4")) {
            val literalSockets = AtomicInteger()
            val literalTransport = networkClient(literalSockets, listOf(address("93.184.216.34")))
            assertFailsWith<MinerUException> { MinerUClient(literalTransport).uploadSignedFile("https://$literal/put", pdf) }
            assertEquals(0, literalSockets.get(), "$literal must be rejected as a literal before connect")
            val dnsSockets = AtomicInteger()
            val dnsTransport = networkClient(dnsSockets, listOf(address(literal)))
            assertFailsWith<MinerUException> { MinerUClient(dnsTransport).uploadSignedFile(SIGNED_URL, pdf) }
            assertEquals(0, dnsSockets.get(), "$literal DNS answer must be rejected before connect")
        }
    }

    @Test fun uploadFailureDoesNotEchoSignedUrlOrToken() = withPdf { pdf ->
        val miner = MinerUClient(stubClient { response(it, 403, SECRETS.toResponseBody()) })
        assertSafe(assertFailsWith<MinerUException> { miner.uploadSignedFile(SIGNED_URL, pdf) })
    }

    @Test fun transportErrorsDoNotCrossSharedBoundaryWithSecrets() = withPdf { pdf ->
        val miner = MinerUClient(stubClient { throw IOException(SECRETS) })
        assertSafe(assertFailsWith<MinerUException> { miner.queryPrecise("fixture", TOKEN, "test.pdf") })
        assertSafe(assertFailsWith<MinerUException> { miner.uploadSignedFile(SIGNED_URL, pdf) })
        val destination = File.createTempFile("mineru-download-", ".txt")
        try {
            assertSafe(assertFailsWith<MinerUException> { miner.download(SIGNED_URL, destination, 1000) })
        } finally { destination.delete() }
    }

    @Test fun oversizedUtf8JsonIsClassifiedByBytesBeforeParsing() {
        val root = JSONObject().put("code", 0).put("data", JSONObject().put("padding", "界".repeat(700_000)))
        val miner = MinerUClient(stubClient { response(it, 200, root.toString().toResponseBody()) })
        val error = assertFailsWith<MinerUException> { miner.queryFree("fixture") }
        assertTrue(error.message.orEmpty().contains("过大"), "UTF-8 byte limit must be checked before JSON parsing")
    }

    @Test fun downloadStreamIOExceptionIsSanitizedAtSharedBoundary() = withInterruptedDownload { miner, destination, _ ->
        val failure = assertFailsWith<MinerUException> { miner.download(SIGNED_URL, destination, 1000) }
        assertSafe(failure)
    }

    @Test fun downloadStreamIOExceptionClosesAndDeletesPartialFileBeforeRethrow() = withInterruptedDownload { miner, destination, closed ->
        // Capture any throwable so a wrong exception type cannot hide the independent cleanup assertion.
        val failure = runCatching { miner.download(SIGNED_URL, destination, 1000) }.exceptionOrNull()
        assertTrue(closed(), "interrupted download must close the response input")
        assertFalse(destination.exists(), "interrupted download must delete partial output after closing it")
        assertTrue(failure is MinerUException, "interrupted download must cross the shared exception boundary")
    }

    private fun withInterruptedDownload(block: (MinerUClient, File, () -> Boolean) -> Unit) {
        var firstRead = true
        var inputClosed = false
        val source = object : Source {
            override fun read(sink: Buffer, byteCount: Long): Long {
                if (!firstRead) throw IOException(SECRETS)
                firstRead = false
                sink.writeUtf8("partial")
                return 7
            }
            override fun timeout() = Timeout.NONE
            override fun close() { inputClosed = true }
        }.buffer()
        val body = object : ResponseBody() {
            override fun contentType(): MediaType? = null
            override fun contentLength() = -1L
            override fun source(): BufferedSource = source
        }
        val miner = MinerUClient(stubClient { response(it, 200, body) })
        val destination = File.createTempFile("mineru-partial-", ".txt")
        check(destination.delete()) { "fixture must start with a missing output path" }
        try { block(miner, destination) { inputClosed } }
        finally { destination.delete() }
    }

    @Test fun downloadSizeFailureRemovesFileAfterClosingOutput() {
        val body = object : ResponseBody() {
            private val source = Buffer().writeUtf8("oversized")
            override fun contentType(): MediaType? = null
            override fun contentLength() = -1L
            override fun source(): BufferedSource = source
        }
        val miner = MinerUClient(stubClient { response(it, 200, body) })
        val destination = File.createTempFile("mineru-limit-", ".txt")
        try {
            assertFailsWith<MinerUResultException> { miner.download(SIGNED_URL, destination, 2) }
            assertFalse(destination.exists(), "size failure must not retain a result file")
        } finally { destination.delete() }
    }

    @Test fun downloadErrorDoesNotEchoResponseBody() {
        val miner = MinerUClient(stubClient { response(it, 403, SECRETS.toResponseBody()) })
        val destination = File.createTempFile("mineru-download-", ".txt")
        try { assertSafe(assertFailsWith<MinerUResultException> { miner.download(SIGNED_URL, destination, 1000) }) }
        finally { destination.delete() }
    }

    @Test fun hostnameResolvingPrivateAddressNeverOpensSocket() = withPdf { pdf ->
        for (literal in listOf("127.0.0.1", "10.1.2.3", "172.16.0.1", "192.168.2.3", "169.254.1.2", "100.64.1.1", "::1", "fd00::1", "fe80::1")) {
            val sockets = AtomicInteger()
            val transport = networkClient(sockets, listOf(address(literal)))
            assertFailsWith<MinerUException> { MinerUClient(transport).uploadSignedFile(SIGNED_URL, pdf) }
            assertEquals(0, sockets.get(), "DNS answer $literal must be rejected before connect")
        }
    }

    @Test fun mixedDnsAnswerCannotFallbackToPrivateAddress() = withPdf { pdf ->
        val sockets = AtomicInteger()
        val transport = networkClient(sockets, listOf(address("93.184.216.34"), address("127.0.0.1")))
        assertFailsWith<MinerUException> { MinerUClient(transport).uploadSignedFile(SIGNED_URL, pdf) }
        assertEquals(0, sockets.get(), "all DNS answers must satisfy the public policy")
    }

    @Test fun mappedIpv6AndNonGlobalLiteralsNeverOpenSocket() {
        for (literal in listOf("[::ffff:7f00:1]", "[::ffff:a00:1]", "[::ffff:c0a8:101]", "0.0.0.0", "224.0.0.1", "255.255.255.255", "[::]", "[ff02::1]")) {
            val sockets = AtomicInteger()
            val transport = networkClient(sockets, listOf(address("127.0.0.1")))
            val destination = File.createTempFile("mineru-rejected-", ".txt")
            try {
                assertFailsWith<MinerUException> { MinerUClient(transport).download("https://$literal/get", destination, 1000) }
                assertEquals(0, sockets.get(), "literal $literal must be rejected before connect")
            } finally { destination.delete() }
        }
    }

    @Test fun proxyCannotSkipResponseUrlDnsPolicy() = withPdf { pdf ->
        val sockets = AtomicInteger()
        val lookups = AtomicInteger()
        val transport = networkClient(sockets, listOf(address("127.0.0.1")), lookups).newBuilder()
            .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 9))).build()
        assertFailsWith<MinerUException> { MinerUClient(transport).uploadSignedFile(SIGNED_URL, pdf) }
        assertTrue(lookups.get() > 0, "signed requests must use guarded direct DNS")
        assertEquals(0, sockets.get())
    }

    @Test fun connectedSocketIsCheckedBeforeUploadingPayloadBeyondDnsAndRoute() = withPdf { pdf ->
        MinerULoopbackTlsFixture().use { fixture ->
            fixture.transport.newCall(Request.Builder().url(fixture.url).build()).execute().use {
                assertEquals("fixture", it.body?.string(), "control must complete actual TLS over loopback")
            }
            assertEquals(1, fixture.requests.get())
            fixture.transport.connectionPool.evictAll()
            assertFailsWith<MinerUException> { MinerUClient(fixture.transport).uploadSignedFile(fixture.url, pdf) }
            assertEquals(1, fixture.requests.get(), "private actual peer must be rejected before any HTTP request")
            assertEquals(0, fixture.uploadedBytes.get(), "PDF bytes must not reach a private actual peer")
        }
    }

    @Test fun signedUploadHasNoApiAuthorizationOrContentType() = withPdf { pdf ->
        val requests = mutableListOf<Request>()
        val miner = MinerUClient(stubClient { request ->
            requests += request
            if (request.method == "POST") response(request, 200,
                JSONObject().put("code", 0).put("data", JSONObject().put("batch_id", "fixture")
                    .put("file_urls", org.json.JSONArray().put(SIGNED_URL))).toString().toResponseBody())
            else response(request, 204, "".toResponseBody())
        })
        val ticket = miner.requestPreciseUpload("test.pdf", TOKEN, MinerUSettings(), "fixture")
        miner.uploadSignedFile(ticket.uploadUrl, pdf)
        assertEquals("Bearer $TOKEN", requests[0].header("Authorization"))
        assertEquals(null, requests[1].header("Authorization"))
        assertEquals(null, requests[1].header("Content-Type"))
        assertEquals(null, requests[1].body?.contentType())
    }

    @Test fun signedUploadDoesNotFollowRedirectEvenWithInjectedPermissiveClient() = withPdf { pdf ->
        // An application interceptor sees a synthetic redirect; no real DNS or network is used.
        val requests = mutableListOf<Request>()
        val client = stubClient { request ->
            requests += request
            response(request, 307, "".toResponseBody()).newBuilder()
                .header("Location", "https://redirect.fixture.invalid/sink").build()
        }.newBuilder().followRedirects(true).followSslRedirects(true).build()
        assertFailsWith<MinerUException> { MinerUClient(client).uploadSignedFile(SIGNED_URL, pdf) }
        assertEquals(1, requests.size)
    }

    private fun networkClient(sockets: AtomicInteger, answers: List<InetAddress>, lookups: AtomicInteger = AtomicInteger()) =
        OkHttpClient.Builder().proxy(Proxy.NO_PROXY).retryOnConnectionFailure(false)
            .dns(object : Dns { override fun lookup(hostname: String): List<InetAddress> { lookups.incrementAndGet(); return answers } })
            .socketFactory(object : SocketFactory() {
                override fun createSocket(): Socket { sockets.incrementAndGet(); throw IOException("synthetic connection must not open") }
                override fun createSocket(host: String, port: Int): Socket = createSocket()
                override fun createSocket(host: String, port: Int, local: InetAddress, localPort: Int): Socket = createSocket()
                override fun createSocket(host: InetAddress, port: Int): Socket = createSocket()
                override fun createSocket(host: InetAddress, port: Int, local: InetAddress, localPort: Int): Socket = createSocket()
            }).build()

    private fun address(literal: String) = InetAddress.getByName(literal)
    private fun stubClient(block: (Request) -> Response) = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false).addInterceptor { block(it.request()) }.build()
    private fun response(request: Request, code: Int, body: ResponseBody) = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(body).build()
    private fun withPdf(block: (File) -> Unit) {
        val pdf = File.createTempFile("mineru-security-", ".pdf").apply { writeText("%PDF-1.4 synthetic fixture") }
        try { block(pdf) } finally { pdf.delete() }
    }
    private fun assertSafe(error: Throwable) {
        var current: Throwable? = error
        while (current != null) { assertSafeText(current.message.orEmpty()); current = current.cause }
    }
    private fun assertSafeText(text: String) {
        for (secret in listOf(TOKEN, "SYNTHETIC-API-KEY", "SYNTHETIC-SIGNATURE", "SYNTHETIC-PASSWORD")) assertFalse(text.contains(secret), "shared error contains a synthetic credential")
        assertFalse(text.contains("?"), "shared error contains a URL query")
        assertTrue(text.length <= 320, "shared error must have bounded display length")
    }
    companion object {
        private const val TOKEN = "SYNTHETIC-MINERU-TOKEN"
        private const val SIGNED_URL = "https://uploads.fixture.invalid/upload?signature=SYNTHETIC-SIGNATURE"
        private const val SECRETS = "Bearer $TOKEN api_key=SYNTHETIC-API-KEY https://user:SYNTHETIC-PASSWORD@uploads.fixture.invalid/get?signature=SYNTHETIC-SIGNATURE"
    }
}
