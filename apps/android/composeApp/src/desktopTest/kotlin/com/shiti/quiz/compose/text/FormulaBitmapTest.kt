package com.shiti.quiz.compose.text

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import com.shiti.quiz.core.text.LatexSegment
import com.shiti.quiz.core.text.LatexSegmenter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FormulaBitmapTest {
    @Test
    fun fractionsIntegralsAndMatricesRenderAsTransparentBitmaps() {
        for (formula in listOf("\\frac{1}{2}+x^2", "\\int_0^1 x\\,dx", "\\begin{pmatrix}a&b\\\\c&d\\end{pmatrix}")) {
            val bitmap = assertNotNull(renderFormulaBitmap(formula, true, 24f, Color.Black.toArgb()), formula)
            assertTrue(bitmap.widthPx in 1..4096)
            assertTrue(bitmap.heightPx in 1..2048)
            val pixels = bitmap.image.toPixelMap()
            val alphas = (0 until pixels.height).flatMap { y -> (0 until pixels.width).map { x -> pixels[x, y].alpha } }
            assertTrue(alphas.any { it > 0f }, "Formula must contain painted pixels")
            assertTrue(alphas.any { it == 0f }, "Formula background must remain transparent")
        }
    }

    @Test
    fun fontSizeAndForegroundAreAppliedToEachRender() {
        val small = assertNotNull(renderFormulaBitmap("x^2+1", false, 12f, Color.Red.toArgb()))
        val large = assertNotNull(renderFormulaBitmap("x^2+1", false, 30f, Color.Blue.toArgb()))
        assertTrue(large.widthPx > small.widthPx)
        assertTrue(large.heightPx > small.heightPx)
        for ((bitmap, red) in listOf(small to true, large to false)) {
            val pixels = bitmap.image.toPixelMap()
            val ink = (0 until pixels.height).flatMap { y -> (0 until pixels.width).map { x -> pixels[x, y] } }
                .filter { it.alpha > 0.5f }
            assertTrue(ink.isNotEmpty())
            assertTrue(ink.all { if (red) it.red > 0.9f && it.blue < 0.1f else it.blue > 0.9f && it.red < 0.1f })
        }
    }

    @Test
    fun invalidOrUnsupportedFormulasChooseTheTextFallback() {
        for (formula in listOf("\\unknownShitiCommand{1}", "\\frac{1}{", "{a}".repeat(1500),
            "\\rule{10000pt}{10000pt}", "{".repeat(65) + "x" + "}".repeat(65))) {
            assertNull(renderFormulaBitmap(formula, false, 18f, Color.Black.toArgb()), formula.take(80))
        }
        for (size in listOf(Float.NaN, Float.POSITIVE_INFINITY, 0f, 1000f)) {
            assertNull(renderFormulaBitmap("x", false, size, Color.Black.toArgb()))
        }
    }

    @Test
    fun contentLoadingAndGlobalMacroCommandsCannotChangeSubsequentQuestions() {
        for (formula in listOf("\\includegraphics{test.png}", "\\newcommand{\\shiti}{x}",
            "\\renewenvironment{array}{x}{x}", "\\definecolor{red}{rgb}{0,0,1}",
            "\\DeclareMathOperator{\\shiti}{x}", "\\DeclareMathSizes{1}{2}{3}{4}",
            "\\jlmXML{test.xml}", "\\jlmDynamic{test}")) {
            assertNull(renderFormulaBitmap(formula, true, 18f, Color.Black.toArgb()), formula)
        }
        assertNotNull(renderFormulaBitmap("\\frac{a}{b}", false, 18f, Color.Black.toArgb()))
    }

    @Test
    fun formulaSegmentationKeepsInlineAndDisplayOrderAndLeavesCodeUntouched() {
        val segments = LatexSegmenter.split("前文 \\(x^2\\) 中间 \\[\\frac{a}{b}\\] 后文 `${'$'}code${'$'}`")
        val paragraphs = formulaParagraphs(segments)
        assertEquals(3, paragraphs.size)
        assertTrue(paragraphs[0].any { it is LatexSegment.Math && !it.display })
        assertTrue(paragraphs[1].single() is LatexSegment.Math)
        assertTrue(paragraphs[2].single() is LatexSegment.PlainText)
        assertEquals(2, segments.count { it is LatexSegment.Math })
    }
}
