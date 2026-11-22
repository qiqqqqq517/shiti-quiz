package com.shiti.quiz.compose.platform.cloud

import com.shiti.quiz.cloud.webdav.WebDavClient
import com.shiti.quiz.cloud.webdav.WebDavCredentials
import com.shiti.quiz.cloud.webdav.WebDavPaths
import com.shiti.quiz.cloud.webdav.WebDavSettings
import com.shiti.quiz.compose.platform.PlatformServices
import okhttp3.Call
import org.json.JSONObject
import java.util.UUID

/** 一次工作流固定使用这一组目标与凭据，避免保存配置时混用新旧字段。 */
class CloudConnection internal constructor(val settings: WebDavSettings, private val credentials: WebDavCredentials) {
    internal fun client(callFactory: Call.Factory? = null): WebDavClient = WebDavClient(
        settings.baseUrl, settings.remoteDirectory, credentials, callFactory = callFactory
    )

    override fun toString(): String = "CloudConnection(credentials=redacted)"
}

internal class CloudConnectionStore(private val platform: PlatformServices) {
    private data class Stored(val settings: WebDavSettings, val secretKey: String?)

    fun settings(): WebDavSettings = synchronized(platform) { read().settings }

    fun capture(settings: WebDavSettings, password: String): CloudConnection = synchronized(platform) {
        val value = settings.validated()
        val secret = password.takeIf(String::isNotBlank) ?: reusablePassword(read(), value)
        CloudConnection(value, WebDavCredentials(value.username, secret))
    }

    fun saved(): CloudConnection = synchronized(platform) {
        val stored = read()
        val value = stored.settings.validated()
        CloudConnection(value, WebDavCredentials(value.username, reusablePassword(stored, value)))
    }

    fun save(settings: WebDavSettings, password: String) = synchronized(platform) {
        val value = settings.validated()
        val previous = read()
        val secret = password.takeIf(String::isNotBlank) ?: reusablePassword(previous, value)
        WebDavCredentials(value.username, secret)
        val key = if (value.rememberPassword) "webdav.password.${UUID.randomUUID()}" else null
        // 先写独立凭据，再一次切换指针；中途失败时旧配置仍引用旧凭据。
        try {
            if (key != null) platform.saveSecret(key, secret)
            platform.saveSetting(CONNECTION_KEY, JSONObject()
                .put("version", 1).put("base", value.baseUrl).put("username", value.username)
                .put("directory", value.remoteDirectory).put("remember", value.rememberPassword)
                .put("secretKey", key.orEmpty()).toString())
        } catch (error: Throwable) {
            if (key != null) runCatching { platform.saveSecret(key, null) }
            throw error
        }
        if (!value.rememberPassword) platform.saveSetting("webdav.auto.days", "0")
        previous.secretKey?.takeIf { it != key }?.let { old -> runCatching { platform.saveSecret(old, null) } }
        // 旧版本的固定凭据键不再是当前配置的数据源。
        if (previous.secretKey != LEGACY_SECRET_KEY) runCatching { platform.saveSecret(LEGACY_SECRET_KEY, null) }
    }

    private fun reusablePassword(stored: Stored, target: WebDavSettings): String {
        val sameAccount = stored.settings.username == target.username && runCatching {
            WebDavPaths.sameOrigin(WebDavPaths.baseUrl(stored.settings.baseUrl), WebDavPaths.baseUrl(target.baseUrl))
        }.getOrDefault(false)
        require(sameAccount && stored.settings.rememberPassword) { "服务地址或账户已改变，请重新填写 WebDAV 应用密码。" }
        return stored.secretKey?.let(platform::loadSecret)?.takeIf(String::isNotBlank)
            ?: throw IllegalArgumentException("请填写 WebDAV 应用密码。")
    }

    private fun read(): Stored {
        val raw = platform.loadSetting(CONNECTION_KEY)
        if (raw != null) {
            val json = JSONObject(raw)
            require(json.getInt("version") == 1) { "不支持此 WebDAV 配置版本。" }
            val key = json.optString("secretKey").takeIf(String::isNotBlank)
            require(key == null || key.matches(Regex("webdav\\.password\\.[0-9a-f-]{36}"))) { "WebDAV 凭据引用无效。" }
            return Stored(WebDavSettings(json.getString("base"), json.getString("username"),
                json.getString("directory"), json.getBoolean("remember")), key)
        }
        return Stored(WebDavSettings(platform.loadSetting("webdav.base").orEmpty(),
            platform.loadSetting("webdav.username").orEmpty(),
            platform.loadSetting("webdav.directory") ?: WebDavSettings.DEFAULT_REMOTE_DIRECTORY,
            platform.loadSetting("webdav.remember") == "true"), LEGACY_SECRET_KEY)
    }

    private companion object {
        const val CONNECTION_KEY = "webdav.connection"
        const val LEGACY_SECRET_KEY = "webdav.password"
    }
}
