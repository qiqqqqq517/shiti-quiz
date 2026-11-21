package com.shiti.quiz.desktop

import com.shiti.quiz.ai.AiProfile
import java.io.File
import java.nio.file.Files
import java.util.Base64
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNull

class DesktopAiProfileStoreTest {
    @Test
    fun currentWindowsUserCanReopenProfileWithoutPlaintextCredentials() = withDirectory { directory ->
        val profile = profile()
        val store = DesktopAiProfileStore(directory)
        assertNull(store.load())
        store.save(profile)

        val text = File(directory, "ai-profile.properties").readText()
        assertFalse(text.contains(profile.apiKey))
        assertFalse(text.contains(Base64.getEncoder().encodeToString(profile.apiKey.toByteArray(Charsets.UTF_8))))
        assertEquals(profile, DesktopAiProfileStore(directory).load())
    }

    @Test
    fun damagedCiphertextDoesNotSilentlyEraseTheProfile() = withDirectory { directory ->
        DesktopAiProfileStore(directory).save(profile())
        val file = File(directory, "ai-profile.properties")
        val properties = Properties().apply { file.inputStream().use(::load) }
        properties.setProperty("protectedKey", "invalid-base64")
        file.outputStream().use { properties.store(it, null) }
        val before = file.readBytes()

        assertFails { DesktopAiProfileStore(directory).load() }

        assertEquals(before.toList(), file.readBytes().toList())
    }

    @Test
    fun clearingAiConfigurationKeepsOtherApplicationData() = withDirectory { directory ->
        val other = File(directory, "quiz.sqlite").apply { writeText("unrelated-database") }
        val store = DesktopAiProfileStore(directory)
        store.save(profile())
        store.clear()

        assertNull(DesktopAiProfileStore(directory).load())
        assertEquals("unrelated-database", other.readText())
    }

    @Test
    fun rejectsCredentialsEmbeddedInTheEndpointBeforeReplacingExistingSettings() = withDirectory { directory ->
        val store = DesktopAiProfileStore(directory)
        val original = profile()
        store.save(original)

        assertFails { store.save(original.copy(apiBaseUrl = "https://user:password@example.com/v1")) }

        assertEquals(original, DesktopAiProfileStore(directory).load())
    }

    private fun profile() = AiProfile(
        apiBaseUrl = "https://example.com/v1", apiKey = "test-only-密钥-${java.util.UUID.randomUUID()}",
        modelName = "test-model", timeoutSeconds = 45
    )

    private fun withDirectory(block: (File) -> Unit) {
        val directory = Files.createTempDirectory("shiti-ai-profile-test-").toFile()
        try {
            block(directory)
        } finally {
            File(directory, "ai-profile.properties").delete()
            File(directory, "quiz.sqlite").delete()
            directory.delete()
        }
    }
}
