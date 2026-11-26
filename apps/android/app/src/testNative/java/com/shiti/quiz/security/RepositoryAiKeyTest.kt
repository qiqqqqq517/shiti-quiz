package com.shiti.quiz.security

import android.content.Context
import com.shiti.quiz.data.AndroidQuizStorage
import com.shiti.quiz.state.QuizRepository
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import android.util.Base64
import java.io.File
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class RepositoryAiKeyTest {
    @get:Rule val keystore = TestKeystoreRule()
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val preferences get() = context.getSharedPreferences("shiti_quiz_native", Context.MODE_PRIVATE)

    @Before fun initialize() { QuizRepository.resetForTesting(); preferences.edit().clear().commit(); QuizRepository.init(context) }
    @After fun reset() { QuizRepository.resetForTesting() }

    @Test fun restartKeepsStoredAppDataAndEncryptedConfiguration() {
        val existingPrefs = preferences
        existingPrefs.edit().clear().commit()
        assertTrue(existingPrefs.edit()
            .putString("banks", """[{"id":"existing-bank","name":"已有题库","questions":[{"id":"existing-question","type":"single","question":"旧题目","options":[{"key":"A","text":"甲"},{"key":"B","text":"乙"}],"answer":["A"]}]}]""")
            .putString("active_bank_id", "existing-bank")
            .putBoolean("shiti_mode_enabled", true)
            .commit())

        val secretKey = SecretKeySpec(ByteArray(32) { 2 }, "AES")
        fun putOldSecret(root: JSONObject, key: String, value: String) {
            val keyHash = java.security.MessageDigest.getInstance("SHA-256")
                .digest(key.toByteArray(Charsets.UTF_8)).take(8).joinToString("") { "%02x".format(it.toInt() and 255) }
            val oldAlias = "shiti_secure_secrets_v1_$keyHash"
            TestKeystoreKeys.keys[oldAlias] = secretKey
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secretKey) }
            root.put(key, JSONObject()
                .put("alias", oldAlias)
                .put("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .put("value", Base64.encodeToString(cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)))
        }

        val oldSecrets = JSONObject()
        val oldConfiguration = """shiti-ai-config-v1:{"apiKey":"existing-test-key","provider":"OpenAI","apiBaseUrl":"https://example.com/v1","modelName":"existing-model"}"""
        putOldSecret(oldSecrets, AiApiKeyStore.SECRET_KEY, oldConfiguration)
        putOldSecret(oldSecrets, "webdav_password", "existing-webdav-password")
        File(context.noBackupFilesDir, "shiti_secure_secrets.json").apply {
            delete()
            writeText(oldSecrets.toString())
        }
        File(context.noBackupFilesDir, "shiti_secure_secrets.json.bak").delete()
        context.getSharedPreferences("shiti_webdav_settings", Context.MODE_PRIVATE).edit()
            .clear()
            .putString("base_url", "https://dav.example.com/dav/")
            .putString("username", "existing-user")
            .putString("remote_directory", "/ShirohaQuiz/Backups/")
            .putBoolean("remember_password", true)
            .commit()

        QuizRepository.resetForTesting()
        // This fixture represents an installation before SQLite became authoritative.
        context.deleteDatabase("shiti-quiz.db")
        QuizRepository.init(context)

        assertEquals("existing-bank", QuizRepository.activeBank()?.id)
        assertTrue(QuizRepository.shitiModeEnabled)
        assertEquals("existing-test-key", QuizRepository.aiApiKey)
        assertEquals("existing-model", QuizRepository.aiModelName)
        val oldWebDav = com.shiti.quiz.sync.webdav.WebDavSettingsStore(context)
        assertEquals("https://dav.example.com/dav/", oldWebDav.load().baseUrl)
        assertEquals("/ShirohaQuiz/Backups/", oldWebDav.load().remoteDirectory)
        assertEquals("existing-webdav-password", oldWebDav.loadPassword())
        assertTrue(QuizRepository.clearAiConfig(context))
        QuizRepository.resetForTesting()
        QuizRepository.init(context)
        assertEquals("", QuizRepository.aiApiKey)
        assertEquals("existing-bank", QuizRepository.activeBank()?.id)
    }

    @Test fun localModelWithoutKeyRemainsConfiguredAfterReload() {
        assertTrue(QuizRepository.setAiInterfaceConfig(context, "custom", "http://192.168.1.10:11434/v1", "", "local-model"))
        assertTrue(QuizRepository.isAiConfigured())
        QuizRepository.resetForTesting()
        QuizRepository.init(context)
        assertTrue(QuizRepository.isAiConfigured())
        assertEquals("", QuizRepository.aiApiKey)
    }

    @Test fun savingAndOrdinaryPersistenceNeverWritesPlaintextKey() {
        QuizRepository.setAiInterfaceConfig(context, "DeepSeek", "https://example.com/v1", "test-only-ai-key", "model")
        assertEquals("test-only-ai-key", QuizRepository.aiApiKey)
        val ciphertext = java.io.File(context.noBackupFilesDir, "shiti_secure_secrets.json")
        assertTrue(ciphertext.isFile)
        assertFalse(ciphertext.readText().contains("test-only-ai-key"))
        assertFalse(preferences.contains("ai_api_key"))
        QuizRepository.setDarkThemeEnabled(context, true)
        assertFalse(preferences.contains("ai_api_key"))
        QuizRepository.resetForTesting()
        QuizRepository.init(context)
        assertEquals("test-only-ai-key", QuizRepository.aiApiKey)
    }

    @Test fun legacyKeyMigratesWithoutChangingExistingConfiguration() {
        preferences.edit().putString("ai_api_key", "legacy-test-key").putString("ai_model_name", "old-model").commit()
        QuizRepository.resetForTesting()
        // Preserve the legacy-key migration fixture instead of editing a live primary database via prefs.
        context.deleteDatabase("shiti-quiz.db")
        QuizRepository.init(context)
        assertEquals("legacy-test-key", QuizRepository.aiApiKey)
        assertEquals("old-model", QuizRepository.aiModelName)
        assertFalse(preferences.contains("ai_api_key"))
        QuizRepository.resetForTesting()
        QuizRepository.init(context)
        assertEquals("legacy-test-key", QuizRepository.aiApiKey)
    }

    @Test fun explicitClearRemovesKeyWithoutTouchingOtherSecrets() {
        val secrets = SecureSecretStore(context)
        secrets.put("mineru_precise_token", "test-mineru-token")
        secrets.put("webdav_password", "test-webdav-password")
        QuizRepository.setAiInterfaceConfig(context, "DeepSeek", "https://example.com/v1", "test-only-ai-key", "model")
        QuizRepository.clearAiConfig(context)
        QuizRepository.resetForTesting()
        QuizRepository.init(context)
        assertEquals("", QuizRepository.aiApiKey)
        assertFalse(preferences.contains("ai_api_key"))
        assertEquals("test-mineru-token", secrets.get("mineru_precise_token"))
        assertEquals("test-webdav-password", secrets.get("webdav_password"))
    }

    @Test fun failedKeySaveDoesNotReplaceExistingSettings() {
        QuizRepository.setAiInterfaceConfig(context, "DeepSeek", "https://old.example.com/v1", "original-key", "old-model")
        val provider = java.security.Security.getProvider("AndroidKeyStore")
        java.security.Security.removeProvider("AndroidKeyStore")
        try {
            assertFalse(QuizRepository.setAiInterfaceConfig(context, "OpenAI", "https://new.example.com/v1", "new-key", "new-model"))
            assertEquals("original-key", QuizRepository.aiApiKey)
            assertEquals("old-model", QuizRepository.aiModelName)
            assertEquals("https://old.example.com/v1", QuizRepository.aiApiBaseUrl)
            assertNotNull(QuizRepository.aiCredentialWarning)
        } finally { java.security.Security.addProvider(provider) }
        QuizRepository.resetForTesting()
        QuizRepository.init(context)
        assertEquals("original-key", QuizRepository.aiApiKey)
    }

    @Test fun restartKeepsKeyAssociatedWithItsSavedProvider() {
        QuizRepository.setAiInterfaceConfig(context, "OpenAI", "https://new.example.com/v1", "new-test-key", "new-model")
        assertTrue(AndroidQuizStorage.open(context).commit(mapOf(
            "ai_provider" to "DeepSeek", "ai_api_base_url" to "https://old.example.com/v1", "ai_model_name" to "old-model"
        )))
        QuizRepository.resetForTesting()
        QuizRepository.init(context)
        assertEquals("new-test-key", QuizRepository.aiApiKey)
        assertEquals("OpenAI", QuizRepository.aiProvider)
        assertEquals("https://new.example.com/v1", QuizRepository.aiApiBaseUrl)
        assertEquals("new-model", QuizRepository.aiModelName)
    }
}
