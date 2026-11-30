package com.shiti.quiz.cloud.mineru

import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.SocketAddress
import java.security.KeyStore
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger
import javax.net.SocketFactory
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import okhttp3.Dns
import okhttp3.OkHttpClient

/** Synthetic key/certificate, used only by this loopback fixture; never changes system trust. */
internal class MinerULoopbackTlsFixture : AutoCloseable {
    val requests = AtomicInteger()
    val uploadedBytes = AtomicInteger()
    var redirect = false
    private val store = KeyStore.getInstance("PKCS12").apply {
        Base64.getDecoder().decode(KEYSTORE).inputStream().use { load(it, "synthetic-fixture".toCharArray()) }
    }
    private val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
        init(store, "synthetic-fixture".toCharArray())
    }
    private val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(store) }
        .trustManagers.filterIsInstance<X509TrustManager>().single()
    private val tls = SSLContext.getInstance("TLS").apply { init(keys.keyManagers, arrayOf(trust), null) }
    private val server = HttpsServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        httpsConfigurator = HttpsConfigurator(tls)
        createContext("/") { exchange ->
            requests.incrementAndGet()
            uploadedBytes.addAndGet(exchange.requestBody.use { it.readBytes().size })
            val bytes = "fixture".toByteArray()
            if (redirect && exchange.requestURI.path != "/sink") exchange.responseHeaders.add("Location", "/sink")
            exchange.sendResponseHeaders(if (redirect && exchange.requestURI.path != "/sink") 307 else 200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
            exchange.close()
        }
        start()
    }
    val url = "https://uploads.fixture.invalid:${server.address.port}/fixture"

    // The route advertises a public IP, while the real socket connects to our loopback server.
    // This tests the actual socket boundary independently of the checked DNS/route address.
    val transport: OkHttpClient = OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
        .sslSocketFactory(tls.socketFactory, trust)
        .dns(object : Dns { override fun lookup(hostname: String) = listOf(InetAddress.getByName("93.184.216.34")) })
        .socketFactory(object : SocketFactory() {
            override fun createSocket(): Socket = object : Socket() {
                override fun connect(endpoint: SocketAddress, timeout: Int) {
                    super.connect(InetSocketAddress("127.0.0.1", server.address.port), timeout)
                }
            }
            override fun createSocket(host: String, port: Int): Socket = error("unexpected overload")
            override fun createSocket(host: String, port: Int, local: InetAddress, localPort: Int): Socket = error("unexpected overload")
            override fun createSocket(host: InetAddress, port: Int): Socket = error("unexpected overload")
            override fun createSocket(host: InetAddress, port: Int, local: InetAddress, localPort: Int): Socket = error("unexpected overload")
        }).build()

    override fun close() {
        server.stop(0)
        transport.connectionPool.evictAll()
        transport.dispatcher.executorService.shutdownNow()
    }
    companion object {
        private val KEYSTORE = """
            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
        """.trimIndent().filterNot(Char::isWhitespace)
    }
}
