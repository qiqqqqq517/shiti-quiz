package com.shiti.quiz.sync.webdav

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.shiti.quiz.cloud.webdav.WebDavException
import com.shiti.quiz.cloud.webdav.WebDavSettings
import com.shiti.quiz.security.LocalSecretStore
import com.shiti.quiz.security.SecureSecretStore
import com.shiti.quiz.security.TestKeystoreRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class WebDavSettingsStoreTest : WebDavSettingsStoreTestSupport() {
    @Test fun failedSaveDoesNotPairOldAccountWithReplacementPasswordAfterRestart() {
        val original = WebDavSettings(
            baseUrl = "https://old.example.test/dav/",
            username = "original-user",
            remoteDirectory = "/Old/Backups/",
            rememberPassword = true,
        )
        WebDavSettingsStore(context).save(original, ORIGINAL_PASSWORD)

        val replacement = WebDavSettings(
            baseUrl = "https://new.example.test/dav/",
            username = "replacement-user",
            remoteDirectory = "/New/Backups/",
            rememberPassword = true,
        )
        val failingContext = CommitFailingContext(context)
        assertThrows(IllegalStateException::class.java) {
            WebDavSettingsStore(failingContext).save(replacement, REPLACEMENT_PASSWORD)
        }
        assertEquals(1, failingContext.failedCommitAttempts)

        val restored = WebDavSettingsStore(context)
        assertEquals(original, restored.load())
        assertEquals("original-user", restored.credentials().username)
        assertEquals(ORIGINAL_PASSWORD, restored.loadPassword())
    }

    @Test fun failedClearKeepsSavedSettingsAndPasswordAfterRestart() {
        val original = WebDavSettings(
            baseUrl = "https://dav.example.test/root/",
            username = "saved-user",
            rememberPassword = true,
        )
        WebDavSettingsStore(context).save(original, ORIGINAL_PASSWORD)

        val failingContext = CommitFailingContext(context)
        assertThrows(IllegalStateException::class.java) {
            WebDavSettingsStore(failingContext).clear()
        }
        assertEquals(1, failingContext.failedCommitAttempts)

        val restored = WebDavSettingsStore(context)
        assertEquals(original, restored.load())
        assertEquals(ORIGINAL_PASSWORD, restored.loadPassword())
    }

    @Test fun legacyFixedSecretAndConfigurationKeysRemainReadable() {
        preferences.edit()
            .putString("base_url", "https://legacy.example.test/dav/")
            .putString("username", "legacy-user")
            .putString("remote_directory", "/Legacy/Backups/")
            .putBoolean("remember_password", true)
            .commit()
        SecureSecretStore(context).put("webdav_password", ORIGINAL_PASSWORD)

        val restored = WebDavSettingsStore(context)
        assertEquals("https://legacy.example.test/dav/", restored.load().baseUrl)
        assertEquals("legacy-user", restored.load().username)
        assertEquals("/Legacy/Backups/", restored.load().remoteDirectory)
        assertTrue(restored.load().rememberPassword)
        assertEquals(ORIGINAL_PASSWORD, restored.loadPassword())
    }

    @Test fun unrememberedPasswordIsSessionOnlyAndIsNotRestored() {
        val settings = WebDavSettings(
            baseUrl = "https://dav.example.test/dav/",
            username = "session-user",
            rememberPassword = false,
        )
        val activeSession = WebDavSettingsStore(context)
        activeSession.save(settings, ORIGINAL_PASSWORD)
        assertEquals(ORIGINAL_PASSWORD, activeSession.loadPassword())

        assertNull(WebDavSettingsStore(context).loadPassword())
        assertFalse(SecureSecretStore(context).contains(WebDavSettingsStore.PASSWORD_SECRET_KEY))
    }

    @Test fun nullPasswordReusesOnlyForSameOriginAndAccount() {
        val original = WebDavSettings(
            baseUrl = "https://dav.example.test/one/",
            username = "same-user",
            rememberPassword = true,
        )
        val store = WebDavSettingsStore(context)
        store.save(original, ORIGINAL_PASSWORD)

        store.save(original.copy(baseUrl = "https://dav.example.test/two/"), password = null)
        assertEquals(ORIGINAL_PASSWORD, store.loadPassword())

        store.save(original.copy(username = "other-user"), password = null)
        assertNull(store.loadPassword())
    }

    @Test fun successfulSaveStagesIndependentSecretBeforeSwitchAndCleansOldAfterCommit() {
        val secrets = FaultInjectingSecretStore()
        val controlled = CommitFailingContext(context).apply { rejectCommits = false }
        val store = WebDavSettingsStore(controlled, secrets)
        store.save(savedSettings(), ORIGINAL_PASSWORD)
        val oldKey = passwordKey()
        secrets.events.clear()
        controlled.onCommit = {
            secrets.events += "commit"
            assertEquals(oldKey, passwordKey())
            assertEquals(ORIGINAL_PASSWORD, secrets.values[oldKey])
            assertEquals(2, secrets.values.size)
        }
        secrets.onRemove = { assertTrue(passwordKey() != oldKey) }

        val replacement = savedSettings().copy(baseUrl = "https://new.example.test/dav/", username = "new-user")
        assertEquals(replacement, store.save(replacement, REPLACEMENT_PASSWORD))

        val newKey = passwordKey()
        assertTrue(newKey.startsWith("webdav_password."))
        assertTrue(newKey != oldKey)
        assertEquals(mapOf(newKey to REPLACEMENT_PASSWORD), secrets.values)
        assertEquals("put:$newKey", secrets.events.first())
        assertEquals("commit", secrets.events[1])
        assertEquals("remove:$oldKey", secrets.events[2])
        assertEquals(REPLACEMENT_PASSWORD, WebDavSettingsStore(context, secrets).loadPassword())
        assertFalse(preferences.all.values.any { it.toString().contains("fixture-password") })
    }

    @Test fun rejectedSaveCleansCandidateAndPreservesReferencedSecret() {
        val secrets = FaultInjectingSecretStore()
        WebDavSettingsStore(context, secrets).save(savedSettings(), ORIGINAL_PASSWORD)
        val oldPreferences = preferences.all.toMap()
        val oldSecrets = secrets.values.toMap()
        secrets.events.clear()
        val controlled = CommitFailingContext(context)

        assertThrows(IllegalStateException::class.java) {
            WebDavSettingsStore(controlled, secrets).save(savedSettings(), REPLACEMENT_PASSWORD)
        }

        assertEquals(1, controlled.failedCommitAttempts)
        assertEquals(oldPreferences, preferences.all)
        assertEquals(oldSecrets, secrets.values)
        val candidate = secrets.events.first().removePrefix("put:")
        assertTrue(candidate !in oldSecrets)
        assertEquals(listOf("put:$candidate", "remove:$candidate"), secrets.events)
        assertEquals(ORIGINAL_PASSWORD, WebDavSettingsStore(context, secrets).loadPassword())
    }

    @Test fun rejectedSwitchToSessionModeKeepsRememberedSecret() {
        val secrets = FaultInjectingSecretStore()
        WebDavSettingsStore(context, secrets).save(savedSettings(), ORIGINAL_PASSWORD)
        val oldSecrets = secrets.values.toMap()
        val controlled = CommitFailingContext(context)

        assertThrows(IllegalStateException::class.java) {
            WebDavSettingsStore(controlled, secrets).save(savedSettings().copy(rememberPassword = false), null)
        }

        assertEquals(1, controlled.failedCommitAttempts)
        assertEquals(savedSettings(), WebDavSettingsStore(context, secrets).load())
        assertEquals(oldSecrets, secrets.values)
        assertEquals(ORIGINAL_PASSWORD, WebDavSettingsStore(context, secrets).loadPassword())
    }

    @Test fun rejectedSessionSaveKeepsActiveSessionForBothRememberModes() {
        for (remember in listOf(false, true)) {
            val secrets = FaultInjectingSecretStore()
            val controlled = CommitFailingContext(context).apply { rejectCommits = false }
            val store = WebDavSettingsStore(controlled, secrets)
            val original = savedSettings().copy(rememberPassword = false)
            store.save(original, ORIGINAL_PASSWORD)
            val oldPreferences = preferences.all.toMap()
            controlled.rejectCommits = true

            assertThrows(IllegalStateException::class.java) {
                store.save(original.copy(rememberPassword = remember), REPLACEMENT_PASSWORD)
            }

            assertEquals(1, controlled.failedCommitAttempts)
            assertEquals(oldPreferences, preferences.all)
            assertEquals(original, store.load())
            assertEquals(ORIGINAL_PASSWORD, store.loadPassword())
            assertTrue(secrets.values.isEmpty())
            assertNull(WebDavSettingsStore(context, secrets).loadPassword())
        }
    }

    @Test fun rejectedClearKeepsSessionUntilSuccessfulRetry() {
        val secrets = FaultInjectingSecretStore()
        val controlled = CommitFailingContext(context).apply { rejectCommits = false }
        val store = WebDavSettingsStore(controlled, secrets)
        val original = savedSettings().copy(rememberPassword = false)
        store.save(original, ORIGINAL_PASSWORD)
        controlled.rejectCommits = true

        assertThrows(IllegalStateException::class.java) { store.clear() }

        assertEquals(1, controlled.failedCommitAttempts)
        assertEquals(original, store.load())
        assertEquals(ORIGINAL_PASSWORD, store.loadPassword())
        controlled.rejectCommits = false
        store.clear()
        assertEquals(WebDavSettings(), store.load())
        assertNull(store.loadPassword())
        assertTrue(preferences.all.isEmpty())
        assertTrue(secrets.values.isEmpty())
    }

    @Test fun failedSecretWriteBeforeOrAfterMutationNeverCommitsConfiguration() {
        for (afterWrite in listOf(false, true)) {
            val secrets = FaultInjectingSecretStore()
            WebDavSettingsStore(context, secrets).save(savedSettings(), ORIGINAL_PASSWORD)
            val oldPreferences = preferences.all.toMap()
            val oldSecrets = secrets.values.toMap()
            val failure = IllegalStateException("injected secret write failure")
            secrets.putFailure = failure
            secrets.failPutAfterWrite = afterWrite
            val controlled = CommitFailingContext(context).apply { rejectCommits = false }

            val actual = assertThrows(IllegalStateException::class.java) {
                WebDavSettingsStore(controlled, secrets).save(savedSettings(), REPLACEMENT_PASSWORD)
            }

            assertSame(failure, actual)
            assertEquals(0, controlled.commitAttempts)
            assertEquals(oldPreferences, preferences.all)
            assertEquals(oldSecrets, secrets.values)
            assertEquals(ORIGINAL_PASSWORD, WebDavSettingsStore(context, secrets).loadPassword())
        }
    }

    @Test fun candidateCleanupFailureDoesNotHideConfigurationFailureOrRemoveOldSecret() {
        val secrets = FaultInjectingSecretStore()
        WebDavSettingsStore(context, secrets).save(savedSettings(), ORIGINAL_PASSWORD)
        val oldKey = passwordKey()
        secrets.events.clear()
        secrets.removeFailure = IllegalStateException("injected candidate cleanup failure")
        val controlled = CommitFailingContext(context)

        val failure = assertThrows(IllegalStateException::class.java) {
            WebDavSettingsStore(controlled, secrets).save(savedSettings(), REPLACEMENT_PASSWORD)
        }

        assertEquals("无法保存 WebDAV 配置。", failure.message)
        assertEquals(1, controlled.failedCommitAttempts)
        assertEquals(oldKey, passwordKey())
        assertFalse("remove:$oldKey" in secrets.events)
        assertEquals(ORIGINAL_PASSWORD, WebDavSettingsStore(context, secrets).loadPassword())
    }

    @Test fun thrownConfigurationCommitCleansCandidateAndKeepsOldCredentials() {
        val secrets = FaultInjectingSecretStore()
        WebDavSettingsStore(context, secrets).save(savedSettings(), ORIGINAL_PASSWORD)
        val oldSecrets = secrets.values.toMap()
        val failure = IllegalStateException("injected configuration commit exception")
        val controlled = CommitFailingContext(context).apply { commitFailure = failure }

        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            WebDavSettingsStore(controlled, secrets).save(savedSettings(), REPLACEMENT_PASSWORD)
        })

        assertEquals(1, controlled.failedCommitAttempts)
        assertEquals(oldSecrets, secrets.values)
        assertEquals(ORIGINAL_PASSWORD, WebDavSettingsStore(context, secrets).loadPassword())
    }
}
