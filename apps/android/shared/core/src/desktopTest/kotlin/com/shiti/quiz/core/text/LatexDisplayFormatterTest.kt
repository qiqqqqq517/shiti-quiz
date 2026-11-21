package com.shiti.quiz.core.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LatexDisplayFormatterTest {
    @Test
    fun formatsPhoneMathFragmentsWithoutChangingTheStoredText() {
        val source = "求 \\(\\frac{1}{2}+x^{2}\\leq\\sqrt{9}\\)"
        val formatted = LatexDisplayFormatter.format(source)
        assertTrue(formatted.contains("1/2"))
        assertTrue(formatted.contains("x²"))
        assertTrue(formatted.contains("≤"))
        assertTrue(formatted.contains("√(9)"))
        assertFalse(formatted.contains("\\frac"))
        assertTrue(source.contains("\\frac"))
    }

    @Test
    fun codeExamplesKeepTheirEscapesAndIndentation() {
        val source = "```python\n    print(r'\\frac{1}{2}')\n```"
        assertEquals(source, LatexDisplayFormatter.format(source))
        val indented = "    if (x <= 2) {\n        print(\"a_b\")\n    }"
        assertEquals(indented, LatexDisplayFormatter.format(indented))
    }
}
