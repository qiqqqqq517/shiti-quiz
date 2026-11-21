package com.shiti.quiz.importer.parser

import android.graphics.Bitmap
import com.shiti.quiz.importer.assets.QuestionImageBinder
import com.shiti.quiz.importer.assets.QuestionImageMarker
import com.shiti.quiz.importer.assets.ImportedContent
import com.shiti.quiz.importer.assets.QuestionImportAssetExtractor
import org.junit.Assert.*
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
class DocxImageOrderRegressionTest {
    @Test fun imageInFirstQuestionStaysThereWhenQuestionsShareAParagraph() {
        withDocx("""<w:r><w:t>1. 第一题看图。</w:t>$drawing<w:br/><w:t>A. 甲</w:t><w:br/><w:t>B. 乙</w:t><w:br/><w:t>答案：A</w:t><w:br/><w:t>2. 第二题无图。</w:t><w:br/><w:t>A. 甲</w:t><w:br/><w:t>B. 乙</w:t><w:br/><w:t>答案：B</w:t></w:r>""") { content ->
            val bound = QuestionImageBinder.attach(QuizImportParser.parseStandardText(content.text), content.images)
            assertEquals(2, bound.questions.size)
            assertEquals(1, bound.questions[0].images.size)
            assertTrue(bound.questions[1].images.isEmpty())
            assertEquals(listOf("A"), bound.questions[0].answer)
            assertEquals(listOf("B"), bound.questions[1].answer)
        }
    }

    @Test fun imageInsideAnOptionKeepsItsPositionBeforeTheAnswer() {
        withDocx("""<w:r><w:t>1. 选择图形。</w:t><w:br/><w:t>A. 图甲</w:t>$drawing<w:t>图甲结束</w:t><w:br/><w:t>B. 图乙</w:t><w:br/><w:t>答案：A</w:t></w:r>""") { content ->
            val marker = content.images.single().marker
            assertTrue(content.text.indexOf(marker) in (content.text.indexOf("图甲") + 1) until content.text.indexOf("图甲结束"))
            val bound = QuestionImageBinder.attach(QuizImportParser.parseStandardText(content.text), content.images)
            assertEquals(1, bound.questions.single().images.size)
            assertEquals(listOf("A"), bound.questions.single().answer)
            assertFalse(bound.questions.single().options.any { QuestionImageMarker.contains(it.text) })
        }
    }

    @Test fun imagesDoNotMovePastAnalysisOrLoseOmmlAndScriptText() {
        val formula = """<m:oMath><m:sSup><m:e><m:r><m:t>x</m:t></m:r></m:e><m:sup><m:r><m:t>2</m:t></m:r></m:sup></m:sSup></m:oMath>"""
        withDocx("""<w:r><w:t>1. 计算</w:t></w:r>$formula<w:r><w:t>，见图</w:t>$drawing<w:br/><w:t>答案：A</w:t><w:br/><w:t>解析：公式说明</w:t></w:r>""") { content ->
            assertTrue(content.text.contains("x²"))
            assertTrue(content.text.indexOf(content.images.single().marker) < content.text.indexOf("答案"))
            assertTrue(content.text.contains("解析:公式说明"))
        }
    }

    @Test fun imageAfterAnAnswerRetainsItsOriginalPosition() {
        withDocx("""<w:r><w:t>1. 参考图。</w:t><w:br/><w:t>答案：参考内容</w:t>$drawing<w:br/><w:t>解析：说明</w:t></w:r>""") { content ->
            val imagePosition = content.text.indexOf(content.images.single().marker)
            assertTrue(imagePosition > content.text.indexOf("参考内容"))
            assertTrue(imagePosition < content.text.indexOf("解析"))
        }
    }

    @Test fun assetImporterRejectsWorkbookAboveZipEntryLimit() {
        val result = QuestionImportAssetExtractor.decodeDetailed(RuntimeEnvironment.getApplication(), workbookWithParts(495), "two-sheets.xlsx")
        assertTrue(result is QuestionImportAssetExtractor.DecodeResult.Failure)
    }

    @Test fun relationshipAttributesCanAppearInAnyOrder() {
        withDocx(
            """<w:r><w:t>1. 看图。</w:t>$drawing<w:br/><w:t>答案：A</w:t></w:r>""",
            """<Relationships><Relationship Target="media/image.png" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Id="image1"/></Relationships>"""
        ) { content ->
            assertEquals(1, content.images.size)
            assertTrue(content.text.contains(content.images.single().marker))
        }
    }

    @Test fun relationshipElementsMayUseANamespacePrefix() {
        withDocx(
            """<w:r><w:t>1. 看图。</w:t>$drawing<w:br/><w:t>答案：A</w:t></w:r>""",
            """<rel:Relationships xmlns:rel="http://schemas.openxmlformats.org/package/2006/relationships"><rel:Relationship Target="media/image.png" Id="image1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image"/></rel:Relationships>"""
        ) { content ->
            assertEquals(1, content.images.size)
            assertTrue(content.text.contains(content.images.single().marker))
        }
    }

    private fun withDocx(
        paragraph: String,
        relationships: String = """<Relationships><Relationship Id="image1" Target="media/image.png"/></Relationships>""",
        block: (ImportedContent) -> Unit
    ) {
        val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        val png = try { ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray() }
        finally { bitmap.recycle() }
        val xml = """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:m="http://schemas.openxmlformats.org/officeDocument/2006/math" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"><w:body><w:p>$paragraph</w:p></w:body></w:document>"""
        val parts = linkedMapOf(
            "word/document.xml" to xml.toByteArray(Charsets.UTF_8),
            "word/_rels/document.xml.rels" to relationships.toByteArray(Charsets.UTF_8),
            "word/media/image.png" to png
        )
        val bytes = ByteArrayOutputStream().use { output ->
            ZipOutputStream(output).use { zip -> parts.forEach { (name, data) ->
                zip.putNextEntry(ZipEntry(name)); zip.write(data); zip.closeEntry()
            } }
            output.toByteArray()
        }
        val result = QuestionImportAssetExtractor.decodeDetailed(RuntimeEnvironment.getApplication(), bytes, "questions.docx")
        assertTrue(result is QuestionImportAssetExtractor.DecodeResult.Success)
        val content = (result as QuestionImportAssetExtractor.DecodeResult.Success).content
        try { block(content) } finally { content.images.map { File(it.image.localPath).parentFile }.distinct().forEach { it?.deleteRecursively() } }
    }

    private val drawing = """<w:drawing><a:blip r:embed="image1"/></w:drawing>"""
}
