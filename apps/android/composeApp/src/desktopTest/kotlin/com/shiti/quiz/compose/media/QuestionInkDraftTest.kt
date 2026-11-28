package com.shiti.quiz.compose.media

import com.shiti.quiz.importer.model.InkGeometry
import com.shiti.quiz.importer.model.InkPoint
import com.shiti.quiz.importer.model.InkStroke
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class QuestionInkDraftTest {
    @Test
    fun phoneWholeCardCoordinatesSurviveDesktopEditingAndPersistence() {
        val original = InkStroke(anchor = "", referenceHeightDp = 800f,
            points = listOf(InkPoint(0.25f, 120f), InkPoint(0.75f, 200f)))
        val unrelated = InkStroke(anchor = "option:A", referenceHeightDp = 60f,
            points = listOf(InkPoint(0.5f, 30f)))
        val desktop = QuestionInkDraft(listOf(original, unrelated))
        // A wider, high-density desktop canvas keeps normalized x and absolute dp y.
        assertTrue(desktop.begin("", 600f, 600f, 1200f, 1600f, 2f))
        desktop.append(900f, 800f)
        desktop.finish()
        assertEquals(listOf(original, unrelated), desktop.strokes.take(2))
        assertEquals(listOf(InkPoint(0.5f, 300f), InkPoint(0.75f, 400f)), desktop.strokes.last().points)
        assertEquals(800f, desktop.strokes.last().referenceHeightDp)
        val bank = com.shiti.quiz.importer.model.Question(id = "ink", type = com.shiti.quiz.importer.model.QuestionType.SHORT,
            question = "题干", inkStrokes = desktop.strokes)
        val driver = app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver(app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver.IN_MEMORY)
        com.shiti.quiz.data.QuizDatabase.Schema.create(driver)
        try {
            val store = com.shiti.quiz.data.QuestionBankStore(com.shiti.quiz.data.DatabaseFactory.create(driver))
            store.replaceBank("bank", "题库", "未分组", listOf(bank))
            val roundTrip = store.bankQuestions("bank").single().inkStrokes
            assertEquals(desktop.strokes, roundTrip)
            val reopened = QuestionInkDraft(roundTrip)
            // Erasing at the original point removes only that complete whole-card stroke.
            assertTrue(reopened.begin("", 300f, 240f, 1200f, 1600f, 2f, tool = "eraser"))
            reopened.finish()
            assertEquals(listOf(unrelated, desktop.strokes.last()), reopened.strokes)
            reopened.undo()
            assertEquals(roundTrip, reopened.strokes)
        } finally { driver.close() }
    }

    @Test
    fun wholeCardInkCanBeWrittenErasedAndUndoneWithoutChangingOtherRegions() {
        val existing = InkStroke(anchor = "stem", referenceHeightDp = 100f, points = listOf(InkPoint(0.5f, 50f)))
        val draft = QuestionInkDraft(listOf(existing))
        assertTrue(draft.begin("", 50f, 50f, 100f, 100f, 1f))
        draft.finish()
        assertEquals("", draft.strokes.last().anchor)
        assertEquals(100f, draft.strokes.last().referenceHeightDp)
        draft.markSaved()
        assertTrue(draft.begin("", 50f, 50f, 100f, 100f, 1f, tool = "eraser"))
        draft.finish()
        assertEquals(listOf(existing), draft.strokes)
        assertTrue(draft.dirty)
        draft.undo()
        assertEquals(2, draft.strokes.size)
    }

    @Test
    fun cancelledEraseKeepsTheOriginalDrawingAndDoesNotMarkItDirty() {
        val existing = InkStroke(points = listOf(InkPoint(0.5f, 50f)))
        val draft = QuestionInkDraft(listOf(existing))
        draft.begin("", 50f, 50f, 100f, 100f, 1f, tool = "eraser")
        draft.cancel()
        assertEquals(listOf(existing), draft.strokes)
        assertFalse(draft.dirty)
        assertFalse(draft.canUndo)
    }

    @Test
    fun failedSaveSurvivesSwitchingQuestionsAndCanBeRetried() {
        val drafts = QuestionInkDraftCache()
        val original = emptyList<InkStroke>()
        val first = drafts.get("bank", "first", original)
        first.begin("scratch", 10f, 10f, 100f, 100f, 1f)
        first.finish()
        first.saveFailed("磁盘写入失败")
        val pendingStrokes = first.strokes
        drafts.get("bank", "second", emptyList())
        val returned = drafts.get("bank", "first", original)
        assertSame(first, returned)
        assertEquals(pendingStrokes, returned.strokes)
        assertEquals("磁盘写入失败", returned.warning)
        assertTrue(returned.dirty)
        returned.markSaved()
        assertFalse(returned.dirty)
        assertTrue(returned.warning.isEmpty())
    }

    @Test
    fun cachedDraftsAreIsolatedByBankAndByLearningSession() {
        val drafts = QuestionInkDraftCache()
        val first = drafts.get("one", "same-id", emptyList())
        first.begin("stem", 10f, 10f, 100f, 100f, 1f)
        first.finish()
        first.saveFailed("尚未保存")
        val otherBank = drafts.get("two", "same-id", emptyList())
        val newSession = QuestionInkDraftCache().get("one", "same-id", emptyList())
        assertNotSame(first, otherBank)
        assertNotSame(first, newSession)
        assertTrue(otherBank.strokes.isEmpty())
        assertTrue(newSession.strokes.isEmpty())
        assertFalse(otherBank.dirty)
    }

    @Test
    fun writingUsesNormalizedCoordinatesAndReferenceHeight() {
        val draft = QuestionInkDraft(emptyList())
        assertTrue(draft.begin("option:A", -10f, 20f, 400f, 200f, 2f))
        draft.append(450f, 250f)
        draft.finish()
        val stroke = draft.strokes.single()
        assertEquals("option:A", stroke.anchor)
        assertEquals(100f, stroke.referenceHeightDp)
        assertEquals(InkPoint(0f, 10f), stroke.points.first())
        assertEquals(InkPoint(1f, 100f), stroke.points.last())
        assertTrue(InkGeometry.withinLimits(draft.strokes))
        assertTrue(draft.dirty)
    }

    @Test
    fun cancellationDoesNotCommitPartialStroke() {
        val original = InkStroke(points = listOf(InkPoint(0.5f, 30f)))
        val draft = QuestionInkDraft(listOf(original))
        draft.begin("scratch", 20f, 20f, 100f, 100f, 1f)
        draft.append(40f, 40f)
        draft.cancel()
        assertEquals(listOf(original), draft.strokes)
        assertFalse(draft.dirty)
        assertFalse(draft.canUndo)
    }

    @Test
    fun clearAndUndoPreserveLegacyAndOtherAnchorStrokes() {
        val legacy = InkStroke(points = listOf(InkPoint(0.5f, 30f)))
        val image = legacy.copy(anchor = "images", referenceHeightDp = 200f)
        val draft = QuestionInkDraft(listOf(legacy, image))
        draft.clear()
        assertTrue(draft.strokes.isEmpty())
        draft.undo()
        assertEquals(listOf(legacy, image), draft.strokes)
    }

    @Test
    fun oldLargeDrawingsAreRetainedButCannotGrowPastNewWritingCap() {
        val full = InkStroke(points = List(1200) { InkPoint(0.5f, it.toFloat()) })
        val old = List(67) { full }
        val draft = QuestionInkDraft(old)
        assertFalse(draft.begin("scratch", 0f, 0f, 100f, 100f, 1f))
        assertEquals(old, draft.strokes)
        assertTrue(draft.warning.isNotBlank())
    }

    @Test
    fun pointAndStrokeLimitsBoundNewWriting() {
        val draft = QuestionInkDraft(emptyList())
        draft.begin("scratch", 0f, 0f, 2000f, 2000f, 1f)
        repeat(1500) { draft.append(it.toFloat(), it.toFloat()) }
        draft.finish()
        assertEquals(InkGeometry.MAX_POINTS_PER_STROKE, draft.strokes.single().points.size)
        val capped = QuestionInkDraft(List(600) { draft.strokes.single().copy(points = listOf(InkPoint(0f, 0f))) })
        assertFalse(capped.begin("scratch", 0f, 0f, 100f, 100f, 1f))
        assertEquals(600, capped.strokes.size)
    }
}
