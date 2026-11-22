package com.shiti.quiz.compose.importer

import com.shiti.quiz.importer.assets.QuestionImageBinder
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.parser.QuizImportParser
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DocumentImportBoundaryTest {
    @Test fun prefixedXlsxRelationshipsBindTheImageToTheQuestionRow() {
        val sheet = """
            <worksheet xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheetData>
              <row r="1"><c r="A1" t="inlineStr"><is><t>题干</t></is></c><c r="B1" t="inlineStr"><is><t>答案</t></is></c></row>
              <row r="3"><c r="A3" t="inlineStr"><is><t>看图题</t></is></c><c r="B3" t="inlineStr"><is><t>正确</t></is></c></row>
              <row r="4"><c r="A4" t="inlineStr"><is><t>普通题</t></is></c><c r="B4" t="inlineStr"><is><t>错误</t></is></c></row>
            </sheetData><drawing r:id="drawing"/></worksheet>
        """.trimIndent()
        val drawing = """
            <xdr:wsDr xmlns:xdr="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing"
                xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                <xdr:oneCellAnchor><xdr:from><xdr:row>2</xdr:row></xdr:from><a:blip r:embed="image"/></xdr:oneCellAnchor>
            </xdr:wsDr>
        """.trimIndent()
        val bytes = zip(mapOf(
            "xl/worksheets/sheet1.xml" to sheet.toByteArray(),
            "xl/worksheets/_rels/sheet1.xml.rels" to relationships("drawing", "drawing", "../drawings/drawing1.xml"),
            "xl/drawings/drawing1.xml" to drawing.toByteArray(),
            "xl/drawings/_rels/drawing1.xml.rels" to relationships("image", "image", "../media/figure.png"),
            "xl/media/figure.png" to byteArrayOf(1, 2, 3)
        ))
        val content = DocumentImporter { name, order, _ ->
            QuestionImage(localPath = "/assets/$order.png", sourceName = name, width = 1, height = 1)
        }.decode(bytes, "题库.xlsx")
        val bound = QuestionImageBinder.attach(QuizImportParser.parseStandardText(content.text), content.images)

        assertEquals(2, bound.questions.size)
        assertEquals("figure.png", bound.questions[0].images.singleOrNull()?.sourceName)
        assertTrue(bound.questions[1].images.isEmpty())
    }

    @Test fun aFailedDocumentImportReleasesImagesAlreadyWrittenForThatDocument() {
        val folder = Files.createTempDirectory("shiti-docx-test").toFile()
        try {
            val kept = folder.resolve("other-document.png").apply { writeText("已有图片") }
            val bytes = zip(mapOf(
                "word/document.xml" to """
                    <w:document xmlns:w="w" xmlns:a="a" xmlns:r="r"><w:body><w:p>
                        <w:r><w:t>1. 看图题。</w:t><a:blip r:embed="image"/><a:blip r:embed="image"/></w:r>
                    </w:p></w:body></w:document>
                """.trimIndent().toByteArray(),
                "word/_rels/document.xml.rels" to relationships("image", "image", "media/figure.png"),
                "word/media/figure.png" to byteArrayOf(1, 2, 3)
            ))
            val failure = assertFailsWith<IOException> {
                DocumentImporter { name, order, image ->
                    if (order == 2) throw IOException("写入失败")
                    val file = folder.resolve("$order-$name").apply { writeBytes(image) }
                    QuestionImage(localPath = file.absolutePath, width = 1, height = 1)
                }.decode(bytes, "题库.docx")
            }

            assertEquals("写入失败", failure.message)
            assertEquals(listOf(kept.name), folder.list()?.toList())
        } finally {
            folder.deleteRecursively()
        }
    }

    private fun relationships(id: String, type: String, target: String): ByteArray = """
        <rel:Relationships xmlns:rel="http://schemas.openxmlformats.org/package/2006/relationships">
            <rel:Relationship Target='$target' Id='$id' Type='http://schemas.openxmlformats.org/officeDocument/2006/relationships/$type'/>
        </rel:Relationships>
    """.trimIndent().toByteArray()

    private fun zip(entries: Map<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { stream -> entries.forEach { (name, data) ->
            stream.putNextEntry(ZipEntry(name))
            stream.write(data)
            stream.closeEntry()
        } }
    }.toByteArray()
}
