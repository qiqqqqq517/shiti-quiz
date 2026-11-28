package com.shiti.quiz.importer.parser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * DOCX 基础解码的快速单元测试。
 *
 * 其余文本解析场景由 test/native-parser-regression 的外部回归覆盖；这里只保留
 * Word 文档解码这一条 —— 外部回归的样例都是纯文本，不经过 TextImportDecoder。
 */
class TextImportDecoderTest {
    @Test
    fun `malformed pdf magic is rejected instead of decoded as text`() {
        val bytes = "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n%%EOF".toByteArray(Charsets.UTF_8)

        val result = TextImportDecoder.decodeDetailed(bytes, "renamed.dat")

        assertFalse("PDF 二进制不能作为普通文本导入", result is TextImportDecoder.DecodeResult.Success)
        assertTrue(result is TextImportDecoder.DecodeResult.Failure)
        val message = (result as TextImportDecoder.DecodeResult.Failure).userMessage
        assertTrue(message, message.contains("PDF"))
        assertTrue(message, message.contains("损坏") || message.contains("无法读取"))
    }

    @Test
    fun `plain txt json and csv remain ordinary text`() {
        val txt = TextImportDecoder.decodeDetailed("普通题库文本".toByteArray(), "题库.txt")
        val json = TextImportDecoder.decodeDetailed("""{"questions":[]}""".toByteArray(), "题库.json")
        val csv = TextImportDecoder.decodeDetailed("题目,答案\n示例,A".toByteArray(), "题库.csv")

        assertTrue(txt is TextImportDecoder.DecodeResult.Success)
        assertTrue(json is TextImportDecoder.DecodeResult.Success)
        assertTrue(csv is TextImportDecoder.DecodeResult.Success)
    }

    @Test
    fun `docx decoder should extract readable text from word xml`() {
        val xml = """
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p><w:r><w:t>1. 安全帽的主要作用是（A）</w:t></w:r></w:p>
                <w:p><w:r><w:t>A. 保护头部</w:t></w:r></w:p>
                <w:p><w:r><w:t>答案：A</w:t></w:r></w:p>
              </w:body>
            </w:document>
        """.trimIndent()

        val docxBytes = ByteArrayOutputStream().use { output ->
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry("word/document.xml"))
                zip.write(xml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            output.toByteArray()
        }

        val text = TextImportDecoder.decode(docxBytes, "sample.docx")

        assertTrue(text?.contains("安全帽的主要作用") == true)
        assertTrue(text?.contains("答案:A") == true)
    }
}
