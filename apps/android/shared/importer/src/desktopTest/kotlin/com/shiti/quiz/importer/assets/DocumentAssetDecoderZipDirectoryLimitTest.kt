package com.shiti.quiz.importer.assets

import com.shiti.quiz.importer.model.QuestionImage
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentAssetDecoderZipDirectoryLimitTest {
    @Test
    fun rejectsMoreThan500DirectoryAndFileEntriesTogether() {
        val directories = (1..500).map { "padding-$it/" to ByteArray(0) }
        val input = docx(directories)

        val result = decoder().decode(input, "too-many-directories.docx")

        assertTrue("directory entries must count toward the shared ZIP entry cap",
            result is DocumentAssetDecoder.DecodeResult.Failure)
    }

    @Test
    fun rejectsDirectoryEntriesWhoseInflatedPayloadExceedsPerEntryLimit() {
        val input = docx(listOf("padding/" to ByteArray(10 * 1024 * 1024 + 1)))

        val result = decoder().decode(input, "oversized-directory.docx")

        assertTrue("directory payload must be drained through the bounded reader",
            result is DocumentAssetDecoder.DecodeResult.Failure)
    }

    @Test
    fun rejectsCumulativeInflatedDirectoryPayloadOver50MiB() {
        val directories = (1..6).map { index ->
            "padding-$index/" to ByteArray(9 * 1024 * 1024) { (it % 251).toByte() }
        }
        val input = docx(directories)

        val result = decoder().decode(input, "oversized-directory-total.docx")

        assertTrue("directory payload contributes to the shared 50 MiB ZIP expansion cap",
            result is DocumentAssetDecoder.DecodeResult.Failure)
    }

    private fun decoder() = DocumentAssetDecoder(
        saveImage = { name, order, bytes ->
            QuestionImage(localPath = "test/$name", sourceName = name, order = order, sizeBytes = bytes.size.toLong())
        },
        discardImage = {}
    )

    private fun docx(extraEntries: List<Pair<String, ByteArray>>): ByteArray = ByteArrayOutputStream().use { buffer ->
        ZipOutputStream(buffer).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write("<w:document><w:p><w:r><w:t>fixture</w:t></w:r></w:p></w:document>".toByteArray())
            zip.closeEntry()
            extraEntries.forEach { (name, payload) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(payload)
                zip.closeEntry()
            }
        }
        buffer.toByteArray()
    }
}
