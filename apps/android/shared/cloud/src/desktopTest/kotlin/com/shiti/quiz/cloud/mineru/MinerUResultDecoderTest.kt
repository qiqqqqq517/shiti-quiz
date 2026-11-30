package com.shiti.quiz.cloud.mineru

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MinerUResultDecoderTest {
    @Test fun preservesStandaloneUnderscoresAsQuestionBlanks() {
        val value = "1. 填空\n____\n答案：A"
        assertEquals(value, MinerUResultDecoder.decodeMarkdown(value).importText)
    }

    @Test fun stillRemovesMarkdownHorizontalRules() {
        val decoded = MinerUResultDecoder.decodeMarkdown("1. 题目\n---\n***\n_ _ _\n答案：A")
        assertEquals("1. 题目\n答案：A", decoded.importText)
    }

    @Test fun preservesOperatorsAndMarkdownSyntaxInsideFencedCode() {
        val code = "```python\nx = 2**3\n- value\n# comment\n> value\n---\n![](missing.png)\n```"
        val decoded = MinerUResultDecoder.decodeMarkdown("# 题目\n**正文**\n$code\n- 说明")
        assertTrue(decoded.importText.contains(code))
        assertTrue(decoded.importText.startsWith("题目\n正文\n"))
        assertTrue(decoded.importText.endsWith("说明"))
        assertFalse(decoded.hasImageReferences)
    }

    @Test fun preservesInlineCodeAndLongerOrTildeFences() {
        val code = "``a`b ** c ![](inline.png)``"
        val fenced = "~~~~text\n**literal**\n~~~~~"
        val decoded = MinerUResultDecoder.decodeMarkdown("**题目**：$code\n$fenced")
        assertEquals("题目：$code\n$fenced", decoded.importText)
        assertFalse(decoded.hasImageReferences)
    }

    @Test fun operatorAfterInlineCodeIsNotMistakenForAListAtLineStart() {
        val value = "求值 `2**3` + value，保留 `a` - b。"
        assertEquals(value, MinerUResultDecoder.decodeMarkdown(value).importText)
    }

    @Test fun preciseZipDoesNotResolveMarkdownImagesInsideCode() {
        val code = "```markdown\n![](images/missing.png)\n```"
        withZip(listOf("full.md" to "1. 原样写出：\n$code")) { file ->
            val decoded = MinerUResultDecoder.decodePreciseZip(file, imageSaver = { _, _, _ -> error("测试不应写图片") })
            assertTrue(decoded.importText.contains(code))
            assertFalse(decoded.hasImageReferences)
            assertTrue(decoded.notes.isEmpty())
        }
    }

    @Test fun preservesBlankMarkersAndCodeBlocks() {
        val value = "# 填空题\r\n1. 写入____。\r\n答案：文本\r\n```bash\r\nvalue=\u0024((a + b))\r\ncmd1 || cmd2\r\n```"
        val decoded = MinerUResultDecoder.decodeMarkdown(value)
        assertTrue(decoded.importText.contains("____"))
        assertTrue(decoded.importText.contains("```bash\nvalue="))
        assertTrue(decoded.importText.contains("cmd1 || cmd2\n```"))
        assertFalse(decoded.importText.contains('\r'))
    }

    @Test fun freeResultKeepsMissingImageNotice() {
        val decoded = MinerUResultDecoder.decodeMarkdown("1. 看图作答。\n![图表](images/test.jpg)\n答案：A")
        assertTrue(decoded.hasImageReferences)
        assertTrue(decoded.importText.contains("【图片位置：图表】"))
    }

    @Test fun rejectsUnsafeEntryEvenAfterMarkdown() {
        withZip(listOf("full.md" to "1. 正文", "../evil.txt" to "恶意路径")) { file ->
            assertThrows(IllegalArgumentException::class.java) { MinerUResultDecoder.decodePreciseZip(file, imageSaver = { _, _, _ -> error("测试不应写图片") }) }
        }
    }

    @Test fun keepsValidTextFromNestedResultDirectory() {
        withZip(listOf("result/full.md" to "# 单选题\n1. 题目\nA. 内容\nB. 内容\n答案：A")) { file ->
            val decoded = MinerUResultDecoder.decodePreciseZip(file, imageSaver = { _, _, _ -> error("测试不应写图片") })
            assertTrue(decoded.importText.startsWith("单选题"))
            assertTrue(decoded.images.isEmpty())
        }
    }

    @Test fun countsDirectoryPayloadTowardUnpackedTotal() {
        withZipBytes(listOf(
            "padding/" to ByteArray(64) { 1 },
            "full.md" to "1. 正文".toByteArray(Charsets.UTF_8)
        )) { file ->
            assertThrows(IllegalArgumentException::class.java) {
                MinerUResultDecoder.decodePreciseZip(file, imageSaver = { _, _, _ -> error("测试不应写图片") }, maxTotalBytes = 16)
            }
        }
    }

    @Test fun acceptsEmptyDirectoryWithinUnpackedTotal() {
        withZipBytes(listOf(
            "result/" to ByteArray(0),
            "result/full.md" to "1. 正文".toByteArray(Charsets.UTF_8)
        )) { file ->
            val decoded = MinerUResultDecoder.decodePreciseZip(file, imageSaver = { _, _, _ -> error("测试不应写图片") }, maxTotalBytes = 64)
            assertTrue(decoded.importText.contains("正文"))
        }
    }

    private fun withZip(entries: List<Pair<String, String>>, block: (File) -> Unit) {
        withZipBytes(entries.map { (name, text) -> name to text.toByteArray(Charsets.UTF_8) }, block)
    }

    private fun withZipBytes(entries: List<Pair<String, ByteArray>>, block: (File) -> Unit) {
        val dir = kotlin.io.path.createTempDirectory("mineru-test").toFile()
        try {
            val file = File(dir, "result.zip")
            ZipOutputStream(file.outputStream()).use { zip -> entries.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name)); zip.write(text); zip.closeEntry()
            } }
            block(file)
        } finally { dir.deleteRecursively() }
    }
}
