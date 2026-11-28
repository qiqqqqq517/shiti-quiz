package com.shiti.quiz.state

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BackupAssetImportRegressionTest {
    private val repository = QuizRepository
    private lateinit var context: IsolatedStorageContext
    private val temporaryDirectories = mutableListOf<File>()

    @Before fun setUp() {
        repository.resetForTesting()
        context = IsolatedStorageContext(RuntimeEnvironment.getApplication())
        repository.init(context)
    }

    @After fun reset() {
        repository.resetForTesting()
        temporaryDirectories.forEach { it.deleteRecursively() }
        context.dispose()
    }

    @Test fun differentAssetsWithTheSameFileNameKeepTheirOwnBytes() {
        val first = byteArrayOf(1, 2, 3)
        val second = byteArrayOf(7, 8, 9)
        val bytes = backup(
            linkedMapOf("assets/one/image.png" to first, "assets/two/image.png" to second)
        )

        val result = importViaOrdinaryFileEntry(bytes)

        assertTrue(result, result.startsWith("已导入"))
        val images = repository.banks.single().questions.map { it.images.single() }
        assertNotEquals(images[0].localPath, images[1].localPath)
        assertArrayEquals(first, File(images[0].localPath).readBytes())
        assertArrayEquals(second, File(images[1].localPath).readBytes())
        images.mapNotNull { File(it.localPath).parentFile }.distinct().forEach(temporaryDirectories::add)
    }

    @Test fun assetWriteFailureDoesNotPublishAnImportedBank() {
        val directory = kotlin.io.path.createTempDirectory("backup-asset-write").toFile()
            .also(temporaryDirectories::add)
        val blockedFilesDirectory = File(directory, "files").apply { writeText("文件阻止创建资产目录") }
        val blockedContext = object : ContextWrapper(context) {
            override fun getFilesDir(): File = blockedFilesDirectory
        }
        val bytes = backup(linkedMapOf("assets/image.png" to byteArrayOf(1, 2, 3)))

        val result = repository.importBackupBytes(blockedContext, "backup.zip", bytes)

        assertTrue(result, result.startsWith("导入失败"))
        assertEquals(0, repository.banks.size)
    }

    @Test fun truncatedCentralDirectoryWithCompleteJsonRejectsMissingImageWithoutMutation() {
        val bytes = backupZipWithoutAssets(backupJsonReferencingImage("assets/image.png"))
        assertRejectedWithoutLibraryOrAssetChanges(withoutCentralDirectory(bytes))
    }

    @Test fun completeCentralDirectoryWithMissingReferencedImageRejectsWithoutMutation() {
        val bytes = backupZipWithoutAssets(backupJsonReferencingImage("assets/image.png"))
        assertRejectedWithoutLibraryOrAssetChanges(bytes)
    }

    @Test fun ordinaryZipPreservesMarkdownImageSyntaxUsedAsQuestionText() {
        val text = "语法示例：`![alt](relative.png)`\n```markdown\n![fenced](assets/example.png)\n```\n以上内容只是题干语法说明。"
        val bytes = backupZipWithoutAssets(backupJsonWithQuestionText(text))

        val result = importViaOrdinaryFileEntry(bytes)

        assertTrue("Markdown 语法示例不是题目图片引用：$result", result.startsWith("已导入"))
        assertEquals(text, repository.banks.single().questions.single().question)
    }

    @Test fun ordinaryZipPreservesDataImagePrefixUsedAsQuestionText() {
        val text = "前缀 `data:image/png;base64,` 与完整示例 `![logo](data:image/png;base64,AQID)` 都只是题干代码。"
        val bytes = backupZipWithoutAssets(backupJsonWithQuestionText(text))

        val result = importViaOrdinaryFileEntry(bytes)

        assertTrue("未闭合的数据图片前缀不是图片负载：$result", result.startsWith("已导入"))
        assertEquals(text, repository.banks.single().questions.single().question)
        assertTrue(repository.banks.single().questions.single().images.isEmpty())
    }

    @Test fun fullRestorePreservesDataImagePrefixCodeExample() {
        val text = "前缀 `data:image/png;base64,` 只是代码示例。"
        val result = repository.replaceContentFromBackupBytes(backupJsonWithQuestionText(text))

        assertTrue("前缀示例不应阻断覆盖恢复：$result", result.startsWith("已覆盖恢复"))
        assertEquals(text, repository.banks.single().questions.single().question)
        assertTrue(repository.banks.single().questions.single().images.isEmpty())
    }

    @Test fun fullRestorePreservesCompleteDataImageCodeExample() {
        val text = "完整示例 `![logo](data:image/png;base64,AQID)` 只是题干代码。"
        val result = repository.replaceContentFromBackupBytes(backupJsonWithQuestionText(text))

        assertTrue("完整代码示例不应被物化或阻断覆盖恢复：$result", result.startsWith("已覆盖恢复"))
        assertEquals(text, repository.banks.single().questions.single().question)
        assertTrue(repository.banks.single().questions.single().images.isEmpty())
    }

    @Test fun ordinaryZipRejectsMissingAssetAfterEscapedInlineCodeClose() {
        val text = "`a\\` ![real](assets/missing.png) `b`"
        val beforeAssets = assetSnapshot()
        val bytes = backupZipWithoutAssets(backupJsonWithQuestionText(text))

        val result = importViaOrdinaryFileEntry(bytes)

        assertTrue("反斜杠不能逃逸行内代码关闭符：$result", result.startsWith("导入失败"))
        assertEquals(0, repository.banks.size)
        assertEquals(beforeAssets, assetSnapshot())
    }

    @Test fun ordinaryZipRejectsAnUnpackagedInlineAssetReference() {
        val beforeAssets = assetSnapshot()
        val bytes = backupZipWithoutAssets(backupJsonWithQuestionText("题目图片：![alt](assets/example.png)"))

        val result = importViaOrdinaryFileEntry(bytes)

        assertTrue("真实的局部图片引用必须拒绝缺失资产：$result", result.startsWith("导入失败"))
        assertEquals(0, repository.banks.size)
        assertEquals(beforeAssets, assetSnapshot())
    }

    @Test fun ordinaryZipRejectsMissingAssetAfterLongerMarkdownFence() {
        val fence3 = "~~~"
        val fence4 = "~~~~"
        val text = fence3 + "markdown\n![code](assets/code.png)\n" + fence4 +
            "\n![real](assets/missing.png)\n" + fence3 + "markdown\n![code2](assets/also.png)\n" + fence3
        val beforeAssets = assetSnapshot()
        val bytes = backupZipWithoutAssets(backupJsonWithQuestionText(text))

        val result = importViaOrdinaryFileEntry(bytes)

        assertTrue("关闭围栏后真实 assets 引用仍需拒绝：$result", result.startsWith("导入失败"))
        assertEquals(0, repository.banks.size)
        assertEquals(beforeAssets, assetSnapshot())
    }

    @Test fun ordinaryZipDoesNotPairInlineTicksAcrossBlankParagraphs() {
        val text = "第一段含孤立反引号 `\n\n![real](assets/missing.png)\n\n第三段另有反引号 `"
        val beforeAssets = assetSnapshot()
        val bytes = backupZipWithoutAssets(backupJsonWithQuestionText(text))

        val result = importViaOrdinaryFileEntry(bytes)

        assertTrue("空行后图片引用不能被相邻段落的反引号遮罩：$result", result.startsWith("导入失败"))
        assertEquals(0, repository.banks.size)
        assertEquals(beforeAssets, assetSnapshot())
    }

    @Test fun completeJsonAndReferencedAssetWithoutCentralDirectoryIsRejected() {
        val imageBytes = byteArrayOf(9, 8, 7, 6)
        val completeZip = backup(linkedMapOf("assets/image.png" to imageBytes))
        val entries = readZipEntries(completeZip)
        assertEquals(setOf("backup.json", "assets/image.png"), entries.keys)
        assertArrayEquals(imageBytes, entries.getValue("assets/image.png"))
        val root = JSONObject(entries.getValue("backup.json").toString(Charsets.UTF_8))
        val referencedPath = root.getJSONArray("banks").getJSONObject(0)
            .getJSONArray("questions").getJSONObject(0).getJSONArray("images")
            .getJSONObject(0).getString("localPath")
        assertEquals("assets/image.png", referencedPath)

        assertRejectedWithoutLibraryOrAssetChanges(withoutCentralDirectory(completeZip))
    }

    private fun assertRejectedWithoutLibraryOrAssetChanges(bytes: ByteArray) {
        repository.importBank(context, "必须保留的题库", listOf(Question(
            id = "keep-question", type = QuestionType.SHORT, question = "原有内容", answer = listOf("保留")
        )))
        val beforeBanks = repository.banks.toList()
        val beforeAssets = assetSnapshot()

        val result = importViaOrdinaryFileEntry(bytes)

        assertTrue("Expected rejection, got: $result", result.startsWith("导入失败"))
        assertEquals(beforeBanks, repository.banks.toList())
        assertEquals(beforeAssets, assetSnapshot())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun importViaOrdinaryFileEntry(bytes: ByteArray): String = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            repository.importBackupBytesInBackground(context, "backup.zip", bytes, restoreSettings = false)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun backupJsonWithQuestionText(text: String): ByteArray {
        val question = JSONObject()
            .put("id", "plain-text-question")
            .put("type", "short")
            .put("question", text)
            .put("answer", JSONArray().put("答案"))
        val bank = JSONObject()
            .put("id", "plain-text-bank")
            .put("name", "题干兼容题库")
            .put("groupName", "分组")
            .put("questions", JSONArray().put(question))
        return JSONObject().put("schemaVersion", 3)
            .put("banks", JSONArray().put(bank)).toString().toByteArray(Charsets.UTF_8)
    }

    private fun backupJsonReferencingImage(path: String): ByteArray {
        val question = JSONObject()
            .put("id", "referenced-image-question")
            .put("type", "short")
            .put("question", "含有一张图片")
            .put("answer", JSONArray().put("答案"))
            .put("images", JSONArray().put(JSONObject().put("id", "missing-image").put("localPath", path)))
        val bank = JSONObject()
            .put("id", "source-bank")
            .put("name", "图片题库")
            .put("groupName", "分组")
            .put("questions", JSONArray().put(question))
        return JSONObject().put("schemaVersion", 3)
            .put("banks", JSONArray().put(bank)).toString().toByteArray(Charsets.UTF_8)
    }

    private fun backupZipWithoutAssets(json: ByteArray): ByteArray = zipEntries(
        linkedMapOf("backup.json" to json)
    )

    private fun zipEntries(entries: LinkedHashMap<String, ByteArray>): ByteArray =
        ByteArrayOutputStream().use { output ->
            ZipOutputStream(output).use { zip ->
                entries.forEach { (name, bytes) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(bytes)
                    zip.closeEntry()
                }
            }
            output.toByteArray()
        }

    private fun readZipEntries(bytes: ByteArray): LinkedHashMap<String, ByteArray> =
        ZipInputStream(bytes.inputStream()).use { zip ->
            linkedMapOf<String, ByteArray>().also { entries ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (!entry.isDirectory) entries[entry.name] = zip.readBytes()
                    zip.closeEntry() // Consume the complete entry and verify its CRC.
                }
            }
        }

    private fun withoutCentralDirectory(bytes: ByteArray): ByteArray {
        val eocd = (bytes.size - 22 downTo maxOf(0, bytes.size - 65_557))
            .firstOrNull { offset ->
                readU32(bytes, offset) == 0x06054b50L &&
                    offset + 22 + readU16(bytes, offset + 20) == bytes.size
            } ?: throw AssertionError("Fixture ZIP must contain a complete EOCD before truncation")
        val centralDirectoryOffset = readU32(bytes, eocd + 16).toInt()
        return bytes.copyOf(centralDirectoryOffset)
    }

    private fun readU16(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xff) or ((bytes[offset + 1].toInt() and 0xff) shl 8)

    private fun readU32(bytes: ByteArray, offset: Int): Long =
        readU16(bytes, offset).toLong() or (readU16(bytes, offset + 2).toLong() shl 16)

    private fun assetSnapshot(): Map<String, String> {
        val root = File(context.filesDir, "question_assets")
        if (!root.exists()) return emptyMap()
        return root.walkTopDown().associate { file ->
            val relative = file.relativeTo(root).invariantSeparatorsPath
            relative to if (file.isDirectory) "directory" else {
                java.security.MessageDigest.getInstance("SHA-256").digest(file.readBytes())
                    .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            }
        }
    }

    private class IsolatedStorageContext(base: Context) : ContextWrapper(base) {
        private val namespace = "backup_asset_import_" + UUID.randomUUID().toString()
        private val preferences = base.getSharedPreferences(namespace, Context.MODE_PRIVATE)
        private val root = Files.createTempDirectory("shiti-").toFile()

        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
        override fun getNoBackupFilesDir(): File = File(root, "no_backup").apply { mkdirs() }
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            if (name == "shiti_quiz_native") preferences
            else baseContext.getSharedPreferences(namespace + "_" + name, mode)

        fun dispose() {
            val resolved = root.canonicalFile
            check(resolved.parentFile == File(System.getProperty("java.io.tmpdir")).canonicalFile &&
                resolved.name.startsWith("shiti-"))
            resolved.deleteRecursively()
        }
    }

    private fun backup(assets: LinkedHashMap<String, ByteArray>): ByteArray {
        val questions = JSONArray()
        assets.keys.forEachIndexed { index, path ->
            questions.put(JSONObject()
                .put("id", "q${index + 1}")
                .put("type", "short")
                .put("question", "题目${index + 1}")
                .put("answer", JSONArray().put("参考答案"))
                .put("images", JSONArray().put(JSONObject()
                    .put("id", "image${index + 1}")
                    .put("localPath", path))))
        }
        val root = JSONObject().put("schemaVersion", 3).put("banks", JSONArray().put(JSONObject()
            .put("id", "source-bank").put("name", "图片题库").put("questions", questions)))
        return ByteArrayOutputStream().use { output ->
            ZipOutputStream(output).use { zip ->
                (linkedMapOf("backup.json" to root.toString().toByteArray(Charsets.UTF_8)) + assets).forEach { (name, bytes) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(bytes)
                    zip.closeEntry()
                }
            }
            output.toByteArray()
        }
    }
}
