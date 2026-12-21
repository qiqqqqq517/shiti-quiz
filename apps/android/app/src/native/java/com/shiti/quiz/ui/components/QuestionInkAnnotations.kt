package com.shiti.quiz.ui.components

import android.os.Build
import android.view.MotionEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.motionEventSpy
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.shiti.quiz.importer.model.InkGeometry
import com.shiti.quiz.importer.model.InkPoint
import com.shiti.quiz.importer.model.InkStroke
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.state.PendingQuestionInkSaves
import com.shiti.quiz.ui.theme.ShitiColors
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.roundToInt

internal enum class InkTool { PEN, MARKER, ERASER }

/** Session-level tool choices survive question switches; writing mode begins off on a fresh launch. */
private object InkSessionOptions {
    var enabled = false
    var tool = InkTool.PEN
    var color = 0xFF2855B1L
    var drawWithFinger = false
    var partitionedMode = false
    var scratchHeight = 160
}

/** In-memory edits with debounced persistence; page exit/background enqueues pending changes. */
class QuestionInkController internal constructor(
    initial: List<InkStroke>,
    sourceBankId: String? = null,
    sourceQuestionId: String? = null,
    private var persist: (List<InkStroke>) -> Boolean
) {
    init {
        PendingQuestionInkSaves.register(this, sourceBankId, sourceQuestionId, discard = ::discard) {
            cancelGesture()
            flush()
        }
    }

    internal fun updateSaveCallback(onSave: (List<InkStroke>) -> Boolean) {
        persist = onSave
    }

    var enabled by mutableStateOf(InkSessionOptions.enabled)
        private set
    var drawWithFinger by mutableStateOf(InkSessionOptions.drawWithFinger)
        private set
    var partitionedMode by mutableStateOf(InkSessionOptions.partitionedMode)
        private set
    var colorArgb by mutableStateOf(InkSessionOptions.color)
        private set
    fun changeEnabled(value: Boolean) { enabled = value; InkSessionOptions.enabled = value; if (value) visible = true }
    fun changeFingerMode(value: Boolean) { drawWithFinger = value; InkSessionOptions.drawWithFinger = value }
    fun changePartitionedMode(value: Boolean) {
        cancelGesture()
        partitionedMode = value
        InkSessionOptions.partitionedMode = value
    }
    fun chooseColor(value: Long) { colorArgb = value; InkSessionOptions.color = value }
    internal var tool by mutableStateOf(InkSessionOptions.tool)
        private set
    var visible by mutableStateOf(true)
    var scratchHeightDp by mutableStateOf(InkSessionOptions.scratchHeight)
        private set
    var strokes by mutableStateOf(initial)
        private set
    var pending by mutableStateOf<InkStroke?>(null)
        private set
    var warning by mutableStateOf("")
        private set
    var dirty by mutableStateOf(false)
        private set
    var stylusDown by mutableStateOf(false)
        private set
    private var undoStack = listOf<List<InkStroke>>()
    private var redoStack = listOf<List<InkStroke>>()
    private var gestureStart: List<InkStroke>? = null
    private var gestureEraser = false
    private var activeAnchor = ""
    internal var onDiscarded: (() -> Unit)? = null
    val canUndo get() = undoStack.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()

    fun setTool(value: String) {
        tool = when (value) { "marker" -> InkTool.MARKER; "eraser" -> InkTool.ERASER; else -> InkTool.PEN }
        InkSessionOptions.tool = tool
    }
    fun cycleScratchHeight() {
        scratchHeightDp = when (scratchHeightDp) { 160 -> 240; 240 -> 320; else -> 160 }
        InkSessionOptions.scratchHeight = scratchHeightDp
    }
    internal fun setStylusDown(value: Boolean) { stylusDown = value }

    internal fun begin(position: Offset, widthPx: Int, heightPx: Int, density: Float,
                       hardwareEraser: Boolean, anchor: String): Boolean {
        if (!enabled || !InkGeometry.validAnchor(anchor) || gestureStart != null) return false
        gestureStart = strokes
        gestureEraser = hardwareEraser || tool == InkTool.ERASER
        activeAnchor = anchor
        if (gestureEraser) eraseAt(position, widthPx, heightPx, density)
        else if (strokes.size >= InkGeometry.MAX_STROKES ||
            strokes.sumOf { it.points.size } >= InkGeometry.MAX_NEW_DRAW_POINTS) {
            warning = "本题笔迹已达容量上限，请擦除部分内容后再写。"
        } else {
            pending = InkStroke(
                tool = if (tool == InkTool.MARKER) "marker" else "pen",
                argb = colorArgb,
                widthDp = if (tool == InkTool.MARKER) 14f else 2.6f,
                points = listOf(toPoint(position, widthPx, heightPx, density)),
                anchor = anchor,
                referenceHeightDp = (heightPx / density).coerceIn(1f, 20000f)
            )
        }
        return true
    }

    internal fun move(position: Offset, widthPx: Int, heightPx: Int, density: Float, anchor: String) {
        if (gestureStart == null || activeAnchor != anchor) return
        if (gestureEraser) {
            eraseAt(position, widthPx, heightPx, density)
        } else {
            val current = pending ?: return
            if (current.points.size >= InkGeometry.MAX_POINTS_PER_STROKE) {
                warning = "单笔已达点数上限，请抬笔后继续。"
                return
            }
            val point = toPoint(position, widthPx, heightPx, density)
            val previous = current.points.last()
            val widthDp = widthPx / density
            if (hypot((point.x - previous.x) * widthDp, point.yDp - previous.yDp) >= 1.0f) {
                pending = current.copy(points = current.points + point)
            }
        }
    }

    internal fun finish(anchor: String) {
        if (activeAnchor != anchor) return
        val before = gestureStart ?: return
        val completed = pending
        if (completed != null && InkGeometry.isValid(completed) &&
            strokes.sumOf { it.points.size } + completed.points.size <= InkGeometry.MAX_NEW_DRAW_POINTS) {
            strokes = strokes + completed
        } else if (completed != null) {
            warning = "本题笔迹已达容量上限，请擦除部分内容后再写。"
        }
        pending = null
        gestureStart = null
        activeAnchor = ""
        stylusDown = false
        if (before != strokes) commit(before)
    }

    /** System cancellation is not pen-up: never commit the partial path or eraser gesture. */
    internal fun cancelGesture(anchor: String? = null) {
        if (anchor != null && activeAnchor != anchor) return
        gestureStart?.let { strokes = it }
        gestureStart = null
        pending = null
        activeAnchor = ""
        stylusDown = false
    }

    private fun eraseAt(position: Offset, widthPx: Int, heightPx: Int, density: Float) {
        val widthDp = widthPx / density
        val heightDp = heightPx / density
        val x = position.x / density
        val y = position.y / density
        strokes = strokes.filterNot { stroke ->
            stroke.anchor == activeAnchor &&
                InkGeometry.distanceToStrokeDp(x, y, InkGeometry.scaledForHeight(stroke, heightDp), widthDp) <=
                14f + stroke.widthDp / 2f
        }
    }

    private fun toPoint(position: Offset, widthPx: Int, heightPx: Int, density: Float): InkPoint = InkPoint(
        x = ((position.x / widthPx.coerceAtLeast(1)).coerceIn(0f, 1f) * 1000).roundToInt() / 1000f,
        yDp = (position.y / density).coerceIn(0f, (heightPx / density).coerceAtMost(20000f))
            .let { (it * 4).roundToInt() / 4f }
    )

    private fun commit(previous: List<InkStroke>) {
        undoStack = (undoStack + listOf(previous)).takeLast(15)
        redoStack = emptyList()
        dirty = true
    }

    fun flush(): Boolean {
        if (!dirty) return true
        if (gestureStart != null) return false
        val success = runCatching { persist(strokes) }.getOrDefault(false)
        if (success) {
            dirty = false
            warning = ""
        } else {
            warning = "笔迹尚未保存，请检查存储空间或题库状态，然后重试。"
        }
        return success
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val previous = undoStack.last()
        undoStack = undoStack.dropLast(1)
        redoStack = (redoStack + listOf(strokes)).takeLast(15)
        pending = null
        strokes = previous
        dirty = true
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        undoStack = (undoStack + listOf(strokes)).takeLast(15)
        strokes = redoStack.last()
        redoStack = redoStack.dropLast(1)
        dirty = true
    }

    fun clear() {
        if (strokes.isEmpty()) return
        val before = strokes
        strokes = emptyList()
        pending = null
        commit(before)
    }

    internal fun release(): Boolean {
        cancelGesture()
        return flush().also { saved -> if (saved) PendingQuestionInkSaves.forget(this) }
    }

    private fun discard() {
        cancelGesture()
        dirty = false
        warning = ""
        onDiscarded?.invoke()
    }
}

