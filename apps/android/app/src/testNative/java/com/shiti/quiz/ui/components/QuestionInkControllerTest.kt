package com.shiti.quiz.ui.components

import androidx.compose.ui.geometry.Offset
import com.shiti.quiz.importer.model.InkPoint
import com.shiti.quiz.importer.model.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionInkControllerTest {
    @Test
    fun disposingThePreviousQuestionKeepsItsOwnSaveTarget() {
        val saved = mutableListOf<String>()
        val first = QuestionInkController(listOf(InkStroke(points = listOf(InkPoint(0.1f, 2f))))) { saved += "A"; true }
        first.clear()
        val second = QuestionInkController(emptyList()) { saved += "B"; true }
        second.updateSaveCallback { saved += "B updated"; true }

        assertTrue(first.flush())
        assertEquals(listOf("A"), saved)
    }

    @Test
    fun updatingTheSameQuestionUsesItsLatestSaveCallback() {
        val saved = mutableListOf<String>()
        val controller = QuestionInkController(listOf(InkStroke(points = listOf(InkPoint(0.1f, 2f))))) { saved += "old"; true }
        controller.clear()
        controller.updateSaveCallback { saved += "updated"; true }

        assertTrue(controller.flush())
        assertEquals(listOf("updated"), saved)
    }

    @Test
    fun anotherRegionCannotTakeOverAnActiveStroke() {
        val controller = QuestionInkController(emptyList()) { true }
        controller.changeEnabled(true)

        assertTrue(controller.begin(Offset(10f, 10f), 100, 100, 1f, false, "stem"))
        assertFalse(controller.begin(Offset(20f, 20f), 100, 100, 1f, false, "scratch"))
        controller.move(Offset(30f, 30f), 100, 100, 1f, "scratch")
        controller.finish("scratch")
        assertTrue(controller.strokes.isEmpty())

        controller.move(Offset(40f, 40f), 100, 100, 1f, "stem")
        controller.finish("stem")
        assertEquals(1, controller.strokes.size)
        assertEquals("stem", controller.strokes.single().anchor)
        assertEquals(2, controller.strokes.single().points.size)
    }
}
