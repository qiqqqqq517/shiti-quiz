@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class, androidx.compose.ui.InternalComposeUiApi::class)

package com.shiti.quiz.sync.webdav

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.Handler
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import com.shiti.quiz.cloud.webdav.WebDavClient
import com.shiti.quiz.cloud.webdav.WebDavSettings
import com.shiti.quiz.ui.screens.WebDavBackupScreen
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

internal val DOWNLOAD_SAVE_BYTES = "native-backup-fixture".toByteArray(Charsets.UTF_8)

internal suspend fun withDownloadSaveRuntime(test: suspend (WebDavDownloadSaveTestRuntime) -> Unit) {
    Dispatchers.setMain(Dispatchers.Unconfined)
    try {
        val runtime = WebDavDownloadSaveTestRuntime()
        try {
            withTimeout(20_000) { test(runtime) }
        } finally {
            runtime.close()
        }
    } finally {
        Dispatchers.resetMain()
    }
}

internal class WebDavDownloadSaveTestRuntime {
    private val root = Files.createTempDirectory("dav-save-").toFile()
    private val preferencePrefix = "dav_save_${UUID.randomUUID()}_"
    private var context = newContext()
    private var store = WebDavSettingsStore(context)
    private val dav = WebDavClientTest.FakeDav()
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val singletonField = WebDavBackupManager::class.java.getDeclaredField("instance").apply { isAccessible = true }
    private val previousSingleton = singletonField.get(null)
    private val screens = mutableListOf<ActivityController<WebDavDownloadSaveTestActivity>>()
    val now = 1_800_000_000_000L
    var manager = createManager()
        private set
    val requestCount: Int get() = dav.requests.size

    init {
        assertTrue(manager.saveSettings(WebDavSettings("https://dav.example.com/dav/", "user"), "password"))
        singletonField.set(null, manager)
    }

    private fun newContext() = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
        override fun getApplicationContext(): Context = this
        override fun getNoBackupFilesDir(): File = File(root, "private").apply { mkdirs() }
        override fun getSharedPreferences(name: String, mode: Int) =
            baseContext.getSharedPreferences(preferencePrefix + name, mode)
    }

    private fun createManager() = WebDavBackupManager.createForTesting(
        context,
        WebDavBackupHooks(
            previewBackupBytes = { WebDavBackupPreview(1, 1) },
            replaceContentFromBackupBytes = { error("下载保存不得恢复本地数据") },
            exportFullBackupZip = { DOWNLOAD_SAVE_BYTES.copyOf() }
        ),
        store,
        clientFactory = { settings, credentials ->
            WebDavClient(settings.baseUrl, settings.remoteDirectory, credentials,
                callFactory = dav, xmlParserFactory = { org.kxml2.io.KXmlParser() })
        },
        scope = scope,
        clockMillis = { now }
    )

    suspend fun download(): File {
        val uploaded = manager.uploadBackupAndAwait()
        assertNotNull(uploaded)
        assertTrue(manager.downloadBackup(uploaded!!.entry))
        awaitSuccess(manager)
        return manager.downloadedFile.value!!
    }

    suspend fun recreateManager() {
        scope.coroutineContext[Job]!!.cancelAndJoin()
        context = newContext()
        store = WebDavSettingsStore(context)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        manager = createManager()
        singletonField.set(null, manager)
    }

    fun markPersistedCopyInterrupted(source: File) {
        assertTrue(context.getSharedPreferences("shiti_webdav_download_save", Context.MODE_PRIVATE)
            .edit().putString("path", source.absolutePath).putBoolean("copying", true).commit())
    }

    fun registerOutputStream(uri: Uri, output: OutputStream) {
        shadowOf(context.contentResolver).registerOutputStream(uri, output)
    }

    suspend fun openScreen(savedState: Bundle? = null): ActivityController<WebDavDownloadSaveTestActivity> {
        val screen = Robolectric.buildActivity(WebDavDownloadSaveTestActivity::class.java)
        if (savedState == null) screen.setup() else screen.setup(savedState)
        screen.visible()
        screens += screen
        awaitUi("真实 WebDAV 页面必须完成组合") { screen.get().screenComposed }
        return screen
    }

    fun saveScreenState(screen: ActivityController<WebDavDownloadSaveTestActivity>): Bundle =
        Bundle().also { screen.saveInstanceState(it) }

    fun destroyScreen(screen: ActivityController<WebDavDownloadSaveTestActivity>) {
        screen.pause().stop().destroy()
    }

    fun renderedTexts(screen: ActivityController<WebDavDownloadSaveTestActivity>): List<String> {
        val texts = mutableListOf<String>()
        fun collect(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { texts += it.text }
            node.children.forEach(::collect)
        }
        fun visit(view: View) {
            if (view is ViewRootForTest) collect(view.semanticsOwner.unmergedRootSemanticsNode)
            if (view is ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
        }
        visit(screen.get().window.decorView)
        return texts
    }

    suspend fun recreateScreen(screen: ActivityController<WebDavDownloadSaveTestActivity>) {
        screen.recreate()
        awaitUi("重建后的 WebDAV 页面必须重新注册选择器回调") { screen.get().screenComposed }
        assertNull("重建不能擅自再打开一次系统选择器", shadowOf(screen.get()).nextStartedActivityForResult)
    }

    suspend fun awaitPicker(screen: ActivityController<WebDavDownloadSaveTestActivity>): DownloadSavePickerRequest {
        var request: DownloadSavePickerRequest? = null
        awaitUi("真实页面必须为已下载文件启动 CreateDocument") {
            shadowOf(screen.get()).nextStartedActivityForResult?.let {
                request = DownloadSavePickerRequest(it.requestCode, it.intent)
            }
            request != null
        }
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, request!!.intent.action)
        assertEquals("application/octet-stream", request!!.intent.type)
        return request!!
    }

    fun deliverPickerResult(screen: ActivityController<WebDavDownloadSaveTestActivity>, picker: DownloadSavePickerRequest, uri: Uri?) {
        val resultCode = if (uri == null) Activity.RESULT_CANCELED else Activity.RESULT_OK
        val data = uri?.let { Intent().setData(it) }
        assertTrue("结果必须交给 AndroidX 实际注册的 ActivityResult 回调",
            screen.get().activityResultRegistry.dispatchResult(picker.requestCode, resultCode, data))
    }

    private var frameNanos = 0L

    suspend fun awaitUi(message: String, condition: () -> Boolean) {
        val mainLooper = shadowOf(Looper.getMainLooper())
        val matched = withTimeoutOrNull(5_000) {
            while (!condition()) {
                mainLooper.idle()
                frameNanos += 16_000_000L
                screens.forEach { if (!it.get().isDestroyed) it.get().sendFrame(frameNanos) }
                mainLooper.idleFor(16, TimeUnit.MILLISECONDS)
                delay(1)
            }
            true
        } ?: false
        assertTrue(message, matched)
    }

    suspend fun close() {
        try {
            screens.asReversed().forEach { screen ->
                if (!screen.get().isDestroyed) screen.pause().stop().destroy()
            }
            shadowOf(Looper.getMainLooper()).idle()
        } finally {
            manager.cancelCurrentTask()
            scope.coroutineContext[Job]!!.cancelAndJoin()
            singletonField.set(null, previousSingleton)
            root.deleteRecursively()
        }
    }
}

