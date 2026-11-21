package com.shiti.quiz.compose.importer

import com.shiti.quiz.importer.assets.QuestionImageBinder
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.parser.QuizImportParser
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DocumentImporterTest {
    @Test fun docxImageRemainsAttachedToItsQuestion() {
        val bytes = zip(mapOf(
            "word/document.xml" to """<w:document xmlns:w="w" xmlns:r="r"><w:p><w:r><w:t>1. 图中是哪种图形？</w:t></w:r><w:r><a:blip xmlns:a="a" r:embed="rId1"/></w:r></w:p><w:p><w:r><w:t>A. 圆形</w:t></w:r></w:p><w:p><w:r><w:t>B. 方形</w:t></w:r></w:p><w:p><w:r><w:t>答案：A</w:t></w:r></w:p></w:document>""".toByteArray(),
            "word/_rels/document.xml.rels" to """<Relationships><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/image1.png"/></Relationships>""".toByteArray(),
            "word/media/image1.png" to byteArrayOf(1, 2, 3)
        ))
        val content = DocumentImporter { _, order, _ -> QuestionImage(localPath="/assets/$order.png", width=1, height=1) }.decode(bytes, "题库.docx")
        val result = QuestionImageBinder.attach(QuizImportParser.parseStandardText(content.text), content.images)
        assertEquals(1, content.images.size)
        assertEquals("/assets/1.png", result.questions.single().images.single().localPath)
        assertTrue(!result.questions.single().question.contains("img_0001"))
    }

    @Test fun xlsxExternalImageNeverBecomesALocalAsset() {
        val content = DocumentImporter { _, _, _ -> error("不应写入外部图片") }.decode(zip(mapOf(
            "xl/worksheets/sheet1.xml" to """<worksheet><sheetData><row r="1"><c t="inlineStr"><is><t>1. 问题</t></is></c></row></sheetData><drawing r:id="d1"/></worksheet>""".toByteArray(),
            "xl/worksheets/_rels/sheet1.xml.rels" to """<Relationships><Relationship Id="d1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/drawing" Target="https://example.com/drawing.xml" TargetMode="External"/></Relationships>""".toByteArray()
        )), "题库.xlsx")
        assertTrue(content.images.isEmpty())
    }

    @Test fun archiveTraversalIsRejectedBeforeWritingImages() {
        assertFailsWith<IllegalArgumentException> {
            DocumentImporter { _, _, _ -> error("不应写入文件") }.decode(zip(mapOf("../escape.png" to byteArrayOf(1))), "题库.docx")
        }
    }

    private fun zip(entries:Map<String,ByteArray>):ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { output -> entries.forEach { (name,data) -> output.putNextEntry(ZipEntry(name)); output.write(data); output.closeEntry() } }
    }.toByteArray()
}
