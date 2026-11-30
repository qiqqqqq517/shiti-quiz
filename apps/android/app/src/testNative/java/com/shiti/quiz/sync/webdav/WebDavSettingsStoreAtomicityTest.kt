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
class WebDavSettingsStoreAtomicityTest : WebDavSettingsStoreTestSupport() {
    @Test fun failedPreferenceRollbackKeepsCandidateSecretForPossiblePersistedReference() {
        val secrets = FaultInjectingSecretStore()
        val original = savedSettings()
        val replacement = original.copy(username = "replacement-user")
        WebDavSettingsStore(context, secrets).save(original, ORIGINAL_PASSWORD)
        val oldKey = passwordKey()
        secrets.events.clear()
        val controlled = CommitFailingContext(context).apply { rejectRollbackCommits = true }
        val failingStore = WebDavSettingsStore(controlled, secrets)

        assertThrows(IllegalStateException::class.java) { failingStore.save(replacement, REPLACEMENT_PASSWORD) }

        assertEquals(2, controlled.failedCommitAttempts)
        val candidate = secrets.events.first().removePrefix("put:")
        assertTrue(candidate != oldKey)
        assertEquals(original, WebDavSettingsStore(context, secrets).load())
        assertEquals(ORIGINAL_PASSWORD, WebDavSettingsStore(context, secrets).loadPassword())
        assertEquals(REPLACEMENT_PASSWORD, secrets.values[candidate])
    }

    @Test fun obsoleteSecretCleanupFailureDoesNotRollBackSuccessfulSave() {
        val secrets = FaultInjectingSecretStore()
        val store = WebDavSettingsStore(context, secrets)
        store.save(savedSettings(), ORIGINAL_PASSWORD)
        val oldKey = passwordKey()
        secrets.removeFailure = IllegalStateException("injected obsolete cleanup failure")
        val replacement = savedSettings().copy(username = "replacement-user")

        assertEquals(replacement, store.save(replacement, REPLACEMENT_PASSWORD))

        assertTrue(passwordKey() != oldKey)
        assertEquals(replacement, WebDavSettingsStore(context, secrets).load())
        assertEquals(REPLACEMENT_PASSWORD, WebDavSettingsStore(context, secrets).loadPassword())
    }

    @Test fun clearCommitsDereferenceBeforeSecretDeletionAndToleratesCleanupFailure() {
        for (failCleanup in listOf(false, true)) {
            val secrets = FaultInjectingSecretStore()
            val store = WebDavSettingsStore(context, secrets)
            store.save(savedSettings(), ORIGINAL_PASSWORD)
            secrets.onRemove = {
                assertTrue(preferences.all.isEmpty())
                assertEquals(WebDavSettings(), store.load())
                assertNull(store.loadPassword())
            }
            if (failCleanup) secrets.removeFailure = IllegalStateException("injected clear cleanup failure")

            store.clear()

            assertTrue(preferences.all.isEmpty())
            assertNull(WebDavSettingsStore(context, secrets).loadPassword())
            if (!failCleanup) assertTrue(secrets.values.isEmpty())
        }
    }

    @Test fun failedClearRestoreRetainsSecretWhileOldReferenceRemainsInMemory() {
        val secrets = FaultInjectingSecretStore()
        val original = savedSettings()
        WebDavSettingsStore(context, secrets).save(original, ORIGINAL_PASSWORD)
        val oldPreferences = preferences.all.toMap()
        val oldSecrets = secrets.values.toMap()
        val controlled = CommitFailingContext(context).apply { rejectRollbackCommits = true }

        assertThrows(IllegalStateException::class.java) { WebDavSettingsStore(controlled, secrets).clear() }

        assertEquals(2, controlled.failedCommitAttempts)
        assertEquals(oldPreferences, preferences.all)
        assertEquals(oldSecrets, secrets.values)
        assertEquals(original, WebDavSettingsStore(context, secrets).load())
        assertEquals(ORIGINAL_PASSWORD, WebDavSettingsStore(context, secrets).loadPassword())
    }

    @Test fun legacyFixedSecretMigratesOnlyAfterSuccessfulConfigurationCommit() {
        seedLegacySettings()
        val secrets = FaultInjectingSecretStore().apply {
            values[WebDavSettingsStore.PASSWORD_SECRET_KEY] = ORIGINAL_PASSWORD
        }
        val controlled = CommitFailingContext(context)
        val store = WebDavSettingsStore(controlled, secrets)

        assertThrows(IllegalStateException::class.java) { store.save(savedSettings(), null) }

        assertEquals(1, controlled.failedCommitAttempts)
        assertFalse(preferences.contains(PASSWORD_KEY_PREFERENCE))
        assertEquals(mapOf(WebDavSettingsStore.PASSWORD_SECRET_KEY to ORIGINAL_PASSWORD), secrets.values)
        assertEquals(ORIGINAL_PASSWORD, WebDavSettingsStore(context, secrets).loadPassword())
        controlled.rejectCommits = false
        store.save(savedSettings(), null)
        assertEquals(mapOf(passwordKey() to ORIGINAL_PASSWORD), secrets.values)
        assertEquals(ORIGINAL_PASSWORD, WebDavSettingsStore(context, secrets).loadPassword())
    }

