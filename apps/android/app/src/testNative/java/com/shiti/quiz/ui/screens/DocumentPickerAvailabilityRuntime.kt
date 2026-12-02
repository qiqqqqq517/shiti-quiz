@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class, androidx.compose.ui.InternalComposeUiApi::class)

package com.shiti.quiz.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.state.QuizRepository
import java.io.File
import java.io.FileNotFoundException
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowToast

internal suspend fun withDocumentPickerRuntime(test: suspend (DocumentPickerAvailabilityRuntime) -> Unit) {
    val mainDispatcher = Handler(Looper.getMainLooper()).asCoroutineDispatcher("Document picker test Main")
    Dispatchers.setMain(mainDispatcher)
    val runtime = DocumentPickerAvailabilityRuntime()
    try {
        QuizRepository.resetForTesting()
        assertTrue(runtime.context.getSharedPreferences("shiti_quiz_native", Context.MODE_PRIVATE)
            .edit().clear().commit())
        QuizRepository.init(runtime.context)
        ShadowToast.reset()
        withTimeout(20_000) { test(runtime) }
    } finally {
        try {
            runtime.close()
        } finally {
            try {
                QuizRepository.resetForTesting()
            } finally {
                Dispatchers.resetMain()
            }
        }
    }
}

internal class DocumentPickerAvailabilityRuntime {
    val context: Context = RuntimeEnvironment.getApplication()
    private var screen: ActivityController<DocumentPickerAvailabilityTestActivity>? = null
    val activity: DocumentPickerAvailabilityTestActivity get() = checkNotNull(screen).get()
    val launchAttempts: List<DocumentPickerAttempt> get() = activity.launchAttempts
    val backupExportViewModel: BackupExportViewModel get() = androidx.lifecycle.ViewModelProvider(activity)[BackupExportViewModel::class.java]
    private var frameNanos = 0L
    private val fixtureFiles = mutableListOf<File>()
    private val authorityCounter = AtomicInteger()

    suspend fun openScreen(
        failedAction: String? = null,
        failure: RuntimeException? = null,
        exportTestHooks: BackupExportTestHooks? = null
    ) {
        check(screen == null)
        val controller = Robolectric.buildActivity(DocumentPickerAvailabilityTestActivity::class.java)
        screen = controller
        controller.get().failedAction = failedAction
        controller.get().launchFailure = failure
        controller.get().exportTestHooks = exportTestHooks
        controller.setup().visible()
        awaitUi("真实 DataManagementScreen 必须完成组合与布局") {
            activity.screenComposed && renderedTexts().contains("导入题库")
        }
    }

    fun importFixtureBank(name: String) {
        QuizRepository.importBank(context, name, listOf(Question(
            id = "picker-question-$name",
            type = QuestionType.SINGLE,
            question = "系统文档选择器回归题",
            options = listOf(Option("A", "甲"), Option("B", "乙")),
            answer = listOf("A")
        )))
    }

    fun importFixtureBankWithImage(name: String, bytes: ByteArray): java.io.File {
        val imageFile = java.io.File(context.filesDir, "question_assets/test-$name.png")
        check(imageFile.parentFile?.isDirectory == true || imageFile.parentFile?.mkdirs() == true)
        imageFile.writeBytes(bytes)
        QuizRepository.importBank(context, name, listOf(Question(
            id = "picker-image-question-$name",
            type = QuestionType.SINGLE,
            question = "系统文档选择器题图回归题",
            options = listOf(Option("A", "甲"), Option("B", "乙")),
            answer = listOf("A"),
            images = listOf(QuestionImage(localPath = imageFile.absolutePath, sourceName = imageFile.name, sizeBytes = bytes.size.toLong()))
        )))
        return imageFile
    }

    private fun semanticsNodes(): List<SemanticsNode> {
        val nodes = mutableListOf<SemanticsNode>()
        fun collect(node: SemanticsNode) {
            nodes += node
            node.children.forEach(::collect)
        }
        fun visit(view: View) {
            if (view is ViewRootForTest) collect(view.semanticsOwner.unmergedRootSemanticsNode)
            if (view is ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
        }
        visit(activity.window.decorView)
        return nodes
    }

    fun renderedTexts(): List<String> = semanticsNodes().flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
    }

