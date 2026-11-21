package com.shiti.quiz.state

import android.content.ContextWrapper
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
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
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BackupAssetImportRegressionTest {
    private val repository = QuizRepository
    private val context get() = RuntimeEnvironment.getApplication()
    private val temporaryDirectories = mutableListOf<File>()

    @After fun reset() {
        repository.resetForTesting()
        temporaryDirectories.forEach { it.deleteRecursively() }
    }

    @Test fun differentAssetsWithTheSameFileNameKeepTheirOwnBytes() {
        val first = byteArrayOf(1, 2, 3)
        val second = byteArrayOf(7, 8, 9)
        val bytes = backup(
            linkedMapOf("assets/one/image.png" to first, "assets/two/image.png" to second)
        )

        val result = repository.importBackupBytes(context, "backup.zip", bytes)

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
