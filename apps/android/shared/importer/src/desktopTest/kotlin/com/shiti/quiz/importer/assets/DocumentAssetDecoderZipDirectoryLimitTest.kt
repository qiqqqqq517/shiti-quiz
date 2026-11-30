package com.shiti.quiz.importer.assets

import com.shiti.quiz.importer.model.QuestionImage
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class DocumentAssetDecoderZipDirectoryLimitTest {
    @Test
    fun rejectsMoreThan500DirectoryAndFileEntriesTogether() {
        val directories = (1..500).map { "padding-$it/" to ByteArray(0) }
        val input = docx(directories)

        val result = decoder().decode(input, "too-many-directories.docx")

        val failure = result as? DocumentAssetDecoder.DecodeResult.Failure
        assertTrue("directory entries must count toward the shared ZIP entry cap", failure != null)
        assertTrue("must fail at the entry-count limit, not path normalization: ${failure?.technicalMessage}",
            failure?.technicalMessage?.contains("超过 500 个目录或文件条目") == true)
    }

    @Test
    fun rejectsDirectoryEntriesWhoseInflatedPayloadExceedsPerEntryLimit() {
        val input = docx(listOf("padding/" to ByteArray(10 * 1024 * 1024 + 1)))

        val result = decoder().decode(input, "oversized-directory.docx")

        val failure = result as? DocumentAssetDecoder.DecodeResult.Failure
        assertTrue("directory payload must be rejected", failure != null)
        assertTrue("must hit the per-entry byte limit, not path normalization: ${failure?.technicalMessage}",
            failure?.technicalMessage?.contains("ZIP entry too large") == true)
    }

    @Test
    fun rejectsCumulativeInflatedDirectoryPayloadOver50MiB() {
        val directories = (1..6).map { index ->
            "padding-$index/" to ByteArray(9 * 1024 * 1024) { (it % 251).toByte() }
        }
        val input = docx(directories)

        val result = decoder().decode(input, "oversized-directory-total.docx")

        val failure = result as? DocumentAssetDecoder.DecodeResult.Failure
        assertTrue("directory payload must be rejected", failure != null)
        assertTrue("must hit the cumulative byte limit, not path normalization: ${failure?.technicalMessage}",
            failure?.technicalMessage?.contains("ZIP total size exceeded") == true)
    }

    @Test
    fun acceptsEmptyEntryWhenAggregateRemainingBudgetIsZero() {
        val bytes = ByteArrayOutputStream().use { buffer ->
            ZipOutputStream(buffer).use { zip ->
                zip.putNextEntry(ZipEntry("empty.xml"))
                zip.closeEntry()
            }
            buffer.toByteArray()
        }
        ZipInputStream(bytes.inputStream()).use { zip ->
            val entry = zip.nextEntry ?: error("expected one ZIP entry")
            val decoded = com.shiti.quiz.core.util.SafeZipReader.readEntryBytes(zip, entry, 16, 0)
            assertEquals(0, decoded.size)
        }
    }

    @Test
    fun acceptsNormalExplicitOfficeDirectoryEntries() {
        val result = decoder().decode(docx(listOf("word/" to ByteArray(0))), "directory.docx")
        assertTrue("normal explicit directories must not make DOCX look corrupt: $result",
            result is DocumentAssetDecoder.DecodeResult.Success)
    }

    @Test
    fun xlsxTextFallbackStillRejectsOversizedDirectoryPayload() {
        val input = xlsx(listOf("xl/" to ByteArray(10 * 1024 * 1024 + 1)))
        val result = decoder().decode(input, "oversized-directory.xlsx")
        val failure = result as? DocumentAssetDecoder.DecodeResult.Failure
        assertTrue("XLSX fallback must not accept an oversized directory payload: $result", failure != null)
        assertTrue("fallback must preserve the per-entry limit: ${failure?.technicalMessage}",
            failure?.technicalMessage?.contains("ZIP entry too large") == true)
    }

    @Test
    fun xlsxTextFallbackCountsDirectoryEntriesAgainstTheEntryLimit() {
        val input = xlsx((1..500).map { "padding-$it/" to ByteArray(0) })
        val result = decoder().decode(input, "too-many-directories.xlsx")
        val failure = result as? DocumentAssetDecoder.DecodeResult.Failure
        assertTrue("XLSX fallback must reject more than 500 directory/file entries: $result", failure != null)
        assertTrue("fallback must report the entry limit: ${failure?.technicalMessage}",
            failure?.technicalMessage?.contains("超过 500") == true)
    }

    @Test
    fun textDecoderDirectlyRejectsOversizedXlsxDirectoryEntry() {
        val input = xlsx(listOf("xl/" to ByteArray(10 * 1024 * 1024 + 1)))
        val result = com.shiti.quiz.importer.parser.TextImportDecoder.decodeDetailed(input, "oversized-directory.xlsx")
        val failure = result as? com.shiti.quiz.importer.parser.TextImportDecoder.DecodeResult.Failure
        assertTrue("text decoder must reject oversized directory payload: $result", failure != null)
        assertTrue("must hit the per-entry limit: ${failure?.technicalMessage}",
            failure?.technicalMessage?.contains("ZIP entry too large") == true)
    }

    @Test
    fun textDecoderDirectlyCountsXlsxDirectoryEntries() {
        val input = xlsx((1..500).map { "padding-$it/" to ByteArray(0) })
        val result = com.shiti.quiz.importer.parser.TextImportDecoder.decodeDetailed(input, "too-many-directories.xlsx")
        val failure = result as? com.shiti.quiz.importer.parser.TextImportDecoder.DecodeResult.Failure
        assertTrue("text decoder must count directory entries: $result", failure != null)
        assertTrue("must hit the shared entry cap: ${failure?.technicalMessage}",
            failure?.technicalMessage?.contains("超过 500") == true)
    }

    @Test
    fun textDecoderDirectlyCountsXlsxDirectoryPayloadTowardTotalLimit() {
        val payload = ByteArray(9 * 1024 * 1024) { (it % 251).toByte() }
        val input = xlsx((1..6).map { "padding-$it/" to payload })
        val result = com.shiti.quiz.importer.parser.TextImportDecoder.decodeDetailed(input, "oversized-directory-total.xlsx")
        val failure = result as? com.shiti.quiz.importer.parser.TextImportDecoder.DecodeResult.Failure
        assertTrue("text decoder must count directory payload toward 50 MiB: $result", failure != null)
        assertTrue("must hit the cumulative byte cap: ${failure?.technicalMessage}",
            failure?.technicalMessage?.contains("ZIP total size exceeded") == true)
    }

    private fun decoder() = DocumentAssetDecoder(
        saveImage = { name, order, bytes ->
            QuestionImage(localPath = "test/$name", sourceName = name, order = order, sizeBytes = bytes.size.toLong())
        },
        discardImage = {}
    )

    private fun xlsx(extraEntries: List<Pair<String, ByteArray>>): ByteArray = ByteArrayOutputStream().use { buffer ->
        ZipOutputStream(buffer).use { zip ->
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zip.write("<worksheet><row><c><v>fixture</v></c></row></worksheet>".toByteArray())
            zip.closeEntry()
            extraEntries.forEach { (name, payload) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(payload)
                zip.closeEntry()
            }
        }
        buffer.toByteArray()
    }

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
