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
