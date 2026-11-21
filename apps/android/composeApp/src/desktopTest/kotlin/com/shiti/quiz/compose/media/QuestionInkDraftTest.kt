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
