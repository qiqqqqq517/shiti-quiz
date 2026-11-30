package com.shiti.quiz.importer.parser

import java.nio.charset.Charset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals

class TextDecodingRegressionTest {
    @Test
    fun literalReplacementCharactersInValidUtf8CsvRemainLiteralUnicode() {
        val csv = "题干,答案\n符号 \uFFFD 的名称是什么？,替换字符 \uFFFD"

        assertEquals(csv, decode(csv.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun literalReplacementCharactersSurviveDecodingAndQuestionParsing() {
        val csv = "题号,题型,题干,答案,解析\n" +
            "1,简答题,解释 \uFFFD 和 😀,字符 \uFFFD 本身,并非解码失败 \uFFFD"

        val question = QuizImportParser.parseStandardText(decode(csv.toByteArray(Charsets.UTF_8))).questions.single()

        assertEquals("解释 \uFFFD 和 😀", question.question)
        assertEquals(listOf("字符 \uFFFD 本身"), question.answer)
        assertEquals("并非解码失败 \uFFFD", question.analysis)
    }

    @Test
    fun plainTextWithLiteralReplacementCharactersStillUsesUtf8BeforeNormalization() {
        val text = "1. 简答题:解释 \uFFFD 字符。\n答案:保留 \uFFFD。"

        assertEquals(text, decode(text.toByteArray(Charsets.UTF_8), "fixture.txt"))
    }

    @Test
    fun utf8BomIsRemovedWithoutMisclassifyingLiteralReplacementCharacters() {
        val csv = "题干,答案\n字符 \uFFFD,保留 \uFFFD"
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + csv.toByteArray(Charsets.UTF_8)

        assertEquals(csv, decode(bytes))
    }

    @Test
    fun legalUtf8CodePointBoundariesAndSupplementaryCharactersRemainUnchanged() {
        val boundaryText = "\u0000\u007F\u0080\u07FF\u0800\uD7FF\uE000\uFFFD\uFFFF\uD800\uDC00\uDBFF\uDFFF"
        val csv = "题干,答案\n边界$boundaryText,é中文😀"

        assertEquals(csv, decode(csv.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun gbkChineseCsvKeepsTheExistingGb18030Fallback() {
        val csv = "题号,题型,题干,答案,解析\n1,简答题,你好世界,保留中文,兼容旧题库"
        val bytes = csv.toByteArray(Charset.forName("GBK"))

        assertEquals(csv, decode(bytes))
        assertEquals(listOf("保留中文"), QuizImportParser.parseStandardText(decode(bytes)).questions.single().answer)
    }

    @Test
    fun gb18030FourByteCharactersRemainSupported() {
        val csv = "题干,答案\n扩展字符𠀀,保留😀"

        assertEquals(csv, decode(csv.toByteArray(Charset.forName("GB18030"))))
    }

    @Test
    fun malformedUtf8SequencesUseTheLegacyFallbackInsteadOfLenientUtf8Replacement() {
        val malformed = listOf(
            "overlong two byte" to byteArrayOf(0xC0.toByte(), 0xAF.toByte()),
            "overlong three byte" to byteArrayOf(0xE0.toByte(), 0x80.toByte(), 0xAF.toByte()),
            "encoded surrogate" to byteArrayOf(0xED.toByte(), 0xA0.toByte(), 0x80.toByte()),
            "above U+10FFFF" to byteArrayOf(0xF4.toByte(), 0x90.toByte(), 0x80.toByte(), 0x80.toByte()),
            "invalid leading byte" to byteArrayOf(0xF5.toByte(), 0x80.toByte(), 0x80.toByte(), 0x80.toByte()),
            "isolated continuations" to byteArrayOf(0xA0.toByte(), 0xA1.toByte()),
            "truncated sequence" to byteArrayOf(0xE4.toByte(), 0xB8.toByte()),
            "invalid continuation" to byteArrayOf(0xC2.toByte(), 0x41),
        )
        for ((label, invalidBytes) in malformed) {
            val bytes = "question,answer\nfixture,".toByteArray(Charsets.US_ASCII) + invalidBytes
            val expectedLegacy = bytes.toString(Charset.forName("GB18030"))
            val lenientUtf8 = bytes.toString(Charsets.UTF_8)

            assertNotEquals(lenientUtf8, expectedLegacy, "The $label fixture must distinguish UTF-8 from legacy decoding")
            assertEquals(expectedLegacy, decode(bytes), label)
        }
    }

    @Test
    fun asciiAndEmptyInputsKeepTheirExistingBehavior() {
        assertEquals("question,answer\nASCII,value", decode("question,answer\nASCII,value".toByteArray(Charsets.US_ASCII)))
        assertEquals("", decode(byteArrayOf()))
    }

    private fun decode(bytes: ByteArray, fileName: String = "fixture.csv"): String =
        assertIs<TextImportDecoder.DecodeResult.Success>(TextImportDecoder.decodeDetailed(bytes, fileName)).text
}
