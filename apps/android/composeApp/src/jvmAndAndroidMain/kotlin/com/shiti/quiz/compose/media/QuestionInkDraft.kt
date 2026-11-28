package com.shiti.quiz.compose.media

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.shiti.quiz.importer.model.InkGeometry
import com.shiti.quiz.importer.model.InkPoint
import com.shiti.quiz.importer.model.InkStroke
import kotlin.math.hypot
import kotlin.math.roundToInt

internal val LocalQuestionInkDraft = staticCompositionLocalOf<QuestionInkDraft?> { null }

/** 生命周期跟随单次学习会话，切题时保留未保存的笔迹和撤销历史。 */
internal class QuestionInkDraftCache {
    private val drafts = mutableMapOf<Pair<String, String>, QuestionInkDraft>()

    fun get(bankId: String, questionId: String, initial: List<InkStroke>): QuestionInkDraft =
        drafts.getOrPut(bankId to questionId) { QuestionInkDraft(initial) }.also { it.sync(initial) }

    /** 完成学习前仍待写入题库的笔迹，按题库与题目 ID 定位。 */
    fun dirtyDrafts(): Map<Pair<String, String>, QuestionInkDraft> = drafts.filterValues { it.dirty }
}

/** 草稿保存前不修改原题；历史有效笔迹不会因为新写入限额被截断。 */
internal class QuestionInkDraft(initial: List<InkStroke>) {
    var strokes by mutableStateOf(initial)
        private set
    var pending by mutableStateOf<InkStroke?>(null)
        private set
    var dirty by mutableStateOf(false)
        private set
    var warning by mutableStateOf("")
        private set
    private var history = emptyList<List<InkStroke>>()
    private var regionWidthPx = 1f
    private var regionHeightPx = 1f
    private var regionDensity = 1f
    private var eraseAnchor: String? = null
    private var eraseStart: List<InkStroke>? = null
    private var eraseHeightPx = 1f
    val canUndo: Boolean get() = history.isNotEmpty()

    fun sync(initial: List<InkStroke>) {
        if (!dirty && pending == null && eraseStart == null && initial != strokes) {
            strokes = initial
            history = emptyList()
        }
    }

    fun begin(
        anchor: String, xPx: Float, yPx: Float, widthPx: Float, heightPx: Float, density: Float,
        tool: String = "pen", argb: Long = 0xFF2855B1L, widthDp: Float = 2.6f
    ): Boolean {
        if (pending != null || eraseStart != null || !InkGeometry.validAnchor(anchor)) return false
        if (tool == "eraser") {
            if (!widthPx.isFinite() || !heightPx.isFinite() || !density.isFinite() || widthPx <= 0f || heightPx <= 0f || density <= 0f) return false
            regionWidthPx = widthPx; regionHeightPx = heightPx; regionDensity = density
            eraseAnchor = anchor; eraseStart = strokes; eraseHeightPx = heightPx
            eraseAt(xPx, yPx)
            return true
        }
        if (strokes.size >= InkGeometry.MAX_STROKES || strokes.sumOf { it.points.size } >= InkGeometry.MAX_NEW_DRAW_POINTS) {
            warning = "本题笔迹已达新写入容量上限，请撤销或清空部分内容后继续。"
            return false
        }
        if (!widthPx.isFinite() || !heightPx.isFinite() || !density.isFinite() || widthPx <= 0f || heightPx <= 0f || density <= 0f) return false
        regionWidthPx = widthPx
        regionHeightPx = heightPx
        regionDensity = density
        pending = InkStroke(tool, argb, widthDp.coerceIn(0.5f, 32f), listOf(point(xPx, yPx)), anchor,
            (heightPx / density).coerceIn(1f, 20000f))
        warning = ""
        return true
    }

    fun append(xPx: Float, yPx: Float) {
        if (eraseStart != null) { eraseAt(xPx, yPx); return }
        val active = pending ?: return
        val total = strokes.sumOf { it.points.size }
        if (active.points.size >= InkGeometry.MAX_POINTS_PER_STROKE || total + active.points.size >= InkGeometry.MAX_NEW_DRAW_POINTS) {
            warning = "本笔已达点数上限，请抬笔后继续；总容量不足时需先清理笔迹。"
            return
        }
        val next = point(xPx, yPx)
        val previous = active.points.last()
        if (hypot((next.x - previous.x) * regionWidthPx / regionDensity, next.yDp - previous.yDp) >= 1f) {
            pending = active.copy(points = active.points + next)
        }
    }

    fun finish() {
        eraseStart?.let { before ->
            eraseStart = null; eraseAnchor = null
            if (strokes != before) {
                history = (history + listOf(before)).takeLast(15)
                dirty = true; warning = ""
            }
            return
        }
        val completed = pending ?: return
        pending = null
        if (InkGeometry.isValid(completed) && strokes.size < InkGeometry.MAX_STROKES &&
            strokes.sumOf { it.points.size } + completed.points.size <= InkGeometry.MAX_NEW_DRAW_POINTS) {
            rememberBeforeChange()
            strokes = strokes + completed
            dirty = true
        } else warning = "这笔笔迹未能保存，请检查容量后重新书写。"
    }

    fun cancel() {
        pending = null
        eraseStart?.let { strokes = it }
        eraseStart = null; eraseAnchor = null
    }

    private fun eraseAt(xPx: Float, yPx: Float) {
        val anchor = eraseAnchor ?: return
        val widthDp = regionWidthPx / regionDensity
        val heightDp = eraseHeightPx / regionDensity
        strokes = strokes.filterNot { stroke ->
            stroke.anchor == anchor && InkGeometry.distanceToStrokeDp(
                xPx / regionDensity, yPx / regionDensity,
                InkGeometry.scaledForHeight(stroke, heightDp), widthDp
            ) <= 14f + stroke.widthDp / 2f
        }
    }

    fun undo() {
        cancel()
        if (history.isEmpty()) return
        strokes = history.last()
        history = history.dropLast(1)
        dirty = true
        warning = ""
    }

    fun clear() {
        cancel()
        if (strokes.isEmpty()) return
        rememberBeforeChange()
        strokes = emptyList()
        dirty = true
        warning = ""
    }

    fun markSaved() { dirty = false; warning = "" }
    fun saveFailed(message: String) { warning = message }

    private fun rememberBeforeChange() { history = (history + listOf(strokes)).takeLast(15) }
    private fun point(xPx: Float, yPx: Float) = InkPoint(
        ((xPx / regionWidthPx).coerceIn(0f, 1f) * 1000).roundToInt() / 1000f,
        ((yPx / regionDensity).coerceIn(0f, (regionHeightPx / regionDensity).coerceAtMost(20000f)) * 4).roundToInt() / 4f
    )
}