    private fun clickAction(label: String): (() -> Boolean)? {
        for (textNode in semanticsNodes()) {
            if (textNode.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } != true) continue
            // DataActionTile puts OnClick on the Surface ancestor of its unmerged text node.
            var node: SemanticsNode? = textNode
            while (node != null) {
                val action = node.config.getOrNull(SemanticsActions.OnClick)?.action
                if (action != null) return action
                node = node.parent
            }
        }
        return null
    }

    suspend fun click(label: String) {
        awaitUi("真实页面必须存在可点击操作：$label") { clickAction(label) != null }
        val action = clickAction(label)
        assertNotNull(action)
        // Do not catch exceptions here: an unhandled launch must make the regression RED.
        assertTrue("语义点击必须由真实页面处理：$label", action!!.invoke())
    }

    suspend fun awaitFailureFeedback(expected: String = "无法打开系统文件选择器，请启用系统文件应用后重试。") {
        awaitUi("选择器启动失败后必须显示本次对应的完整提示") {
            val toast = ShadowToast.getTextOfLatestToast()?.toString().orEmpty()
            expected in renderedTexts() || toast == expected
        }
    }

    suspend fun awaitPicker(): DocumentPickerAttempt {
        var request: DocumentPickerAttempt? = null
        awaitUi("真实 ActivityResult 合约必须实际启动系统文档选择器") {
            shadowOf(activity).nextStartedActivityForResult?.let {
                request = DocumentPickerAttempt(it.requestCode, it.intent)
            }
            request != null
        }
        return checkNotNull(request)
    }

    suspend fun runOnMain(action: () -> Unit) {
        val completed = java.util.concurrent.CountDownLatch(1)
        val failure = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
        activity.runOnUiThread {
            try {
                action()
            } catch (error: Throwable) {
                failure.set(error)
            } finally {
                completed.countDown()
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("main-thread action must finish", withContext(Dispatchers.IO) { completed.await(5, TimeUnit.SECONDS) })
        failure.get()?.let { throw it }
    }

    fun registerOutputStream(uri: Uri, output: OutputStream) {
        shadowOf(activity.contentResolver).registerOutputStream(uri, output)
    }

    fun registerBackupFixture(name: String, bytes: ByteArray, gate: BackupImportGate? = null): Uri {
        val file = File.createTempFile("backup-import-", ".zip", context.cacheDir)
        file.writeBytes(bytes)
        fixtureFiles += file
        val authority = "backup-import-${authorityCounter.incrementAndGet()}"
        val provider = BackupImportFixtureProvider(file, name, gate)
        provider.attachInfo(context, ProviderInfo().apply {
            this.authority = authority
            exported = true
            grantUriPermissions = true
        })
        ShadowContentResolver.registerProviderInternal(authority, provider)
        return Uri.parse("content://$authority/backup")
    }

    suspend fun setRestorePreferencesCheckbox(checked: Boolean) {
        awaitUi("恢复偏好复选框必须可访问") {
            semanticsNodes().any { it.config.getOrNull(SemanticsProperties.ToggleableState) != null }
        }
        val node = semanticsNodes().first { it.config.getOrNull(SemanticsProperties.ToggleableState) != null }
        val current = node.config.getOrNull(SemanticsProperties.ToggleableState)?.name == "On"
        if (current != checked) {
            val click = node.config.getOrNull(SemanticsActions.OnClick)?.action
                ?: error("恢复偏好复选框必须提供点击动作")
            assertTrue("恢复偏好复选框必须可切换", click.invoke())
        }
        awaitUi("恢复偏好复选框必须更新") {
            semanticsNodes().firstOrNull { it.config.getOrNull(SemanticsProperties.ToggleableState) != null }
                ?.config?.getOrNull(SemanticsProperties.ToggleableState)?.name == if (checked) "On" else "Off"
        }
    }

    fun deliverPickerResult(picker: DocumentPickerAttempt, uri: Uri?) {
        val resultCode = if (uri == null) Activity.RESULT_CANCELED else Activity.RESULT_OK
        val data = uri?.let { Intent().setData(it) }
        assertTrue("结果必须交给 AndroidX 实际注册的 ActivityResult 回调",
            activity.activityResultRegistry.dispatchResult(picker.requestCode, resultCode, data))
    }

    suspend fun awaitUi(message: String, condition: () -> Boolean) {
        val mainLooper = shadowOf(Looper.getMainLooper())
        val matched = withTimeoutOrNull(5_000) {
            while (!condition()) {
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                mainLooper.idle()
                frameNanos += 16_000_000L
                screen?.get()?.takeUnless { it.isDestroyed }?.sendFrame(frameNanos)
                mainLooper.idleFor(16, TimeUnit.MILLISECONDS)
                delay(1)
            }
            true
        } ?: false
        val exportState = androidx.lifecycle.ViewModelProvider(activity)[BackupExportViewModel::class.java]
        assertTrue("$message; picker attempts=${launchAttempts.size}; " +
            "export state=${exportState.encodingBackup}/${exportState.pendingFileName}/${exportState.pendingPickerLaunchFileName}/${exportState.statusMessage}; " +
            "visible texts=${renderedTexts()}", matched)
    }

    suspend fun recreateScreen() {
        val current = checkNotNull(screen)
        screen = current.recreate()
        awaitUi("Activity 重建后数据管理页面必须恢复组合") {
            activity.screenComposed && renderedTexts().contains("数据管理")
        }
    }

    fun close() {
        screen?.let { controller ->
            if (!controller.get().isDestroyed) controller.pause().stop().destroy()
        }
        fixtureFiles.forEach { it.delete() }
        fixtureFiles.clear()
        shadowOf(Looper.getMainLooper()).idle()
    }
}

internal data class DocumentPickerAttempt(val requestCode: Int, val intent: Intent)

class DocumentPickerAvailabilityTestActivity : ComponentActivity() {
    // Match the existing WebDAV fixture: no cached AndroidUiDispatcher/Choreographer across tests.
    private val frameClock = BroadcastFrameClock()
    private val compositionScope = CoroutineScope(SupervisorJob() +
        Handler(Looper.getMainLooper()).asCoroutineDispatcher("Document picker test UI") + frameClock)
    private val recomposer = Recomposer(compositionScope.coroutineContext)
    var screenComposed = false
        private set
    var failedAction: String? = null
    var launchFailure: RuntimeException? = null
    internal val launchAttempts = mutableListOf<DocumentPickerAttempt>()
    internal var exportTestHooks: BackupExportTestHooks? = null
    var backClicks = 0
        private set
    var cloudBackupClicks = 0
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(android.R.style.Theme_Material_Light_NoActionBar)
        super.onCreate(savedInstanceState)
        compositionScope.launch { recomposer.runRecomposeAndApplyChanges() }
        setContent(parent = recomposer) {
            MaterialTheme {
                val hooks = exportTestHooks
                if (hooks == null) {
                    DataManagementScreen(onBack = { backClicks++ }, onOpenCloudBackup = { cloudBackupClicks++ })
                } else {
                    DataManagementScreenForTest(
                        onBack = { backClicks++ },
                        onOpenCloudBackup = { cloudBackupClicks++ },
                        exportTestHooks = hooks
                    )
                }
            }
            SideEffect { screenComposed = true }
        }
    }

    @Suppress("DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        launchAttempts += DocumentPickerAttempt(requestCode, Intent(intent))
        if (intent.action == failedAction) launchFailure?.let { throw it }
        super.startActivityForResult(intent, requestCode, options)
    }

    fun sendFrame(nanos: Long) { frameClock.sendFrame(nanos) }

    override fun onDestroy() {
        super.onDestroy()
        recomposer.cancel()
        compositionScope.cancel()
    }
}

internal class BackupImportGate {
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
}

private class BackupImportFixtureProvider(
    private val file: File,
    private val displayName: String,
    private val gate: BackupImportGate?
) : ContentProvider() {
    override fun onCreate(): Boolean = true
    override fun getType(uri: Uri): String = "application/zip"
    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply {
        addRow(arrayOf<Any>(displayName, file.length()))
    }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        gate?.entered?.countDown()
        if (gate != null && !gate.release.await(15, TimeUnit.SECONDS)) {
            throw FileNotFoundException("Backup test reader gate timed out")
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
