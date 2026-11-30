package com.shiti.quiz.sync.webdav

import com.shiti.quiz.cloud.webdav.WebDavClient
import com.shiti.quiz.cloud.webdav.WebDavSettings
import com.shiti.quiz.state.BackupExportSnapshot
import com.shiti.quiz.state.BackupExportAssetLeaseRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@OptIn(ExperimentalCoroutinesApi::class)
class WebDavBackupManagerTest {
    @Test fun downloadPreviewRequiresExplicitConfirmationBeforeMutation() = runBlocking {
        withManager { manager, counters ->
            val uploaded = manager.uploadBackupAndAwait()!!
            assertTrue(manager.prepareRestore(uploaded.entry))
            awaitTerminal(manager)
            val preview = manager.preparedRestore.value!!
            assertEquals(0, counters[0])
            assertFalse(manager.restorePrepared(preview.token, WebDavRestoreMode.REPLACE_CONTENT_KEEP_SETTINGS, false))
            assertEquals(0, counters[0])
            assertTrue(manager.restorePrepared(preview.token, WebDavRestoreMode.REPLACE_CONTENT_KEEP_SETTINGS, true))
            awaitTerminal(manager)
            assertEquals(1, counters[0])
            assertNull(manager.preparedRestore.value)
        }
    }

    @Test fun completedUploadLeavesSlotFreeAndNoPrivateZipCache() = runBlocking {
        withManager { manager, _ ->
            val uploaded = manager.uploadBackupAndAwait()!!
            assertTrue(uploaded.entry.integrityAvailable)
            assertFalse(manager.isBusy())
            assertEquals(WebDavTaskStage.SUCCEEDED, manager.task.value!!.stage)
            val cache = java.io.File(RuntimeEnvironment.getApplication().noBackupFilesDir, "webdav_cache")
            assertTrue(cache.listFiles().orEmpty().none { it.extension == "zip" || it.extension == "json" })
            assertFalse(manager.cancelTask("a-different-task"))
        }
    }

    @Test fun verifiedDownloadIsConsumedOnceByTheSaveFlow() = runBlocking {
        withManager { manager, _ ->
            val uploaded = manager.uploadBackupAndAwait()!!
            assertTrue(manager.downloadBackup(uploaded.entry))
            awaitTerminal(manager)

            val cached = manager.downloadedFile.value!!
            assertTrue(cached.isFile)
            assertTrue(manager.consumeDownloadedFile(cached))
            assertNull(manager.downloadedFile.value)
            assertFalse(manager.consumeDownloadedFile(cached))
        }
    }

    @Test fun windowsBackupCanBePreviewedWithoutItsMetadataSidecar() = runBlocking {
        val digest = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        val name = "shiti-quiz-backup-20261119-102030000-0123456789abcdef0123456789abcdef-windows-v0_1_0-sha256-$digest.zip"
        val dav = WebDavClientTest.FakeDav().apply {
            files["/dav/ShiTi/Backups/$name"] = "abc".toByteArray()
        }
        withManager(dav = dav) { manager, _ ->
            assertTrue(manager.refreshBackups())
            awaitTerminal(manager)
            val entry = manager.backups.value.single()
            assertEquals("windows", entry.source)
            assertEquals(digest, entry.sha256)
            assertTrue(entry.integrityAvailable)
            assertTrue(manager.prepareRestore(entry))
            awaitTerminal(manager)
            assertEquals(entry, manager.preparedRestore.value?.entry)
        }
    }

    @Test fun zeroBankSnapshotWithIndependentRecordsIsAccepted() = runBlocking {
        withManager(preview = WebDavBackupPreview(0, 0, recordCount = 1, includesStudyRecords = true)) { manager, _ ->
            assertNotNull(manager.uploadBackupAndAwait())
        }
    }

