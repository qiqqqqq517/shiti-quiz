package com.shiti.quiz.security

import android.content.Context
import com.shiti.quiz.ai.AiProfile
import com.shiti.quiz.ai.AndroidAiProfileStore
import com.shiti.quiz.state.QuizRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AndroidAiProfileStoreTest {
    @get:Rule val keystore = TestKeystoreRule()
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val preferences get() = context.getSharedPreferences("shiti_quiz_native", Context.MODE_PRIVATE)

    @Before fun initialize() {
        QuizRepository.resetForTesting()
        preferences.edit().clear().commit()
        QuizRepository.init(context)
        assertTrue(QuizRepository.clearAiConfig(context))
    }

    @After fun reset() = QuizRepository.resetForTesting()

    @Test fun readsAndPersistsTheExistingEncryptedConfiguration() {
        val store = AndroidAiProfileStore(context)
        assertNull(store.load())
        val profile = AiProfile("https://example.com/v1", "adapter-test-secret", "test-model", 90)

        store.save(profile)

        assertEquals(profile, store.load())
        assertFalse(preferences.contains("ai_api_key"))
        assertFalse(File(context.noBackupFilesDir, "shiti_secure_secrets.json").readText().contains(profile.apiKey))
        QuizRepository.resetForTesting()
        QuizRepository.init(context)
        assertEquals(profile, store.load())
    }

    @Test fun clearingTheSharedProfileKeepsOtherEncryptedCredentials() {
        val secrets = SecureSecretStore(context)
        secrets.put("webdav_password", "unrelated-password")
        val store = AndroidAiProfileStore(context)
        store.save(AiProfile("http://127.0.0.1:11434/v1", "", "local-model"))

        store.clear()

        assertNull(store.load())
        assertEquals("unrelated-password", secrets.get("webdav_password"))
    }
}
