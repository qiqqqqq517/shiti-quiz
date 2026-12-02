@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class, androidx.compose.ui.InternalComposeUiApi::class)

package com.shiti.quiz.ui.screens

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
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
import com.shiti.quiz.state.QuizRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

internal suspend fun withImportFileRuntime(test: suspend (ImportFileSelectionRuntime) -> Unit) {
    Dispatchers.setMain(Dispatchers.Unconfined)
    val runtime = ImportFileSelectionRuntime()
    try {
        QuizRepository.resetForTesting()
        RuntimeEnvironment.getApplication().getSharedPreferences("shiti_quiz_native", Context.MODE_PRIVATE)
            .edit().clear().commit()
        QuizRepository.init(runtime.context)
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

internal class ImportFileSelectionRuntime {
    val context: Context = RuntimeEnvironment.getApplication()
    private var screen: ActivityController<ImportFileSelectionTestActivity>? = null
    private var frameNanos = 0L
    private val providers = mutableListOf<TextFixtureProvider>()
    private val authorityCounter = AtomicInteger()
    val activity: ImportFileSelectionTestActivity get() = checkNotNull(screen).get()

    suspend fun openScreen(configure: (ImportDraftState) -> Unit = {}) {
        check(screen == null)
        val controller = Robolectric.buildActivity(ImportFileSelectionTestActivity::class.java)
        controller.get().configureDraft = configure
        screen = controller
        controller.setup().visible()
        awaitUi("真实导入页面必须完成组合") {
            activity.screenComposed && renderedTexts().contains("导入题库")
        }
    }

    private fun semanticsNodes(): List<SemanticsNode> {
        val nodes = mutableListOf<SemanticsNode>()
        fun collect(node: SemanticsNode) {
            nodes += node
            node.children.forEach(::collect)
        }
        fun visit(view: android.view.View) {
            if (view is ViewRootForTest) collect(view.semanticsOwner.unmergedRootSemanticsNode)
            if (view is android.view.ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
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
            var node: SemanticsNode? = textNode
            while (node != null) {
                node.config.getOrNull(SemanticsActions.OnClick)?.action?.let { return it }
                node = node.parent
            }
        }
        return null
    }

    suspend fun click(label: String) {
        awaitUi("真实导入页面必须存在可点击操作：$label") { clickAction(label) != null }
        val action = clickAction(label)
        assertNotNull(action)
        assertTrue("语义点击必须由真实页面处理：$label", action!!.invoke())
    }

    suspend fun awaitPicker(): ImportPickerAttempt {
        var request: ImportPickerAttempt? = null
        awaitUi("真实 ActivityResult 合约必须实际启动文档选择器") {
            shadowOf(activity).nextStartedActivityForResult?.let {
                request = ImportPickerAttempt(it.requestCode, it.intent)
            }
            request != null
        }
        return checkNotNull(request)
    }

    fun deliverPickerResult(picker: ImportPickerAttempt, uri: Uri?) {
        val code = if (uri == null) Activity.RESULT_CANCELED else Activity.RESULT_OK
        val data = uri?.let { Intent().setData(it) }
        assertTrue("结果必须交给 AndroidX 实际注册的 ActivityResult 回调",
            activity.activityResultRegistry.dispatchResult(picker.requestCode, code, data))
    }

    fun registerFixture(name: String, text: String, fail: Boolean = false, gate: CountDownLatch? = null): Uri {
        val authority = "import-selection-${authorityCounter.incrementAndGet()}"
        val file = File.createTempFile("import-selection-", ".txt", context.cacheDir)
        file.writeText(text)
        val provider = TextFixtureProvider(file, name, fail, gate)
        provider.attachInfo(context, ProviderInfo().apply {
            this.authority = authority
            exported = true
            grantUriPermissions = true
        })
        ShadowContentResolver.registerProviderInternal(authority, provider)
        providers += provider
        return Uri.parse("content://$authority/file")
    }

    suspend fun awaitText(text: String) = awaitUi("页面必须显示反馈：$text") {
        renderedTexts().any { it.contains(text) }
    }

    suspend fun awaitUi(message: String, condition: () -> Boolean) {
        val mainLooper = shadowOf(Looper.getMainLooper())
        val matched = withTimeoutOrNull(5_000) {
            while (!condition()) {
                mainLooper.idle()
                frameNanos += 16_000_000L
                screen?.get()?.sendFrame(frameNanos)
                mainLooper.idleFor(16, TimeUnit.MILLISECONDS)
                delay(1)
            }
            true
        } ?: false
        assertTrue(message, matched)
    }

    fun close() {
        screen?.let { controller ->
            if (!controller.get().isDestroyed) controller.pause().stop().destroy()
        }
        providers.forEach { it.file.delete() }
        shadowOf(Looper.getMainLooper()).idle()
    }
}

internal data class ImportPickerAttempt(val requestCode: Int, val intent: Intent)

private class TextFixtureProvider(
    val file: File,
    private val displayName: String,
    private val fail: Boolean,
    private val gate: CountDownLatch?,
) : ContentProvider() {
    override fun onCreate(): Boolean = true
    override fun getType(uri: Uri): String = "text/plain"
    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?,
    ): Cursor = MatrixCursor(arrayOf("_display_name", "_size")).apply {
        addRow(arrayOf<Any>(displayName, file.length()))
    }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        gate?.await(5, TimeUnit.SECONDS)
        if (fail) throw FileNotFoundException("fixture failure")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

class ImportFileSelectionTestActivity : ComponentActivity() {
    internal val launchAttempts = mutableListOf<ImportPickerAttempt>()
    private val frameClock = BroadcastFrameClock()
    private val compositionScope = CoroutineScope(SupervisorJob() +
        Handler(Looper.getMainLooper()).asCoroutineDispatcher("Import file selection test UI") + frameClock)
    private val recomposer = Recomposer(compositionScope.coroutineContext)
    val draft = ImportDraftState()
    var configureDraft: (ImportDraftState) -> Unit = {}
    var screenComposed = false
        private set

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        setTheme(android.R.style.Theme_Material_Light_NoActionBar)
        super.onCreate(savedInstanceState)
        configureDraft(draft)
        compositionScope.launch { recomposer.runRecomposeAndApplyChanges() }
        setContent(parent = recomposer) {
            MaterialTheme {
                ImportScreen(
                    draft = draft,
                    onImportSaved = {},
                    onOpenPreference = {},
                    onOpenDocumentRecognition = {},
                )
            }
            SideEffect { screenComposed = true }
        }
    }

    @Suppress("DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: android.os.Bundle?) {
        launchAttempts += ImportPickerAttempt(requestCode, Intent(intent))
        super.startActivityForResult(intent, requestCode, options)
    }

    override fun onDestroy() {
        super.onDestroy()
        recomposer.cancel()
        compositionScope.cancel()
    }

    fun sendFrame(nanos: Long) = frameClock.sendFrame(nanos)
}
