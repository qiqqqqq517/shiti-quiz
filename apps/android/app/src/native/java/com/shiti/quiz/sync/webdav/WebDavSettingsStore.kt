package com.shiti.quiz.sync.webdav

import android.content.Context
import com.shiti.quiz.cloud.webdav.WebDavCredentials
import com.shiti.quiz.cloud.webdav.WebDavException
import com.shiti.quiz.cloud.webdav.WebDavPaths
import com.shiti.quiz.cloud.webdav.WebDavSettings
import com.shiti.quiz.security.LocalSecretStore
import com.shiti.quiz.security.SecureSecretStore
import java.util.UUID

/** Non-secret configuration is separate from QuizRepository preferences and exported content. */
class WebDavSettingsStore(context: Context, private val secrets: LocalSecretStore = SecureSecretStore(context)) {
    private data class Stored(val settings: WebDavSettings, val passwordKey: String?)
    private class SessionPassword(val key: String, val value: String)

    private val preferences = context.applicationContext.getSharedPreferences("shiti_webdav_settings", Context.MODE_PRIVATE)
    private var sessionPassword: SessionPassword? = null

    fun load(): WebDavSettings = synchronized(STORE_LOCK) { read().settings }

    /** Null retains the password only when the origin AND account are unchanged. Empty clears it. */
    fun save(settings: WebDavSettings, password: String? = null): WebDavSettings = synchronized(STORE_LOCK) {
        val clean = settings.validated()
        val previous = read()
        val sameAccount = runCatching {
            WebDavPaths.sameOrigin(WebDavPaths.baseUrl(previous.settings.baseUrl), WebDavPaths.baseUrl(clean.baseUrl)) &&
                previous.settings.username == clean.username
        }.getOrDefault(false)
        val effective = password ?: if (sameAccount) readPassword(previous) else null
        effective?.takeIf { it.isNotEmpty() }?.let { WebDavCredentials(clean.username, it) }
        // Like CloudConnectionStore, stage an independent secret before atomically switching its reference.
        // Session-only configurations also get a new reference so other instances cannot reuse an old session.
        val key = "$PASSWORD_SECRET_KEY.${UUID.randomUUID()}"
        val persistedPassword = effective?.takeIf { clean.rememberPassword && it.isNotEmpty() }
        val previousPreferences = preferences.all.toMap()
        var commitAttempted = false
        try {
            if (persistedPassword != null) secrets.put(key, persistedPassword)
            val editor = preferences.edit()
                .putString("base_url", clean.baseUrl)
                .putString("username", clean.username)
                .putString("remote_directory", clean.remoteDirectory)
                .putBoolean("remember_password", clean.rememberPassword)
                .putString(PASSWORD_KEY_PREFERENCE, key)
            commitAttempted = true
            check(editor.commit()) { "无法保存 WebDAV 配置。" }
        } catch (error: Throwable) {
            val restored = !commitAttempted || restorePreferences(previousPreferences)
            // commit() may have changed memory before returning false, and its disk write may
            // still have completed after interruption. Keep the candidate unless rollback succeeds.
            if (persistedPassword != null && restored) runCatching { secrets.remove(key) }
            throw error
        }
        sessionPassword = effective?.takeIf { !clean.rememberPassword && it.isNotEmpty() }
            ?.let { SessionPassword(key, it) }
        removeObsoleteSecrets(previous.passwordKey)
        clean
    }

    fun loadPassword(): String? = synchronized(STORE_LOCK) { readPassword(read()) }

    fun credentials(): WebDavCredentials = synchronized(STORE_LOCK) {
        val stored = read()
        val settings = stored.settings.validated()
        val password = readPassword(stored) ?: throw WebDavException("请填写 WebDAV 密码或应用专用授权码。")
        WebDavCredentials(settings.username, password)
    }

    fun clear() = synchronized(STORE_LOCK) {
        val previous = read()
        val previousPreferences = preferences.all.toMap()
        var commitAttempted = false
        try {
            val editor = preferences.edit().clear()
            commitAttempted = true
            check(editor.commit()) { "无法清除 WebDAV 配置。" }
        } catch (error: Throwable) {
            if (commitAttempted) restorePreferences(previousPreferences)
            throw error
        }
        sessionPassword = null
        removeObsoleteSecrets(previous.passwordKey)
    }

    fun forgetSessionPassword() = synchronized(STORE_LOCK) { sessionPassword = null }

    /** Restores memory and, when possible, disk after a failed SharedPreferences commit. */
    private fun restorePreferences(snapshot: Map<String, *>): Boolean = runCatching {
        val editor = preferences.edit().clear()
        snapshot.forEach { (key, value) ->
            when (value) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Set<*> -> editor.putStringSet(
                    key,
                    value.map { it as? String ?: error("Unsupported preference value.") }.toMutableSet()
                )
                else -> error("Unsupported preference value.")
            }
        }
        editor.commit()
    }.getOrDefault(false)

    private fun read(): Stored {
        val settings = WebDavSettings(
            baseUrl = preferences.getString("base_url", "").orEmpty(),
            username = preferences.getString("username", "").orEmpty(),
            remoteDirectory = preferences.getString("remote_directory", WebDavSettings.DEFAULT_REMOTE_DIRECTORY)
                ?: WebDavSettings.DEFAULT_REMOTE_DIRECTORY,
            rememberPassword = preferences.getBoolean("remember_password", false)
        )
        // Only configurations without a reference are legacy. Missing new secrets must not revive the fixed key.
        val key = if (!preferences.contains(PASSWORD_KEY_PREFERENCE)) PASSWORD_SECRET_KEY else {
            preferences.getString(PASSWORD_KEY_PREFERENCE, null)?.takeIf(PASSWORD_KEY_PATTERN::matches)
        }
        return Stored(settings, key)
    }

    private fun readPassword(stored: Stored): String? = if (stored.settings.rememberPassword) {
        stored.passwordKey?.let(secrets::get)
    } else sessionPassword?.takeIf { it.key == stored.passwordKey }?.value

    private fun removeObsoleteSecrets(previousKey: String?) {
        // Once dereferenced, cleanup failures may leave an orphan but must not undo the committed configuration.
        listOfNotNull(previousKey, PASSWORD_SECRET_KEY).distinct().forEach { key ->
            runCatching { secrets.remove(key) }
        }
    }

    companion object {
        private val STORE_LOCK = Any()
        private const val PASSWORD_KEY_PREFERENCE = "password_secret_key"
        private val PASSWORD_KEY_PATTERN = Regex("webdav_password\\.[0-9a-f-]{36}")
        // Keep the fixed logical key readable until the first successful configuration save migrates it.
        const val PASSWORD_SECRET_KEY = "webdav_password"
    }
}