/** 保存失败时保留原控制器，重新进入同题仍能重试，不用旧题库笔迹覆盖草稿。 */
internal object QuestionInkDraftControllers {
    private val drafts = mutableMapOf<String, QuestionInkController>()
    fun obtain(key: String, initial: List<InkStroke>, sourceBankId: String? = null,
               sourceQuestionId: String? = null, onSave: (List<InkStroke>) -> Boolean): QuestionInkController {
        val previous = drafts[key]
        if (previous?.dirty == true) return previous.also { it.updateSaveCallback(onSave) }
        previous?.release()
        return QuestionInkController(initial, sourceBankId, sourceQuestionId, onSave).also { controller ->
            drafts[key] = controller
            controller.onDiscarded = { if (drafts[key] === controller) drafts.remove(key) }
        }
    }

    fun release(key: String, controller: QuestionInkController) {
        if (controller.release() && drafts[key] === controller) drafts.remove(key)
    }

    internal fun clearForTesting() { drafts.clear() }
}

@Composable
fun rememberQuestionInkController(
    question: Question,
    sessionKey: String = question.id,
    sourceBankId: String? = null,
    onSave: (List<InkStroke>) -> Boolean
): QuestionInkController {
    // 回调属于同一题的控制器；切题后旧控制器退出时仍必须保存到旧题。
    val controller = remember(sessionKey) {
        QuestionInkDraftControllers.obtain(sessionKey, question.inkStrokes, sourceBankId, question.id, onSave)
    }
    SideEffect { controller.updateSaveCallback(onSave) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(controller, controller.strokes, controller.dirty) {
        if (controller.dirty) {
            delay(800)
            if (!controller.flush()) {
                delay(1600)
                controller.flush()
            }
        }
    }
    DisposableEffect(controller, lifecycleOwner) {
        val listener = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                controller.cancelGesture()
                controller.flush()
            }
        }
        lifecycleOwner.lifecycle.addObserver(listener)
        onDispose {
            QuestionInkDraftControllers.release(sessionKey, controller)
            lifecycleOwner.lifecycle.removeObserver(listener)
        }
    }
    return controller
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuestionInkToolbar(controller: QuestionInkController, showForDevice: Boolean = true) {
    if (!showForDevice) return
    var confirmClear by remember(controller) { mutableStateOf(false) }
    Column {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            TextButton(onClick = { controller.changeEnabled(!controller.enabled) }) {
                Text(if (controller.enabled) "关闭书写" else "✎ 触控笔批注")
            }
            if (controller.strokes.isNotEmpty()) {
                TextButton(onClick = { controller.visible = !controller.visible }) {
                    Text(if (controller.visible) "隐藏笔迹" else "显示笔迹")
                }
                Text("${controller.strokes.size} 笔", style = MaterialTheme.typography.labelSmall)
            }
        }
        if (controller.enabled) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("pen" to "钢笔", "marker" to "荧光笔", "eraser" to "橡皮擦").forEach { (id, title) ->
                    TextButton(onClick = { controller.setTool(id) }) {
                        Text(if (controller.tool.name.equals(id, ignoreCase = true)) "●$title" else title)
                    }
                }
                val inkSwatches = listOf(
                    0xFF2855B1L to "蓝",
                    0xFFDA4343L to "红",
                    0xFF202020L to "黑",
                    0xFFE4E4E4L to "白",
                    0xFFDBB124L to "黄"
                )
                inkSwatches.forEach { (argbValue, label) ->
                    val selected = controller.colorArgb == argbValue
                    TextButton(onClick = { controller.chooseColor(argbValue) }) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .background(Color(argbValue.toInt()), CircleShape)
                                .border(
                                    BorderStroke(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    CircleShape
                                )
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(label)
                    }
                }
                TextButton(onClick = controller::undo, enabled = controller.canUndo) { Text("撤销") }
                TextButton(onClick = controller::redo, enabled = controller.canRedo) { Text("重做") }
                TextButton(onClick = { confirmClear = true }, enabled = controller.strokes.isNotEmpty()) { Text("清空") }
            }
            TextButton(onClick = { controller.changeFingerMode(!controller.drawWithFinger) }) {
                Text(if (controller.drawWithFinger) "草稿区指绘：开" else "草稿区指绘：关")
            }
            TextButton(onClick = { controller.changePartitionedMode(!controller.partitionedMode) }) {
                Text(if (controller.partitionedMode) "批注范围：分区（点击切换整题）" else "批注范围：整题（点击切换分区）")
            }
            Text(
                "笔尖轻点选项可答题，拖动才写画；整题批注可跨题干、图片与选项连续书写，不会被选项框隔断。" +
                    "手指仍正常滚动和答题，指绘仅在草稿区生效；书写时左右滑动切题暂停。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text("批注按题卡位置保存：开启选项打乱或大幅调整字号后，旧笔迹可能与原文错位。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (controller.strokes.any { it.anchor.isNotEmpty() && it.anchor != "scratch" }) {
            Text("检测到分区批注（按题干/原选项定位），切换“分区”可继续书写或用橡皮擦修改；整题与分区笔迹会一起保留。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (controller.warning.isNotBlank()) {
            Row {
                Text(controller.warning, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f))
                if (controller.dirty) TextButton(onClick = { controller.flush() }) { Text("重试保存") }
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = ShitiColors.DialogSurface,
            title = { Text("清空本题批注？") },
            text = { Text("离开本题后无法撤销清空。") },
            confirmButton = { TextButton(onClick = { controller.clear(); confirmClear = false }) { Text("清空") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } }
        )
    }
}

