package com.shiti.quiz.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Looper
import com.shiti.quiz.state.QuizRepository
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class BackupExportOffMainThreadRegressionTest {
    @Test
    fun backupEncodingAndCacheWriteRunOffTheMainThread() = runBlocking {
        withDocumentPickerRuntime { runtime ->
            runtime.importFixtureBank("后台导出")
            val encodeOnMain = AtomicReference<Boolean?>(null)
            val cacheWriteOnMain = AtomicReference<Boolean?>(null)
            runtime.openScreen(exportTestHooks = BackupExportTestHooks(
                beforeEncode = { encodeOnMain.set(Looper.myLooper() == Looper.getMainLooper()) },
                beforeCacheWrite = { _, _ -> cacheWriteOnMain.set(Looper.myLooper() == Looper.getMainLooper()) }
            ))

            runtime.click("导出全部")
            runtime.awaitPicker()

            assertTrue("ZIP encoding hook must execute", encodeOnMain.get() != null)
            assertTrue("cache staging hook must execute", cacheWriteOnMain.get() != null)
            assertFalse("ZIP encoding must not run on the Android main thread", checkNotNull(encodeOnMain.get()))
            assertFalse("staging backup bytes in cache must not run on the Android main thread", checkNotNull(cacheWriteOnMain.get()))
        }
    }

    @Test
    fun backupSnapshotDoesNotIncludeChangesMadeDuringBackgroundEncoding() = runBlocking {
        withDocumentPickerRuntime { runtime ->
            runtime.importFixtureBank("快照题库")
            val encoderStarted = CountDownLatch(1)
            val releaseEncoder = CountDownLatch(1)
            runtime.openScreen(exportTestHooks = BackupExportTestHooks(
                beforeEncode = {
                    encoderStarted.countDown()
                    check(releaseEncoder.await(5, TimeUnit.SECONDS)) { "test must release the backup encoder" }
                }
            ))

            runtime.click("导出全部")
            runtime.awaitUi("backup encoder must start on the worker") { encoderStarted.count == 0L }
            try {
                runtime.runOnMain { runtime.importFixtureBank("编码期间新增") }
            } finally {
                releaseEncoder.countDown()
            }

            val picker = runtime.awaitPicker()
            val destination = android.net.Uri.parse("content://backup-export-snapshot/backup.zip")
            val output = ByteArrayOutputStream()
            runtime.registerOutputStream(destination, output)
            runtime.deliverPickerResult(picker, destination)
            runtime.awaitUi("快照备份写入后必须显示成功") {
                runtime.renderedTexts().any { it.contains("已导出 ZIP 备份") }
            }

            assertEquals("export must contain the single bank state captured before the UI edit", 1,
                QuizRepository.previewBackupBytes(output.toByteArray()).questionCount)
        }
    }

    @Test
    fun rapidSecondClickDoesNotStartAnotherExportAndCancelDeletesStagedFile() = runBlocking {
        withDocumentPickerRuntime { runtime ->
            runtime.importFixtureBank("单任务题库")
            val encoderStarted = CountDownLatch(1)
            val duplicateEncoderStarted = CountDownLatch(1)
            val releaseEncoder = CountDownLatch(1)
            val encoderCalls = AtomicInteger(0)
            val stagedFile = AtomicReference<File?>(null)
            runtime.openScreen(exportTestHooks = BackupExportTestHooks(
                beforeEncode = {
                    if (encoderCalls.incrementAndGet() == 1) encoderStarted.countDown()
                    else duplicateEncoderStarted.countDown()
                    check(releaseEncoder.await(5, TimeUnit.SECONDS)) { "test must release each backup encoder" }
                },
                beforeCacheWrite = { file, _ -> stagedFile.set(file) }
            ))

            runtime.click("导出全部")
            runtime.awaitUi("first backup encoder must start") { encoderStarted.count == 0L }
            try {
                runtime.click("导出全部")
                val quietStartedAt = System.nanoTime()
                runtime.awaitUi("main loop must continue processing while encoding is blocked") {
                    System.nanoTime() - quietStartedAt >= TimeUnit.MILLISECONDS.toNanos(500)
                }
                assertFalse("second click must not reach the encoder", duplicateEncoderStarted.count == 0L)
                runtime.click("云端备份")
                assertEquals("UI actions must remain responsive during encoding", 1, runtime.activity.cloudBackupClicks)
            } finally {
                releaseEncoder.countDown()
            }

            val picker = runtime.awaitPicker()
            runtime.deliverPickerResult(picker, null)
            val staged = checkNotNull(stagedFile.get())
            runtime.awaitUi("取消导出必须删除待写ZIP并发布完成状态") {
                !staged.exists() && runtime.renderedTexts().contains("已取消导出。")
            }
            assertEquals(1, encoderCalls.get())
            assertEquals(1, runtime.launchAttempts.size)

            // Cancellation releases the single-flight reservation so the user can retry.
            runtime.click("导出全部")
            val retry = runtime.awaitPicker()
            assertEquals(2, runtime.launchAttempts.size)
            val retryStaged = checkNotNull(stagedFile.get())
            assertFalse("each export must own a distinct cache file", retryStaged == staged)
            runtime.deliverPickerResult(retry, null)
            runtime.awaitUi("第二次取消也必须删除本次待写ZIP并发布完成状态") {
                !retryStaged.exists() && runtime.renderedTexts().contains("已取消导出。")
            }
        }
    }

    @Test
    fun providerCopyRunsOffTheMainThread() = runBlocking {
        withDocumentPickerRuntime { runtime ->
            runtime.importFixtureBank("后台写入")
            val providerWriteOnMain = AtomicReference<Boolean?>(null)
            runtime.openScreen(exportTestHooks = BackupExportTestHooks(
                beforeProviderWrite = { _, _, _ -> providerWriteOnMain.set(Looper.myLooper() == Looper.getMainLooper()) }
            ))
            runtime.click("导出全部")
            val picker = runtime.awaitPicker()
            val destination = android.net.Uri.parse("content://backup-export-off-main/backup.zip")
            val output = ByteArrayOutputStream()
            runtime.registerOutputStream(destination, output)
            runtime.deliverPickerResult(picker, destination)
            runtime.awaitUi("provider copy must finish and report success") {
                runtime.renderedTexts().any { it.contains("已导出 ZIP 备份") }
            }

            assertTrue("provider write hook must execute", providerWriteOnMain.get() != null)
            assertFalse("copying backup bytes to the selected document must not run on the Android main thread", checkNotNull(providerWriteOnMain.get()))
            assertEquals(1, QuizRepository.previewBackupBytes(output.toByteArray()).questionCount)
        }
    }

    @Test
    fun pickerFailureDoesNotReleaseReservationUntilOldCacheCleanupFinishes() = runBlocking {
        withDocumentPickerRuntime { runtime ->
            runtime.importFixtureBank("选择器失败重试")
            val cleanupStarted = CountDownLatch(1)
            val releaseCleanup = CountDownLatch(1)
            val encoderCalls = AtomicInteger(0)
            val stagedFiles = java.util.concurrent.CopyOnWriteArrayList<File>()
            runtime.openScreen(
                failedAction = Intent.ACTION_CREATE_DOCUMENT,
                failure = ActivityNotFoundException("synthetic missing picker"),
                exportTestHooks = BackupExportTestHooks(
                    beforeEncode = { encoderCalls.incrementAndGet() },
                    beforeCacheWrite = { file, _ -> stagedFiles += file },
                    beforePickerFailureCleanup = {
                        cleanupStarted.countDown()
                        check(releaseCleanup.await(5, TimeUnit.SECONDS)) { "test must finish the old cleanup" }
                    }
                )
            )

            runtime.click("导出全部")
            runtime.awaitUi("failed picker cleanup must begin before any retry is accepted") { cleanupStarted.count == 0L }
            runtime.click("导出全部")
            val quietStartedAt = System.nanoTime()
            runtime.awaitUi("retry must remain blocked until failed export cleanup is complete") {
                System.nanoTime() - quietStartedAt >= TimeUnit.MILLISECONDS.toNanos(500)
            }
            assertEquals("the second tap cannot start encoding while old cleanup is in flight", 1, encoderCalls.get())

            releaseCleanup.countDown()
            runtime.awaitUi("failed export must publish retryable feedback after cache cleanup") {
                runtime.renderedTexts().any { it.contains("无法打开系统文件选择器") }
            }
            assertTrue("failed picker cache file must be deleted before retry becomes available",
                stagedFiles.single().let { !it.exists() })

            runtime.activity.launchFailure = null
            runtime.click("导出全部")
            val retry = runtime.awaitPicker()
            assertEquals(2, encoderCalls.get())
            assertEquals(2, runtime.launchAttempts.size)
            runtime.deliverPickerResult(retry, null)
            runtime.awaitUi("cancelled retry must clean its staged file") { stagedFiles.last().let { !it.exists() } }
        }
    }

    @Test
    fun pickerFailureCleanupCompletesAcrossConfigurationRecreation() = runBlocking {
        withDocumentPickerRuntime { runtime ->
            runtime.importFixtureBank("选择器失败清理中旋转")
            val cleanupStarted = CountDownLatch(1)
            val releaseCleanup = CountDownLatch(1)
            runtime.openScreen(
                failedAction = Intent.ACTION_CREATE_DOCUMENT,
                failure = ActivityNotFoundException("synthetic missing picker"),
                exportTestHooks = BackupExportTestHooks(
                    beforePickerFailureCleanup = {
                        cleanupStarted.countDown()
                        check(releaseCleanup.await(5, TimeUnit.SECONDS)) { "test must release failed picker cleanup" }
                    }
                )
            )
            runtime.click("导出全部")
            runtime.awaitUi("failed picker cleanup must start before recreation") { cleanupStarted.count == 0L }
            try {
                runtime.recreateScreen()
            } finally {
                releaseCleanup.countDown()
            }
            runtime.awaitUi("failed picker cleanup must publish a terminal result after recreation") {
                runtime.renderedTexts().any { it.startsWith("导出失败：") }
            }
            assertEquals("recreation must not launch the already consumed picker request", 0, runtime.launchAttempts.size)
            runtime.click("导出全部")
            val retry = runtime.awaitPicker()
            runtime.deliverPickerResult(retry, null)
            runtime.awaitUi("retry must complete after failed picker cleanup and recreation") {
                runtime.renderedTexts().contains("已取消导出。")
            }
        }
    }

    @Test
    fun providerCopyCompletesAcrossConfigurationRecreation() = runBlocking {
        withDocumentPickerRuntime { runtime ->
            runtime.importFixtureBank("复制中旋转屏幕")
            val copyStarted = CountDownLatch(1)
            val releaseCopy = CountDownLatch(1)
            val providerContextWasApplication = AtomicReference<Boolean?>(null)
            runtime.openScreen(exportTestHooks = BackupExportTestHooks(
                beforeProviderWrite = { context, _, _ ->
                    providerContextWasApplication.set(context === context.applicationContext)
                    copyStarted.countDown()
                    check(releaseCopy.await(5, TimeUnit.SECONDS)) { "test must release provider copy" }
                }
            ))
            runtime.click("导出全部")
            val picker = runtime.awaitPicker()
            val destination = Uri.parse("content://backup-export-recreation/backup.zip")
            val output = ByteArrayOutputStream()
            runtime.registerOutputStream(destination, output)
            runtime.deliverPickerResult(picker, destination)
            runtime.awaitUi("provider copy must enter its worker before rotation") { copyStarted.count == 0L }

            runtime.recreateScreen()
            releaseCopy.countDown()
            runtime.awaitUi("Activity-scoped export task must publish completion to recreated screen") {
                runtime.renderedTexts().any { it.contains("已导出 ZIP 备份") }
            }

            assertEquals(true, providerContextWasApplication.get())
            assertEquals(1, QuizRepository.previewBackupBytes(output.toByteArray()).questionCount)
            assertTrue("recreated screen must still be usable", runtime.renderedTexts().contains("导出全部"))
        }
    }

    @Test
    fun clearingDataDuringEncodingDefersImageDeletionAndKeepsImageInBackup() = runBlocking {
        withDocumentPickerRuntime { runtime ->
            val imageBytes = ByteArray(16_384) { ((it * 31) % 251).toByte() }
            val imageFile = runtime.importFixtureBankWithImage("编码中清库", imageBytes)
            val encoderStarted = CountDownLatch(1)
            val releaseEncoder = CountDownLatch(1)
            runtime.openScreen(exportTestHooks = BackupExportTestHooks(
                beforeEncode = {
                    encoderStarted.countDown()
                    check(releaseEncoder.await(5, TimeUnit.SECONDS)) { "test must release the asset encoder" }
                }
            ))

            runtime.click("导出全部")
            runtime.awaitUi("image backup encoder must start") { encoderStarted.count == 0L }
            runtime.runOnMain {
                val result = QuizRepository.clearAllLocalData(runtime.context)
                assertTrue("clear operation should succeed while leased image deletion is deferred", result.contains("已清除本地全部数据"))
            }
            assertTrue("image referenced by an active frozen backup must remain available", imageFile.isFile)
            releaseEncoder.countDown()

            val picker = runtime.awaitPicker()
            assertFalse("image can be reclaimed after bytes have been encoded", imageFile.exists())
            val destination = Uri.parse("content://backup-export-image-lease/backup.zip")
            val output = ByteArrayOutputStream()
            runtime.registerOutputStream(destination, output)
            runtime.deliverPickerResult(picker, destination)
            runtime.awaitUi("backup with image asset must be written successfully") {
                runtime.renderedTexts().any { it.contains("已导出 ZIP 备份") }
            }

            val exportedImage = ZipInputStream(ByteArrayInputStream(output.toByteArray())).use { zip ->
                var found: ByteArray? = null
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.name.startsWith("assets/")) found = zip.readBytes()
                }
                found
            }
            assertTrue("full backup must contain the frozen question image after source cleanup", exportedImage != null)
            assertTrue("the archived image bytes must match the captured source image", imageBytes.contentEquals(exportedImage))
            assertEquals(1, QuizRepository.previewBackupBytes(output.toByteArray()).questionCount)
        }
    }
}
