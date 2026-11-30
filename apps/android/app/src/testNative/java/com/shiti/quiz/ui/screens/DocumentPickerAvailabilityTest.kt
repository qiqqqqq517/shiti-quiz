package com.shiti.quiz.ui.screens

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.viewModelScope
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import com.shiti.quiz.state.QuizRepository

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class DocumentPickerAvailabilityTest {
    @Test fun missingOpenDocumentShowsFeedbackAndLeavesTheRealPageUsable() = runBlocking {
        withDocumentPickerRuntime { runtime ->
            runtime.openScreen(Intent.ACTION_OPEN_DOCUMENT,
                ActivityNotFoundException("No activity found for OPEN_DOCUMENT"))
            val before = QuizRepository.banks.toList()

            // Invoke the actual DataActionTile semantics, not a replacement callback or helper.
            runtime.click("导入题库")

            assertEquals(Intent.ACTION_OPEN_DOCUMENT, runtime.launchAttempts.single().intent.action)
            runtime.awaitFailureFeedback()
            assertEquals(before, QuizRepository.banks.toList())
            assertFalse(runtime.activity.isFinishing)
            runtime.click("云端备份")
            assertEquals(1, runtime.activity.cloudBackupClicks)
            runtime.click("返回设置")
            assertEquals(1, runtime.activity.backClicks)
        }
    }

    @Test fun deniedOpenDocumentShowsFeedbackAndLeavesTheRealPageUsable() = runBlocking {
        withDocumentPickerRuntime { runtime ->
            runtime.openScreen(Intent.ACTION_OPEN_DOCUMENT, SecurityException("Document picker denied"))

            runtime.click("导入题库")

            assertEquals(Intent.ACTION_OPEN_DOCUMENT, runtime.launchAttempts.single().intent.action)
            runtime.awaitFailureFeedback("无法打开系统文件选择器，请检查系统文件应用的权限后重试。")
            assertFalse(runtime.activity.isFinishing)
            runtime.click("返回设置")
            assertEquals(1, runtime.activity.backClicks)
        }
    }

    @Test fun missingCreateDocumentAllowsRetryAndExportsTheNewBackup() = runBlocking {
        withDocumentPickerRuntime { runtime ->
            runtime.importFixtureBank("首次导出题库")
            runtime.openScreen(Intent.ACTION_CREATE_DOCUMENT,
                ActivityNotFoundException("No activity found for CREATE_DOCUMENT"))

            runtime.click("导出全部")
            runtime.awaitUi("首次异步导出必须尝试打开系统文档选择器") {
                runtime.launchAttempts.size == 1
            }

            assertEquals(Intent.ACTION_CREATE_DOCUMENT, runtime.launchAttempts.single().intent.action)
            runtime.awaitFailureFeedback()
            runtime.awaitUi("失败缓存清理完成后必须显示可重试的最终结果") {
                runtime.renderedTexts().any { it.startsWith("导出失败：") }
            }
            assertFalse(runtime.activity.isFinishing)

            // A retry must remain usable and encode the current data, not retain stale export bytes.
            runtime.activity.launchFailure = null
            runtime.importFixtureBank("失败后新题库")
            runtime.click("导出全部")
            val picker = runtime.awaitPicker()
            assertEquals(2, runtime.launchAttempts.size)
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, picker.intent.action)
            assertEquals("application/zip", picker.intent.type)
            assertEquals(ActivityResultContracts.CreateDocument("application/zip")
                .createIntent(runtime.context, picker.intent.getStringExtra(Intent.EXTRA_TITLE).orEmpty()).categories, picker.intent.categories)
            val fileName = picker.intent.getStringExtra(Intent.EXTRA_TITLE).orEmpty()
            assertTrue(fileName.startsWith("shiti_full_backup_"))
            assertTrue(fileName.endsWith(".zip"))

            val destination = Uri.parse("content://shiti-picker-regression/backup.zip")
            val output = ByteArrayOutputStream()
            runtime.registerOutputStream(destination, output)
            runtime.deliverPickerResult(picker, destination)
            runtime.awaitUi("重试导出必须经过真实注册的回调保存 ZIP") {
                runtime.renderedTexts().any { it.startsWith("已导出 ZIP 备份") }
            }
            assertEquals(2, QuizRepository.previewBackupBytes(output.toByteArray()).questionCount)
            runtime.click("返回设置")
            assertEquals(1, runtime.activity.backClicks)
        }
    }

    @Test fun unexpectedCreateDocumentFailureReleasesTheExportReservationForRetry() = runBlocking {
        withDocumentPickerRuntime { runtime ->
            runtime.importFixtureBank("意外异常题库")
            runtime.openScreen(Intent.ACTION_CREATE_DOCUMENT, IllegalStateException("synthetic picker failure"))

            runtime.click("导出全部")
            runtime.awaitUi("unexpected picker error must be reported without crashing the screen") {
                runtime.renderedTexts().any { it.contains("无法创建备份") }
            }
            assertEquals("unexpected failure must not strand its pending cache token", 1, runtime.launchAttempts.size)

            runtime.activity.launchFailure = null
            runtime.click("导出全部")
            val picker = runtime.awaitPicker()
            assertEquals(2, runtime.launchAttempts.size)
            val destination = Uri.parse("content://shiti-picker-unexpected-failure/retry.zip")
            val output = ByteArrayOutputStream()
            runtime.registerOutputStream(destination, output)
            runtime.deliverPickerResult(picker, destination)
            runtime.awaitUi("retry after an unexpected launcher exception must export a valid backup") {
                runtime.renderedTexts().any { it.contains("已导出 ZIP 备份") }
            }
            assertEquals(1, QuizRepository.previewBackupBytes(output.toByteArray()).questionCount)
        }
    }

    @Test fun availableOpenDocumentUsesTheRealContractAndAcceptsCancellation() = runBlocking {
        withDocumentPickerRuntime { runtime ->
            runtime.openScreen()
            val before = QuizRepository.banks.toList()

            runtime.click("导入题库")

            val picker = runtime.awaitPicker()
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.intent.action)
            assertEquals("*/*", picker.intent.type)
            assertEquals(ActivityResultContracts.OpenDocument()
                .createIntent(runtime.context, arrayOf("application/zip", "application/json", "text/*", "*/*")).categories, picker.intent.categories)
            assertArrayEquals(arrayOf("application/zip", "application/json", "text/*", "*/*"),
                picker.intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES))
            runtime.deliverPickerResult(picker, null)
            runtime.awaitUi("取消选择后仍必须显示真实数据管理页面") {
                runtime.renderedTexts().contains("导入题库")
            }
            assertEquals(before, QuizRepository.banks.toList())
            assertFalse(runtime.renderedTexts().contains("正在导入备份"))

            // The launcher remains registered after cancellation and can be opened again.
            runtime.click("导入题库")
            val retry = runtime.awaitPicker()
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, retry.intent.action)
            assertEquals(2, runtime.launchAttempts.size)
            runtime.deliverPickerResult(retry, null)
            runtime.click("返回设置")
            assertEquals(1, runtime.activity.backClicks)
        }
    }

    @Test fun cancelledBackupImportPublishesTerminalStateAndClearsBusyFlag() = runBlocking {
        withDocumentPickerRuntime { runtime ->
            runtime.importFixtureBank("取消导入终态")
            val snapshot = QuizRepository.snapshotFullBackupExport()
            val backupBytes = try {
                QuizRepository.encodeBackupExport(snapshot)
            } finally {
                snapshot.assetLease.close()
            }
            runtime.openScreen()
            runtime.click("导入题库")
            val picker = runtime.awaitPicker()
            val gate = BackupImportGate()
            val uri = runtime.registerBackupFixture("cancelled-backup.zip", backupBytes, gate)
            runtime.deliverPickerResult(picker, uri)
            try {
                runtime.awaitUi("备份读取必须进入可控的ContentResolver流后才能取消") {
                    gate.entered.count == 0L && runtime.backupExportViewModel.importingBackup
                }
                runtime.backupExportViewModel.viewModelScope.coroutineContext.cancelChildren()
            } finally {
                gate.release.countDown()
            }
            runtime.awaitUi("取消后的终态必须清除进行状态并显示取消反馈") {
                !runtime.backupExportViewModel.importingBackup &&
                    runtime.backupExportViewModel.statusMessage == "导入已取消。" &&
                    runtime.renderedTexts().any { it.contains("导入已取消") }
            }
            assertTrue(runtime.renderedTexts().any { it.contains("导入已取消") })
            assertFalse(runtime.backupExportViewModel.importingBackup)
        }
    }

    @Test fun backupImportPreferencesAndInFlightResultSurviveActivityRecreation() = runBlocking {
        withDocumentPickerRuntime { runtime ->
            runtime.importFixtureBank("重建恢复偏好")
            QuizRepository.setDarkThemeEnabled(runtime.context, true)
            val snapshot = QuizRepository.snapshotFullBackupExport()
            val backupBytes = try {
                QuizRepository.encodeBackupExport(snapshot)
            } finally {
                snapshot.assetLease.close()
            }
            QuizRepository.setDarkThemeEnabled(runtime.context, false)

            runtime.openScreen()
            runtime.setRestorePreferencesCheckbox(true)
            runtime.click("导入题库")
            val picker = runtime.awaitPicker()
            runtime.recreateScreen()

            val gate = BackupImportGate()
            val uri = runtime.registerBackupFixture("recreation-backup.zip", backupBytes, gate)
            runtime.deliverPickerResult(picker, uri)
            runtime.awaitUi("备份读取必须进入可控的真实ContentResolver流") {
                gate.entered.count == 0L && runtime.backupExportViewModel.importingBackup
            }

            runtime.recreateScreen()
            gate.release.countDown()
            runtime.awaitUi("导入应在Activity重建后完成并发布最终状态") {
                !runtime.backupExportViewModel.importingBackup &&
                    runtime.backupExportViewModel.statusMessage?.contains("已导入") == true
            }

            assertTrue("重建后仍应应用备份中的外观偏好", QuizRepository.darkThemeEnabled)
            runtime.awaitUi("最终导入反馈必须传播到重建后的Compose页面") {
                runtime.renderedTexts().any { it.contains("已导入") }
            }
            assertTrue(runtime.renderedTexts().any { it.contains("已导入") })
            assertFalse(runtime.renderedTexts().contains("正在导入备份"))
        }
    }
}