    @Test fun webDavUploadReleasesSnapshotAssetLeaseAfterEncoding() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val asset = java.io.File(context.noBackupFilesDir, "webdav-lease-fixture.png").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }
        val snapshot = BackupExportSnapshot(
            kind = "shiti_quiz_full_backup", selectedBanks = emptyList(),
            includeWrongBook = true, includeSlashedQuestions = true, includeFavorites = true,
            includeStudyRecords = true, activeBankId = null, wrongBook = emptyList(),
            slashedQuestions = emptyList(), favoriteQuestions = emptyList(), studyRecords = emptyList(),
            practiceSequentialProgress = emptyMap(), practiceReciteSequentialProgress = emptyMap(),
            settings = emptyMap(), assetLease = BackupExportAssetLeaseRegistry.acquire(listOf(asset.absolutePath))
        )
        withManager(snapshot = { snapshot }) { manager, _ ->
            assertNotNull(manager.uploadBackupAndAwait())
            assertTrue(BackupExportAssetLeaseRegistry.deferDeleteOrDelete(asset))
            assertFalse("completed WebDAV export must release its image lease", asset.exists())
        }
    }

    @Test fun automaticBackupDefaultsRemainOff() {
        val context = RuntimeEnvironment.getApplication()
        val defaults = WebDavAutoBackup.load(context)
        assertEquals(0, defaults.intervalDays)
        assertFalse(defaults.deleteOldBackups)
        assertThrows(IllegalArgumentException::class.java) {
            WebDavAutoBackup.save(context, defaults.copy(intervalDays = 1))
        }
        assertEquals(0, WebDavAutoBackup.load(context).intervalDays)
    }

    @Test fun reloadPreservesSavedWebDavSettingsAndAutomaticBackupPreferences() {
        val context = RuntimeEnvironment.getApplication()
        val webdav = context.getSharedPreferences("shiti_webdav_settings", android.content.Context.MODE_PRIVATE)
        assertTrue(webdav.edit().clear()
            .putString("base_url", "https://dav.example.com/dav/")
            .putString("username", "legacy-user")
            .putString("remote_directory", "/ShirohaQuiz/Backups/")
            .putBoolean("remember_password", true)
            .commit())
        val automatic = context.getSharedPreferences("shiti_webdav_auto", android.content.Context.MODE_PRIVATE)
        assertTrue(automatic.edit().clear()
            .putInt("days", 7)
            .putBoolean("wifi", false)
            .putBoolean("charging", true)
            .putInt("keep", 20)
            .putBoolean("delete", true)
            .commit())

        val loadedSettings = WebDavSettingsStore(context).load()
        val loadedAutomatic = WebDavAutoBackup.load(context)

        assertEquals("https://dav.example.com/dav/", loadedSettings.baseUrl)
        assertEquals("legacy-user", loadedSettings.username)
        assertEquals("/ShirohaQuiz/Backups/", loadedSettings.remoteDirectory)
        assertTrue(loadedSettings.rememberPassword)
        assertEquals(WebDavAutoBackupSettings(7, false, true, 20, true), loadedAutomatic)
    }

    @Test fun periodicBackupUsesOneJobAndCanBeDisabled() {
        val context = RuntimeEnvironment.getApplication()
        if (runCatching { androidx.work.WorkManager.getInstance(context) }.isFailure) {
            androidx.work.WorkManager.initialize(context, androidx.work.Configuration.Builder().build())
        }
        val workManager = androidx.work.WorkManager.getInstance(context)
        val settings = WebDavAutoBackupSettings(intervalDays = 1)
        WebDavAutoBackup.schedule(context, settings)
        val first = workManager.getWorkInfosForUniqueWork("shiti_webdav_auto_backup").get(10, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals(1, first.size)
        WebDavAutoBackup.schedule(context, settings)
        val updated = workManager.getWorkInfosForUniqueWork("shiti_webdav_auto_backup").get(10, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals(1, updated.size)
        assertEquals(first.single().id, updated.single().id)
        WebDavAutoBackup.schedule(context, settings.copy(intervalDays = 0))
        val cancelled = workManager.getWorkInfosForUniqueWork("shiti_webdav_auto_backup").get(10, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals(androidx.work.WorkInfo.State.CANCELLED, cancelled.single().state)
    }

    private suspend fun awaitTerminal(manager: WebDavBackupManager) {
        val id = manager.task.value!!.id
        withTimeout(10_000) {
            val terminal = manager.task.first { it?.id == id && it.stage !in setOf(WebDavTaskStage.RUNNING, WebDavTaskStage.CANCELLING) }
            assertEquals(terminal?.message, WebDavTaskStage.SUCCEEDED, terminal?.stage)
        }
    }

    private suspend fun withManager(
        preview: WebDavBackupPreview = WebDavBackupPreview(1, 1),
        dav: WebDavClientTest.FakeDav = WebDavClientTest.FakeDav(),
        snapshot: (() -> BackupExportSnapshot)? = null,
        test: suspend (WebDavBackupManager, IntArray) -> Unit
    ) {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val context = RuntimeEnvironment.getApplication()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val counters = intArrayOf(0)
        val store = WebDavSettingsStore(context)
        val manager = WebDavBackupManager.createForTesting(context,
            WebDavBackupHooks(previewBackupBytes = { preview }, replaceContentFromBackupBytes = { counters[0]++; "已覆盖恢复" },
                exportFullBackupZip = if (snapshot == null) ({ "native-backup-fixture".toByteArray() }) else null, exportFullBackupSnapshot = snapshot,
                importCopyFromBackupBytes = { _, _ -> counters[0]++; "已导入" }),
            store, clientFactory = { settings, credentials -> WebDavClient(settings.baseUrl, settings.remoteDirectory,
                credentials, callFactory = dav, xmlParserFactory = { org.kxml2.io.KXmlParser() }) }, scope = scope)
        try {
            manager.saveSettings(WebDavSettings("https://dav.example.com/dav/", "user"), "password")
            withTimeout(20_000) { test(manager, counters) }
        } finally { manager.cancelCurrentTask(); scope.cancel(); Dispatchers.resetMain() }
    }
}