    @Test fun emptyPasswordDoesNotResurrectLegacyOrObsoleteSecretAfterCleanupFailure() {
        val secrets = FaultInjectingSecretStore()
        val store = WebDavSettingsStore(context, secrets)
        store.save(savedSettings(), ORIGINAL_PASSWORD)
        secrets.values[WebDavSettingsStore.PASSWORD_SECRET_KEY] = "stale-fixture-password"
        secrets.removeFailure = IllegalStateException("injected obsolete cleanup failure")

        store.save(savedSettings(), "")

        assertNull(store.loadPassword())
        assertNull(WebDavSettingsStore(context, secrets).loadPassword())
        assertThrows(WebDavException::class.java) { store.credentials() }
    }

    @Test fun sessionPasswordFollowsSuccessfulSameAccountSaveButNotExternalConfigurationSwitch() {
        val secrets = FaultInjectingSecretStore()
        val store = WebDavSettingsStore(context, secrets)
        val original = savedSettings().copy(rememberPassword = false)
        store.save(original, ORIGINAL_PASSWORD)
        store.save(original.copy(baseUrl = "https://dav.example.test/another/"), null)
        assertEquals(ORIGINAL_PASSWORD, store.loadPassword())
        assertTrue(secrets.values.isEmpty())
        val otherSession = WebDavSettingsStore(context, secrets)
        otherSession.save(original.copy(username = "other-user"), REPLACEMENT_PASSWORD)
        assertNull(store.loadPassword())
        otherSession.save(original, null)
        assertNull(store.loadPassword())
        assertNull(otherSession.loadPassword())
    }

    @Test fun nullPasswordNeverCrossesOriginOrPortAndExplicitForgetDropsSession() {
        val secrets = FaultInjectingSecretStore()
        val store = WebDavSettingsStore(context, secrets)
        val original = savedSettings().copy(rememberPassword = false)
        for (url in listOf("https://other.example.test/dav/", "https://dav.example.test:8443/dav/")) {
            store.save(original, ORIGINAL_PASSWORD)
            store.save(original.copy(baseUrl = url), null)
            assertNull(store.loadPassword())
        }
        store.save(original, ORIGINAL_PASSWORD)
        store.forgetSessionPassword()
        assertNull(store.loadPassword())
        assertTrue(secrets.values.isEmpty())
    }

    @Test fun passwordCanMoveBetweenRememberedAndSessionOnlyWithoutCrossingModes() {
        val secrets = FaultInjectingSecretStore()
        val store = WebDavSettingsStore(context, secrets)
        store.save(savedSettings(), ORIGINAL_PASSWORD)
        val persistedKey = passwordKey()

        store.save(savedSettings().copy(rememberPassword = false), null)

        assertTrue(secrets.values.isEmpty())
        assertTrue(passwordKey() != persistedKey)
        assertEquals(ORIGINAL_PASSWORD, store.loadPassword())
        assertNull(WebDavSettingsStore(context, secrets).loadPassword())
        store.save(savedSettings(), null)
        assertEquals(mapOf(passwordKey() to ORIGINAL_PASSWORD), secrets.values)
        assertEquals(ORIGINAL_PASSWORD, WebDavSettingsStore(context, secrets).loadPassword())
    }

    @Test fun thrownClearCommitLeavesSettingsAndSecretUntouched() {
        val secrets = FaultInjectingSecretStore()
        WebDavSettingsStore(context, secrets).save(savedSettings(), ORIGINAL_PASSWORD)
        val oldPreferences = preferences.all.toMap()
        val oldSecrets = secrets.values.toMap()
        val failure = IllegalStateException("injected clear commit exception")
        val controlled = CommitFailingContext(context).apply { commitFailure = failure }

        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            WebDavSettingsStore(controlled, secrets).clear()
        })

        assertEquals(1, controlled.failedCommitAttempts)
        assertEquals(oldPreferences, preferences.all)
        assertEquals(oldSecrets, secrets.values)
        assertEquals(ORIGINAL_PASSWORD, WebDavSettingsStore(context, secrets).loadPassword())
    }

    @Test fun invalidReferenceCannotReadOrDeleteAnUnrelatedSecret() {
        val secrets = FaultInjectingSecretStore().apply { values["unrelated-secret"] = "unrelated-fixture-value" }
        seedLegacySettings()
        assertTrue(preferences.edit().putString(PASSWORD_KEY_PREFERENCE, "unrelated-secret").commit())
        val store = WebDavSettingsStore(context, secrets)

        assertNull(store.loadPassword())
        store.clear()

        assertEquals(mapOf("unrelated-secret" to "unrelated-fixture-value"), secrets.values)
    }

    @Test fun validationFailureLeavesConfigurationAndSecretsUntouched() {
        val secrets = FaultInjectingSecretStore()
        val store = WebDavSettingsStore(context, secrets)
        store.save(savedSettings(), ORIGINAL_PASSWORD)
        val oldPreferences = preferences.all.toMap()
        val oldSecrets = secrets.values.toMap()

        assertThrows(IllegalArgumentException::class.java) {
            store.save(savedSettings().copy(baseUrl = "http://unsafe.example.test/"), REPLACEMENT_PASSWORD)
        }
        assertThrows(IllegalArgumentException::class.java) { store.save(savedSettings(), "invalid\r\npassword") }

        assertEquals(oldPreferences, preferences.all)
        assertEquals(oldSecrets, secrets.values)
        assertEquals(ORIGINAL_PASSWORD, store.loadPassword())
    }
}
