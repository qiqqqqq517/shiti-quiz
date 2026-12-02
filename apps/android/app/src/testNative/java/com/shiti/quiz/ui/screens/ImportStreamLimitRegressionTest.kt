package com.shiti.quiz.ui.screens

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.shiti.quiz.importer.assets.QuestionImportAssetExtractor
import com.shiti.quiz.importer.parser.TextImportDecoder
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.io.RandomAccessFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ImportStreamLimitRegressionTest {
    @Test fun unknownProviderSizeCannotBypassQuestionFileLimit() {
        withOversizedFile(declaredSize = null) { context, uri ->
            val result = readFromScreen("readImportedContent", context, uri)
                as QuestionImportAssetExtractor.DecodeResult
            assertTrue("未知文件大小时也必须按实际流量拒绝超过 80 MiB 的文件", result is QuestionImportAssetExtractor.DecodeResult.Failure &&
                result.userMessage.contains("80"))
        }
    }

    @Test fun underreportedProviderSizeCannotBypassAnswerFileLimit() {
        withOversizedFile(declaredSize = 1) { context, uri ->
            val result = readFromScreen("readImportedText", context, uri) as TextImportDecoder.DecodeResult
            assertTrue("虚报文件大小时也必须按实际流量拒绝超过 80 MiB 的文件", result is TextImportDecoder.DecodeResult.Failure &&
                result.userMessage.contains("80"))
        }
    }

    private fun readFromScreen(name: String, context: Context, uri: Uri): Any {
        val method = Class.forName("com.shiti.quiz.ui.screens.ImportScreenKt")
            .getDeclaredMethod(name, Context::class.java, Uri::class.java, String::class.java)
        method.isAccessible = true
        return method.invoke(null, context, uri, "large.docx")
    }

    private fun withOversizedFile(declaredSize: Long?, block: (Context, Uri) -> Unit) {
        val base = RuntimeEnvironment.getApplication()
        val file = File.createTempFile("import-limit", ".docx", base.cacheDir)
        try {
            RandomAccessFile(file, "rw").use { it.setLength(80L * 1024 * 1024 + 1) }
            val provider = object : ContentProvider() {
                    override fun onCreate(): Boolean = true
                    override fun getType(uri: Uri): String = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor =
                        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply {
                            addRow(arrayOf<Any?>("large.docx", declaredSize))
                        }
                    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
                        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
                    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
                    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
                }
            provider.attachInfo(base, ProviderInfo().apply {
                authority = "import-limit"
                exported = true
                grantUriPermissions = true
            })
            ShadowContentResolver.registerProviderInternal("import-limit", provider)
            block(base, Uri.parse("content://import-limit/large.docx"))
        } finally {
            file.delete()
        }
    }
}
