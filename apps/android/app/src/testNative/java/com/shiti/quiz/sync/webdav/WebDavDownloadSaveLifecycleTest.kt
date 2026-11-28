package com.shiti.quiz.sync.webdav

import android.app.Application
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class WebDavDownloadSaveLifecycleTest {
    @Test fun aConsumedDownloadRemainsProtectedWhileTheDocumentPickerIsOpen() = runBlocking {
        withDownloadSaveRuntime { runtime ->
            val source = runtime.download()
            assertTrue(runtime.manager.consumeDownloadedFile(source))
            assertNull(runtime.manager.downloadedFile.value)

            assertTrue(runtime.manager.cleanTemporaryCache())
            awaitSuccess(runtime.manager)

            assertTrue("等待保存位置时，缓存清理不得删除已交接的源文件", source.isFile)
            assertArrayEquals(DOWNLOAD_SAVE_BYTES, source.readBytes())
            assertFalse(runtime.manager.consumeDownloadedFile(source))
        }
    }

    @Test fun anOutstandingSaveCannotBeReplacedByAnotherDownloadedFile() = runBlocking {
        withDownloadSaveRuntime { runtime ->
            val first = runtime.download()
            assertTrue(runtime.manager.consumeDownloadedFile(first))
            val second = runtime.download()

            assertFalse("前一份文件仍待保存，不能再次交接并覆盖其所有权", runtime.manager.consumeDownloadedFile(second))
            assertEquals(second, runtime.manager.downloadedFile.value)
            assertTrue(first.isFile)
        }
    }

    @Test fun pendingSaveOwnershipSurvivesManagerRecreation() = runBlocking {
        withDownloadSaveRuntime { runtime ->
            val source = runtime.download()
            assertTrue(runtime.manager.consumeDownloadedFile(source))
            runtime.recreateManager()

            assertEquals(source.absolutePath, runtime.manager.pendingPath())
            assertTrue(runtime.manager.cleanTemporaryCache())
            awaitSuccess(runtime.manager)
            assertTrue("新管理器必须从持久化记录恢复待保存源的保护", source.isFile)
            assertArrayEquals(DOWNLOAD_SAVE_BYTES, source.readBytes())
        }
    }

    @Test fun savingAfterRecreationCopiesTheOwnedSourceAndReleasesItOnce() = runBlocking {
        withDownloadSaveRuntime { runtime ->
            val source = runtime.download()
            assertTrue(runtime.manager.consumeDownloadedFile(source))
            runtime.recreateManager()
            val destination = Uri.parse("content://shiti-save/recreated-success")
            val output = ByteArrayOutputStream()
            runtime.registerOutputStream(destination, output)

            assertTrue(runtime.manager.save(source.absolutePath, destination))
            assertTrue(awaitSaveResult(runtime.manager).startsWith("已保存"))
            assertArrayEquals(DOWNLOAD_SAVE_BYTES, output.toByteArray())
            assertNull(runtime.manager.pendingPath())
            assertFalse(source.exists())
            assertFalse(runtime.manager.save(source.absolutePath, destination))
            runtime.recreateManager()
            assertNull(runtime.manager.pendingPath())
        }
    }

    @Test fun failedDestinationKeepsTheSourceProtectedAndCanBeRetried() = runBlocking {
        withDownloadSaveRuntime { runtime ->
            val source = runtime.download()
            assertTrue(runtime.manager.consumeDownloadedFile(source))
            val failingDestination = Uri.parse("content://shiti-save/failure")
            runtime.registerOutputStream(failingDestination, failingOutput())

            assertTrue(runtime.manager.save(source.absolutePath, failingDestination))
            assertTrue(awaitSaveResult(runtime.manager).startsWith("保存失败"))
            assertEquals(source.absolutePath, runtime.manager.pendingPath())
            assertTrue(runtime.manager.cleanTemporaryCache())
            awaitSuccess(runtime.manager)
            assertArrayEquals(DOWNLOAD_SAVE_BYTES, source.readBytes())

            val requestsBeforeRetry = runtime.requestCount
            val retryDestination = Uri.parse("content://shiti-save/retry-success")
            val output = ByteArrayOutputStream()
            runtime.registerOutputStream(retryDestination, output)
            assertTrue(runtime.manager.save(source.absolutePath, retryDestination))
            assertTrue(awaitSaveResult(runtime.manager).startsWith("已保存"))
            assertArrayEquals(DOWNLOAD_SAVE_BYTES, output.toByteArray())
            assertEquals("重试必须使用保留的本地源，不得重新下载", requestsBeforeRetry, runtime.requestCount)
            assertNull(runtime.manager.pendingPath())
            assertFalse(source.exists())
        }
    }

    @Test fun interruptedCopyStateIsRecoveredForRetryWithoutDeletingSource() = runBlocking {
        withDownloadSaveRuntime { runtime ->
            val source = runtime.download()
            assertTrue(runtime.manager.consumeDownloadedFile(source))
            // A killed process cannot run coroutine finally; recreate its durable in-copy state.
            runtime.markPersistedCopyInterrupted(source)
            runtime.recreateManager()

            assertEquals(source.absolutePath, runtime.manager.pendingPath())
            assertTrue("恢复的提示必须说明上次保存中断", awaitSaveResult(runtime.manager).contains("中断"))
            assertTrue(runtime.manager.cleanTemporaryCache())
            awaitSuccess(runtime.manager)
            assertTrue(source.isFile)
            val destination = Uri.parse("content://shiti-save/process-retry")
            val output = ByteArrayOutputStream()
            runtime.registerOutputStream(destination, output)
            assertTrue(runtime.manager.save(source.absolutePath, destination))
            assertTrue(awaitSaveResult(runtime.manager).startsWith("已保存"))
            assertArrayEquals(DOWNLOAD_SAVE_BYTES, output.toByteArray())
            assertFalse(source.exists())
            runtime.recreateManager()
            assertNull(runtime.manager.pendingPath())
        }
    }

    @Test fun failedCopyCanBeRetriedAfterManagerRecreation() = runBlocking {
        withDownloadSaveRuntime { runtime ->
            val source = runtime.download()
            assertTrue(runtime.manager.consumeDownloadedFile(source))
            val firstDestination = Uri.parse("content://shiti-save/fail-before-restart")
            runtime.registerOutputStream(firstDestination, failingOutput())
            assertTrue(runtime.manager.save(source.absolutePath, firstDestination))
            assertTrue(awaitSaveResult(runtime.manager).startsWith("保存失败"))
            runtime.recreateManager()

            assertEquals(source.absolutePath, runtime.manager.pendingPath())
            val destination = Uri.parse("content://shiti-save/retry-after-restart")
            val output = ByteArrayOutputStream()
            runtime.registerOutputStream(destination, output)
            assertTrue(runtime.manager.save(source.absolutePath, destination))
            assertTrue(awaitSaveResult(runtime.manager).startsWith("已保存"))
            assertArrayEquals(DOWNLOAD_SAVE_BYTES, output.toByteArray())
            assertFalse(source.exists())
        }
    }

    @Test fun expiredPendingSaveIsProtectedDuringOpportunisticCacheCleanup() = runBlocking {
        withDownloadSaveRuntime { runtime ->
            val source = runtime.download()
            assertTrue(runtime.manager.consumeDownloadedFile(source))
            assertTrue(source.setLastModified(runtime.now - (2L * 24 * 60 * 60 * 1000)))
            val abandoned = File(source.parentFile, "webdav-abandoned.zip").apply {
                writeText("abandoned")
                assertTrue(setLastModified(runtime.now - (2L * 24 * 60 * 60 * 1000)))
            }
            assertTrue(runtime.manager.refreshBackups())
            awaitSuccess(runtime.manager)

            assertTrue("自动清理过期缓存也必须保护待保存源", source.isFile)
            assertArrayEquals(DOWNLOAD_SAVE_BYTES, source.readBytes())
            assertFalse("同目录真正过期且无所有者的缓存仍应清理", abandoned.exists())
        }
    }

}