internal data class DownloadSavePickerRequest(val requestCode: Int, val intent: Intent)

class WebDavDownloadSaveTestActivity : ComponentActivity() {
    // AndroidUiDispatcher.Main caches a Choreographer; avoid retaining one across Robolectric tests.
    private val frameClock = BroadcastFrameClock()
    private val compositionScope = CoroutineScope(SupervisorJob() +
        Handler(Looper.getMainLooper()).asCoroutineDispatcher("WebDAV test UI") + frameClock)
    private val recomposer = Recomposer(compositionScope.coroutineContext)
    var screenComposed = false
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(android.R.style.Theme_Material_Light_NoActionBar)
        super.onCreate(savedInstanceState)
        compositionScope.launch { recomposer.runRecomposeAndApplyChanges() }
        setContent(parent = recomposer) {
            MaterialTheme { WebDavBackupScreen(onBack = {}) }
            SideEffect { screenComposed = true }
        }
    }

    fun sendFrame(nanos: Long) { frameClock.sendFrame(nanos) }

    override fun onDestroy() {
        super.onDestroy()
        recomposer.cancel()
        compositionScope.cancel()
    }
}

internal fun failingOutput() = object : OutputStream() {
    override fun write(value: Int) { throw IOException("目标位置不可写") }
}

internal suspend fun awaitSuccess(manager: WebDavBackupManager) {
    val id = manager.task.value!!.id
    val terminal = withTimeout(10_000) {
        manager.task.first { it?.id == id && it.stage !in setOf(WebDavTaskStage.RUNNING, WebDavTaskStage.CANCELLING) }
    }
    assertEquals(terminal?.message, WebDavTaskStage.SUCCEEDED, terminal?.stage)
}

internal fun WebDavBackupManager.pendingPath(): String? = pendingDownloadedSavePath()

internal fun WebDavBackupManager.save(path: String, uri: Uri?): Boolean = saveDownloadedFile(path, uri)

internal suspend fun awaitSaveResult(manager: WebDavBackupManager): String =
    withTimeout(10_000) { manager.downloadSaveResult.first { it != null }!! }
