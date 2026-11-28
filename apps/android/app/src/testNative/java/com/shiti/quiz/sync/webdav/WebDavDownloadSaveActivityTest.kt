package com.shiti.quiz.sync.webdav

import android.app.Application
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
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
class WebDavDownloadSaveActivityTest {
    @Test fun pickerCancellationWithoutRecreationReleasesTheSource() = runBlocking {
        withDownloadSaveRuntime { runtime ->
            val source = runtime.download()
            val screen = runtime.openScreen()
            val picker = runtime.awaitPicker(screen)

            runtime.deliverPickerResult(screen, picker, null)

            runtime.awaitUi("选择器明确取消后必须删除源文件") { !source.exists() }
            assertNull(runtime.manager.downloadedFile.value)
        }
    }

    @Test fun pickerResultAfterActivityRecreationSavesTheVerifiedBytes() = runBlocking {
        withDownloadSaveRuntime { runtime ->
            val source = runtime.download()
            val screen = runtime.openScreen()
            val picker = runtime.awaitPicker(screen)
            val previousActivity = screen.get()
            runtime.recreateScreen(screen)
            assertNotSame(previousActivity, screen.get())
            assertTrue(previousActivity.isDestroyed)
            assertTrue(source.isFile)

            val destination = Uri.parse("content://shiti-save/activity-recreated")
            val output = ByteArrayOutputStream()
            runtime.registerOutputStream(destination, output)
            runtime.deliverPickerResult(screen, picker, destination)

            runtime.awaitUi("Activity 重建后返回的选择器结果必须完成复制并释放源") {
                output.size() == DOWNLOAD_SAVE_BYTES.size && !source.exists()
            }
            assertArrayEquals(DOWNLOAD_SAVE_BYTES, output.toByteArray())
            assertNull(runtime.manager.pendingPath())
        }
    }

    @Test fun pickerCancellationAfterActivityRecreationReleasesTheOwnedSourceExactlyOnce() = runBlocking {
        withDownloadSaveRuntime { runtime ->
            val source = runtime.download()
            val screen = runtime.openScreen()
            val picker = runtime.awaitPicker(screen)
            runtime.recreateScreen(screen)
            assertTrue("Activity 重建不等于用户取消保存", source.isFile)

            runtime.deliverPickerResult(screen, picker, null)

            runtime.awaitUi("Activity 重建后明确取消必须释放已交接的源") { !source.exists() }
            assertNull(runtime.manager.pendingPath())
            assertFalse(runtime.manager.save(source.absolutePath, null))
            runtime.recreateManager()
            assertNull(runtime.manager.pendingPath())
        }
    }

    @Test fun activityRecreationDuringCopyDoesNotCancelOrDeleteTheSource() = runBlocking {
        withDownloadSaveRuntime { runtime ->
            val source = runtime.download()
            val screen = runtime.openScreen()
            val picker = runtime.awaitPicker(screen)
            val destination = Uri.parse("content://shiti-save/slow-copy")
            val output = GatedOutputStream()
            runtime.registerOutputStream(destination, output)
            try {
                runtime.deliverPickerResult(screen, picker, destination)
                runtime.awaitUi("复制必须实际进入目标流") { output.entered.count == 0L }
                val previousActivity = screen.get()
                runtime.recreateScreen(screen)
                assertTrue(previousActivity.isDestroyed)
                assertTrue("复制仍在进行时，销毁旧 Activity 不得删除源", source.isFile)

                output.release.countDown()

                runtime.awaitUi("复制必须在应用 scope 完成，不能随旧 Activity 的组合 scope 取消") {
                    output.size() == DOWNLOAD_SAVE_BYTES.size && !source.exists()
                }
                assertArrayEquals(DOWNLOAD_SAVE_BYTES, output.toByteArray())
                assertNull(runtime.manager.pendingPath())
                assertTrue(awaitSaveResult(runtime.manager).startsWith("已保存"))
            } finally {
                output.release.countDown()
            }
        }
    }

    @Test fun savedPendingCardIsClearedAfterSuccessfulSaveAndProcessRestore() = runBlocking {
        assertSavedPendingCardIsClearedAfterProcessRestore(saveSuccessfully = true)
    }

    @Test fun savedPendingCardIsClearedAfterCancellationAndProcessRestore() = runBlocking {
        assertSavedPendingCardIsClearedAfterProcessRestore(saveSuccessfully = false)
    }

    private suspend fun assertSavedPendingCardIsClearedAfterProcessRestore(saveSuccessfully: Boolean) {
        withDownloadSaveRuntime { runtime ->
            val source = runtime.download()
            val screen = runtime.openScreen()
            runtime.awaitPicker(screen)
            runtime.awaitUi("保存前的真实页面必须显示待保存卡片") {
                runtime.renderedTexts(screen).contains("下载文件待保存")
            }
            val savedState = runtime.saveScreenState(screen)

            if (saveSuccessfully) {
                val destination = Uri.parse("content://shiti-save/stale-saved-state")
                val output = ByteArrayOutputStream()
                runtime.registerOutputStream(destination, output)
                assertTrue(runtime.manager.save(source.absolutePath, destination))
                assertTrue(awaitSaveResult(runtime.manager).startsWith("已保存"))
                assertArrayEquals(DOWNLOAD_SAVE_BYTES, output.toByteArray())
            } else {
                assertTrue(runtime.manager.save(source.absolutePath, null))
            }
            assertNull("应用 owner 已完成释放", runtime.manager.pendingPath())
            assertFalse(source.exists())
            // Do not pump UI frames: emulate death before the result effect consumes the release.
            assertTrue("旧 UI 尚未消费结果，savedState 中仍保留旧路径",
                runtime.renderedTexts(screen).contains("下载文件待保存"))
            runtime.destroyScreen(screen)
            runtime.recreateManager()
            assertNull(runtime.manager.pendingPath())
            assertNull("新进程不保留上次的内存结果", runtime.manager.downloadSaveResult.value)

            val restored = runtime.openScreen(savedState)
            runtime.awaitUi("持久 owner 已清除时，savedState 恢复不得遗留不可操作的待保存卡片") {
                !runtime.renderedTexts(restored).contains("下载文件待保存")
            }
            assertFalse(runtime.renderedTexts(restored).contains("继续保存"))
            assertFalse(runtime.renderedTexts(restored).contains("取消保存"))
        }
    }

    private class GatedOutputStream : ByteArrayOutputStream() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)

        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            entered.countDown()
            if (!release.await(10, TimeUnit.SECONDS)) throw IOException("测试未释放目标流")
            super.write(bytes, offset, length)
        }
    }

}
