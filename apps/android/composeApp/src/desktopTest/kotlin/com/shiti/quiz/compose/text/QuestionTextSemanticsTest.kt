package com.shiti.quiz.compose.text

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.shiti.quiz.core.text.LatexDisplayFormatter
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertTrue

class QuestionTextSemanticsTest {
    @get:Rule
    val ui = createComposeRule()

    @Test
    fun aLongDisplayFormulaFitsTheColumnAndRetainsReadableSemantics() {
        val source = "结果：\\[a+b+c+d+e+f+g+h+i+j+k+l+m+n+o+p=q\\]"
        ui.setContent {
            MaterialTheme {
                Box(Modifier.width(100.dp)) { QuestionText(source) }
            }
        }
        val formula = ui.onNodeWithText(LatexDisplayFormatter.format(source))
        formula.assertExists()
        val node = formula.fetchSemanticsNode()
        assertTrue(node.boundsInRoot.width <= 100f * ui.density.density + 1f)
    }

    @Test
    fun unrecognizedFormulasStillExposeTheirText() {
        val source = "公式：\\(\\unsupportedShitiCommand{x}\\)"
        ui.setContent { MaterialTheme { QuestionText(source) } }
        ui.onNodeWithText(LatexDisplayFormatter.format(source)).assertExists()
    }
}
