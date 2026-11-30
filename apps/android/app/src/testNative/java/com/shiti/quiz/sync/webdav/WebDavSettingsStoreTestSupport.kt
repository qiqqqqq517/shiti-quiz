package com.shiti.quiz.sync.webdav

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.shiti.quiz.cloud.webdav.WebDavSettings
import com.shiti.quiz.security.LocalSecretStore
import com.shiti.quiz.security.SecureSecretStore
import com.shiti.quiz.security.TestKeystoreRule
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.robolectric.RuntimeEnvironment

internal const val PREFERENCES_NAME = "shiti_webdav_settings"
internal const val PASSWORD_KEY_PREFERENCE = "password_secret_key"
internal const val ORIGINAL_PASSWORD = "original-fixture-password"
internal const val REPLACEMENT_PASSWORD = "replacement-fixture-password"

abstract class WebDavSettingsStoreTestSupport {
    @get:Rule val keystore = TestKeystoreRule()

    protected val context: Context get() = RuntimeEnvironment.getApplication()
    protected val preferences: SharedPreferences
        get() = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    @Before fun resetFixture() {
        assertTrue(preferences.edit().clear().commit())
        SecureSecretStore(context).remove(WebDavSettingsStore.PASSWORD_SECRET_KEY)
    }

    protected fun savedSettings() = WebDavSettings(
        baseUrl = "https://dav.example.test/dav/",
        username = "saved-user",
        rememberPassword = true,
    )

    protected fun passwordKey(): String = checkNotNull(preferences.getString(PASSWORD_KEY_PREFERENCE, null))

    protected fun seedLegacySettings() {
        val settings = savedSettings()
        assertTrue(preferences.edit().clear()
            .putString("base_url", settings.baseUrl)
            .putString("username", settings.username)
            .putString("remote_directory", settings.remoteDirectory)
            .putBoolean("remember_password", true)
            .commit())
    }

    protected class FaultInjectingSecretStore : LocalSecretStore {
        val values = linkedMapOf<String, String>()
        val events = mutableListOf<String>()
        var putFailure: RuntimeException? = null
        var failPutAfterWrite = false
        var removeFailure: RuntimeException? = null
        var onRemove: ((String) -> Unit)? = null

        override fun put(key: String, value: String) {
            events += "put:$key"
            if (!failPutAfterWrite) putFailure?.let { throw it }
            values[key] = value
            putFailure?.let { throw it }
        }

        override fun get(key: String): String? = values[key]
        override fun contains(key: String): Boolean = key in values
        override fun remove(key: String) {
            events += "remove:$key"
            onRemove?.invoke(key)
            removeFailure?.let { throw it }
            values.remove(key)
        }
    }

    protected class CommitFailingContext(base: Context) : ContextWrapper(base) {
        var failedCommitAttempts = 0
            private set
        var commitAttempts = 0
            private set
        var rejectCommits = true
        var rejectRollbackCommits = false
        var commitFailure: RuntimeException? = null
        var onCommit: (() -> Unit)? = null

        override fun getApplicationContext(): Context = this

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            val preferences = super.getSharedPreferences(name, mode)
            if (name != PREFERENCES_NAME) return preferences
            return object : SharedPreferences by preferences {
                override fun edit(): SharedPreferences.Editor {
                    val delegate = preferences.edit()
                    return object : SharedPreferences.Editor by delegate {
                        // Fluent editor methods return the delegate unless rewrapped here.
                        override fun putString(key: String, value: String?): SharedPreferences.Editor =
                            apply { delegate.putString(key, value) }
                        override fun putStringSet(
                            key: String,
                            values: MutableSet<String>?,
                        ): SharedPreferences.Editor = apply { delegate.putStringSet(key, values) }
                        override fun putInt(key: String, value: Int): SharedPreferences.Editor =
                            apply { delegate.putInt(key, value) }
                        override fun putLong(key: String, value: Long): SharedPreferences.Editor =
                            apply { delegate.putLong(key, value) }
                        override fun putFloat(key: String, value: Float): SharedPreferences.Editor =
                            apply { delegate.putFloat(key, value) }
                        override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor =
                            apply { delegate.putBoolean(key, value) }
                        override fun remove(key: String): SharedPreferences.Editor =
                            apply { delegate.remove(key) }
                        override fun clear(): SharedPreferences.Editor = apply { delegate.clear() }

                        override fun commit(): Boolean {
                            commitAttempts++
                            onCommit?.invoke()
                            commitFailure?.let {
                                commitFailure = null
                                rejectCommits = false
                                failedCommitAttempts++
                                throw it
                            }
                            val committed = delegate.commit()
                            val reject = when {
                                rejectCommits -> { rejectCommits = false; true }
                                rejectRollbackCommits -> { rejectRollbackCommits = false; true }
                                else -> false
                            }
                            if (reject) {
                                failedCommitAttempts++
                                return false
                            }
                            return committed
                        }
                    }
                }
            }
        }
    }
}