/**
 * 笔迹层。传 [anchor] 为空串即整题批注层：坐标相对整张题卡，可跨题干、图片与选项连续书写。
 * [writing] 为 false 时只绘制既有笔迹、不接管手势，供题干/选项等分区沿用旧批注显示。
 */
@Composable
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.questionInkLayer(controller: QuestionInkController, anchor: String, writing: Boolean = true): Modifier {
    val density = LocalDensity.current.density
    val slopPx = with(LocalDensity.current) { 6.dp.toPx() }
    val captureEnabled = writing && (anchor == "scratch" || (anchor.isEmpty() != controller.partitionedMode))
    val capture = if (!captureEnabled) Modifier else Modifier
        .motionEventSpy { event ->
            val action = event.actionMasked
            val rejectedStylus = Build.VERSION.SDK_INT >= 33 &&
                action in listOf(MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP) &&
                (event.flags and MotionEvent.FLAG_CANCELED) != 0 &&
                event.getToolType(event.actionIndex) in
                    listOf(MotionEvent.TOOL_TYPE_STYLUS, MotionEvent.TOOL_TYPE_ERASER)
            if (action == MotionEvent.ACTION_CANCEL || rejectedStylus) controller.cancelGesture()
            // This is observation only: never seize the touch stream from answer buttons.
        }
        .pointerInput(controller, controller.enabled, controller.drawWithFinger, anchor, density) {
            awaitPointerEventScope {
                var active: PointerId? = null
                var starting = Offset.Zero
                var drawing = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        // 笔尖按下时吞掉手指触点，避免掌心滚动页面；笔尖自身不受影响。
                        if (controller.stylusDown) {
                            event.changes.filter { it.type == PointerType.Touch && it.pressed }.forEach { it.consume() }
                        }
                        if (!controller.enabled) continue
                        if (active == null) {
                            val down = event.changes.firstOrNull { change ->
                                change.pressed && !change.previousPressed && !change.isConsumed &&
                                    (change.type == PointerType.Stylus || change.type == PointerType.Eraser ||
                                        (anchor == "scratch" && controller.drawWithFinger &&
                                            !controller.stylusDown &&
                                            event.changes.none {
                                                it.pressed && (it.type == PointerType.Stylus || it.type == PointerType.Eraser)
                                            } &&
                                            change.type == PointerType.Touch))
                            }
                            if (down != null) {
                                active = down.id
                                starting = down.position
                                drawing = false
                                if (down.type == PointerType.Stylus || down.type == PointerType.Eraser) {
                                    controller.setStylusDown(true)
                                }
                                // Deliberately don't consume DOWN: a short pen tap can select an answer.
                            }
                        } else {
                            val change = event.changes.firstOrNull { it.id == active }
                            if (change == null || !change.pressed) {
                                if (drawing && change != null && event.type == PointerEventType.Release) {
                                    controller.finish(anchor)
                                    change.consume()
                                } else if (drawing) {
                                    controller.cancelGesture(anchor)
                                }
                                if (change?.type == PointerType.Stylus || change?.type == PointerType.Eraser) {
                                    controller.setStylusDown(false)
                                }
                                active = null
                                drawing = false
                            } else {
                                if (!drawing && !change.isConsumed &&
                                    (change.position - starting).getDistance() > slopPx) {
                                    drawing = controller.begin(starting, size.width, size.height, density,
                                        change.type == PointerType.Eraser, anchor)
                                }
                                if (drawing) {
                                    controller.move(change.position, size.width, size.height, density, anchor)
                                    change.consume()
                                }
                            }
                        }
                    }
                } finally {
                    if (drawing) controller.cancelGesture(anchor)
                }
            }
            // Keep the event loop's result out of pointerInput's return expression.
            Unit
        }
    return this
        .then(capture)
        .drawWithContent {
            drawContent()
            if (!controller.visible) return@drawWithContent
            val heightDp = size.height / density
            clipRect {
                drawInkStrokes((controller.strokes + listOfNotNull(controller.pending))
                    .filter { it.anchor == anchor }.map { InkGeometry.scaledForHeight(it, heightDp) }, density)
            }
        }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawInkStrokes(strokes: List<InkStroke>, density: Float) {
    strokes.forEach { stroke ->
        val points = stroke.points
        if (points.isEmpty()) return@forEach
        val color = Color(stroke.argb.toInt()).copy(alpha = if (stroke.tool == "marker") 0.32f else 1f)
        val width = stroke.widthDp * density
        if (points.size == 1) {
            drawCircle(color, width / 2f, Offset(points[0].x * size.width, points[0].yDp * density))
        } else {
            val path = Path().apply {
                moveTo(points.first().x * size.width, points.first().yDp * density)
                points.drop(1).forEach { p -> lineTo(p.x * size.width, p.yDp * density) }
            }
            drawPath(path, color, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
