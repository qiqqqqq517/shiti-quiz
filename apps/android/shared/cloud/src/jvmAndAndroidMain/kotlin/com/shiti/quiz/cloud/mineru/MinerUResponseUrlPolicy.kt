package com.shiti.quiz.cloud.mineru

import java.net.InetAddress
import java.net.Proxy
import okhttp3.Authenticator
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient

/** Policy for server-provided signed upload/result URLs, applied to the actual transport. */
internal class MinerUResponseUrlPolicy(
    private val addressAllowed: (InetAddress) -> Boolean = ::isGlobalAddress
) {
    fun requireUrl(value: String, subject: String): String {
        val url = value.toHttpUrlOrNull() ?: throw MinerUException("$subject 无效。")
        if (!url.isHttps) throw MinerUException("$subject 不是 HTTPS 地址。")
        if (url.username.isNotEmpty() || url.password.isNotEmpty() || url.fragment != null) {
            throw MinerUException("$subject 包含不允许的身份信息或片段。")
        }
        // Only parse literals here. Hostnames are checked by the DNS actually used for connect.
        if (':' in url.host || url.host.all { it.isDigit() || it == '.' }) {
            val address = try { InetAddress.getByName(url.host) }
                catch (_: Exception) { throw MinerUException("$subject 缺少有效地址。") }
            if (!addressAllowed(address)) throw MinerUException("$subject 指向非公网地址，已拒绝。")
        }
        return url.toString()
    }

    fun client(base: OkHttpClient): OkHttpClient {
        val delegateDns = base.dns
        return base.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            // A proxy could resolve the destination elsewhere, outside our checked DNS answers.
            .proxy(Proxy.NO_PROXY)
            .authenticator(Authenticator.NONE)
            .proxyAuthenticator(Authenticator.NONE)
            // Never reuse an API/unprotected connection that predates this policy.
            .connectionPool(ConnectionPool())
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    val addresses = delegateDns.lookup(hostname).toList()
                    if (addresses.isEmpty() || addresses.any { !addressAllowed(it) }) {
                        throw MinerUException("MinerU 响应地址解析到非公网地址，已拒绝。")
                    }
                    return addresses
                }
            })
            .addNetworkInterceptor { chain ->
                val connection = chain.connection()
                // Check the real peer, including pooled sockets; a route address alone is insufficient.
                val peer = connection?.socket()?.inetAddress
                if (connection == null || connection.route().proxy.type() != Proxy.Type.DIRECT ||
                    peer == null || !addressAllowed(peer)) {
                    throw MinerUException("MinerU 响应地址连接到非公网地址，已拒绝。")
                }
                requireUrl(chain.request().url.toString(), "MinerU 响应地址")
                chain.proceed(chain.request())
            }
            .build()
    }
}

/** Classifies bytes, including mapped IPv6, rather than relying on hostname text prefixes. */
private fun isGlobalAddress(address: InetAddress): Boolean {
    val bytes = address.address.map { it.toInt() and 255 }
    if (bytes.size == 16 && bytes.take(10).all { it == 0 } && bytes[10] == 255 && bytes[11] == 255) {
        return isGlobalV4(bytes.drop(12))
    }
    if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
        address.isSiteLocalAddress || address.isMulticastAddress) return false
    if (bytes.size == 4) return isGlobalV4(bytes)
    if (bytes.size != 16 || (bytes[0] and 224) != 32) return false
    // Exclude special-purpose, documentation and transition prefixes within global-unicast space.
    if (bytes[0] == 32 && bytes[1] == 1 && (bytes[2] and 254) == 0) return false
    if (bytes[0] == 32 && bytes[1] == 1 && bytes[2] == 13 && bytes[3] == 184) return false
    if (bytes[0] == 32 && bytes[1] == 2) return false
    if (bytes[0] == 63 && bytes[1] == 254) return false
    if (bytes[0] == 63 && bytes[1] == 255 && (bytes[2] and 240) == 0) return false
    return true
}

private fun isGlobalV4(bytes: List<Int>): Boolean {
    val first = bytes[0]
    val second = bytes[1]
    if (first == 0 || first == 10 || first == 127 || first >= 224) return false
    if (first == 100 && second in 64..127) return false
    if (first == 169 && second == 254) return false
    if (first == 172 && second in 16..31) return false
    if (first == 192 && (second == 168 || (second == 0 && bytes[2] in listOf(0, 2)) ||
            (second == 88 && bytes[2] == 99))) return false
    if (first == 198 && (second in 18..19 || (second == 51 && bytes[2] == 100))) return false
    if (first == 203 && second == 0 && bytes[2] == 113) return false
    return true
}
