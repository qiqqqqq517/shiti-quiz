package com.shiti.quiz.compose.platform.cloud

import com.shiti.quiz.cloud.webdav.WebDavSettings
import androidx.compose.ui.graphics.ImageBitmap
import com.shiti.quiz.compose.platform.ImportDocument
import com.shiti.quiz.compose.platform.PlatformServices
import com.shiti.quiz.data.DatabaseFactory
import com.shiti.quiz.data.DesktopDatabaseDriverFactory
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.model.QuestionType
import okhttp3.Credentials
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CloudBackupServiceTest {
    private val first = WebDavSettings("https://old.example/dav/", "old-user", "/old/", true)
    private val second = WebDavSettings("https://new.example/dav/", "new-user", "/new/", true)

    @Test fun backupFilenameAndSidecarUseTheHostBuildVersion() = fixture { _, service, catalog, dav ->
        catalog.replaceBank("local", "本机题库", "测试", listOf(question()))
        service.save(first, "fixture-key")
        val entry = service.upload()
        assertEquals("9.8.7", entry.appVersion)
        assertTrue(entry.fileName.contains("v9_8_7"))
        val sidecar = dav.files.entries.single { it.key.endsWith(".meta.json") }.value.toString(Charsets.UTF_8)
        assertEquals("9.8.7", org.json.JSONObject(sidecar).getString("appVersion"))
    }

    @Test fun connectionTestUsesTheEntireDraftWithoutFirstSavingIt() = fixture { _, service, _, dav ->
        service.test(service.connection(second, "new-fixture-key"))
        assertTrue(dav.requests.isNotEmpty())
        assertTrue(dav.requests.all { it.url.host == "new.example" && it.header("Authorization") ==
            Credentials.basic("new-user", "new-fixture-key", Charsets.UTF_8) })
        assertEquals("", service.settings().baseUrl)
    }

    @Test fun editedDraftDoesNotMixNewPasswordWithSavedEndpoint() = fixture { _, service, _, dav ->
        service.save(first, "old-fixture-key")
        service.test(service.connection(second, "new-fixture-key"))
        assertTrue(dav.requests.all { it.url.host == "new.example" && it.header("Authorization") ==
            Credentials.basic("new-user", "new-fixture-key", Charsets.UTF_8) })
        assertEquals(first.validated(), service.settings())
    }

    @Test fun blankPasswordCannotBeReusedForAnotherOriginAccountOrPort() = fixture { _, service, _, dav ->
        service.save(first, "old-fixture-key")
        listOf(second, first.copy(username = "other-user"), first.copy(baseUrl = "https://old.example:8443/dav/")).forEach { target ->
            assertFailsWith<IllegalArgumentException> { service.save(target, "") }
            assertFailsWith<IllegalArgumentException> { service.connection(target, "") }
        }
        service.test(service.connection())
        assertEquals(first.validated(), service.settings())
        assertTrue(dav.requests.all { it.url.host == "old.example" && it.header("Authorization") ==
            Credentials.basic("old-user", "old-fixture-key", Charsets.UTF_8) })
    }

    @Test fun blankPasswordCanBeKeptForTheSameOriginAndAccount() = fixture { _, service, _, dav ->
        service.save(first, "old-fixture-key")
        val moved = first.copy(baseUrl = "https://old.example/another/", remoteDirectory = "/moved/")
        service.save(moved, "")
        service.test(service.connection())
        assertEquals(moved.validated(), service.settings())
        assertTrue(dav.requests.all { it.header("Authorization") == Credentials.basic("old-user", "old-fixture-key", Charsets.UTF_8) })
    }

    @Test fun capturedWorkflowKeepsItsTargetEvenWhenSettingsChange() = fixture { _, service, _, dav ->
        service.save(first, "old-fixture-key")
        val captured = service.connection()
        service.save(second, "new-fixture-key")
        service.test(captured)
        assertTrue(dav.requests.all { it.url.host == "old.example" && it.header("Authorization") ==
            Credentials.basic("old-user", "old-fixture-key", Charsets.UTF_8) })
        dav.requests.clear()
        service.test(service.connection())
        assertTrue(dav.requests.all { it.url.host == "new.example" && it.header("Authorization") ==
            Credentials.basic("new-user", "new-fixture-key", Charsets.UTF_8) })
    }

    @Test fun interruptedConfigurationSaveKeepsOldConfigurationAndSecretTogether() = fixture { platform, service, _, dav ->
        service.save(first, "old-fixture-key")
        platform.failNextConnectionWrite = true
        assertFailsWith<IllegalStateException> { service.save(second, "new-fixture-key") }
        service.test(service.connection())
        assertEquals(first.validated(), service.settings())
        assertEquals(listOf("old-fixture-key"), platform.secrets.values.toList())
        assertTrue(dav.requests.all { it.url.host == "old.example" && it.header("Authorization") ==
            Credentials.basic("old-user", "old-fixture-key", Charsets.UTF_8) })
        assertFalse(platform.settings.values.any { it.contains("fixture-key") })
    }

    @Test fun legacySavedConfigurationCanBeReadAndMigratedWithoutLosingItsPassword() = fixture { platform, service, _, dav ->
        platform.settings.putAll(mapOf("webdav.base" to first.baseUrl, "webdav.username" to first.username,
            "webdav.directory" to first.remoteDirectory, "webdav.remember" to "true"))
        platform.secrets["webdav.password"] = "old-fixture-key"
        service.save(first, "")
        service.test(service.connection())
        assertFalse("webdav.password" in platform.secrets)
        assertEquals(1, platform.secrets.size)
        assertTrue(dav.requests.all { it.header("Authorization") == Credentials.basic("old-user", "old-fixture-key", Charsets.UTF_8) })
    }

    @Test fun forgettingPasswordDisablesAutomaticBackupAndKeepsNoSavedSecret() = fixture { platform, service, _, _ ->
        service.save(first, "old-fixture-key")
        platform.settings["webdav.auto.days"] = "1"
        service.save(first.copy(rememberPassword = false), "")
        assertTrue(platform.secrets.isEmpty())
        assertEquals("0", platform.settings["webdav.auto.days"])
        assertFailsWith<IllegalArgumentException> { service.connection() }
        service.connection(first.copy(rememberPassword = false), "explicit-fixture-key")
    }

    @Test fun cancelledRestoreNeverReplacesLocalContents() = fixture { platform, service, catalog, _ ->
        catalog.replaceBank("local", "本机题库", "测试", listOf(question()))
        val task = service.newTask()
        assertTrue(service.cancel())
        assertFailsWith<CancellationException> { service.restore(incoming(), true, task) }
        assertEquals(listOf("local"), catalog.banks().map { it.id })
        assertTrue(platform.assetRoot.listFiles().orEmpty().isEmpty())
    }

    @Test fun creatingANewTaskDoesNotReviveTheOldCancelledRestore() = fixture { _, service, catalog, _ ->
        catalog.replaceBank("local", "本机题库", "测试", listOf(question()))
        val previous = service.newTask()
        service.cancel()
        val next = service.newTask()
        assertFailsWith<CancellationException> { service.restore(incoming(), true, previous) }
        assertEquals(listOf("local"), catalog.banks().map { it.id })
        service.restore(incoming(), true, next)
        assertEquals(listOf("incoming"), catalog.banks().map { it.id })
    }

    @Test fun committingRestoreRejectsCancellationAndCompletesBeforeAnotherTask() = fixture { _, service, catalog, _ ->
        catalog.replaceBank("local", "本机题库", "测试", listOf(question()))
        val task = service.newTask()
        var notified = false
        service.restore(incoming(), true, task) {
            notified = true
            assertTrue(task.isCommitting)
            assertFalse(service.cancel())
            assertFailsWith<IllegalStateException> { service.newTask() }
        }
        assertTrue(notified)
        assertEquals(listOf("incoming"), catalog.banks().map { it.id })
        service.newTask().checkCancelled()
    }

    private fun question() = Question(id = "q", type = QuestionType.SHORT, question = "测试题")
    private fun incoming() = """{"banks":[{"id":"incoming","name":"导入题库","questions":[{"id":"q","type":"SHORT","question":"导入题"}]}]}""".toByteArray()

    private fun fixture(action: (ServiceTestPlatform, CloudBackupService, QuestionBankStore, WebDavClientTest.FakeDav) -> Unit) {
        val root = Files.createTempDirectory("shiti-cloud-service-").toFile()
        val platform = ServiceTestPlatform(root)
        val driver = DesktopDatabaseDriverFactory(File(root, "data.sqlite")).createDriver()
        try {
            val database = DatabaseFactory.create(driver)
            val dav = WebDavClientTest.FakeDav()
            val service = CloudBackupService(database, platform) { connection -> connection.client(dav) }
            action(platform, service, QuestionBankStore(database), dav)
        } finally { driver.close(); root.deleteRecursively() }
    }
}

internal class ServiceTestPlatform(val root: File) : PlatformServices {
    override val appVersion: String = "9.8.7"
    override val assetRoot = File(root, "question_assets").apply { mkdirs() }
    val settings = linkedMapOf<String, String>()
    val secrets = linkedMapOf<String, String>()
    var failNextConnectionWrite = false
    override fun chooseImportDocument(): ImportDocument? = null
    override fun choosePdfDocument(): ImportDocument? = null
    override fun saveDocument(suggestedName: String, bytes: ByteArray): Boolean = false
    override fun decodeImage(path: String): ImageBitmap? = null
    override fun saveImage(sourceName: String, order: Int, bytes: ByteArray): QuestionImage = error("测试不会请求创建图片")
    override fun loadSecret(key: String): String? = secrets[key]
    override fun saveSecret(key: String, value: String?) { if (value == null) secrets.remove(key) else secrets[key] = value }
    override fun loadSetting(key: String): String? = settings[key]
    override fun saveSetting(key: String, value: String?) {
        if (key == "webdav.connection" && failNextConnectionWrite) { failNextConnectionWrite = false; error("模拟配置写入失败") }
        if (value == null) settings.remove(key) else settings[key] = value
    }
}
