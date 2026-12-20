package com.shiti.quiz.compose.media

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import com.shiti.quiz.compose.ui.ShitiButton as Button
import com.shiti.quiz.compose.ui.ShitiFilterChip as FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.shiti.quiz.compose.ui.ShitiOutlinedButton as OutlinedButton
import androidx.compose.material3.Surface
import com.shiti.quiz.compose.ui.ShitiTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.shiti.quiz.compose.platform.PlatformServices
import com.shiti.quiz.compose.ui.ShitiIcons
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiSubCard
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.compose.ui.shitiIsDarkTheme
import com.shiti.quiz.compose.text.QuestionText as Text
import com.shiti.quiz.importer.model.InkGeometry
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 图片显示与手机兼容的分区笔迹；同 ID 跨题库的调用方需使用 bankId 作为 Compose key。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun QuestionMedia(
    question: Question,
    platform: PlatformServices?,
    editable: Boolean = true,
    onSave: (Question) -> Unit
) {
    val localDraft = remember(question.id) { QuestionInkDraft(question.inkStrokes) }
    val draft = LocalQuestionInkDraft.current ?: localDraft
    val currentQuestion by rememberUpdatedState(question)
    val saveCallback by rememberUpdatedState(onSave)
    var expanded by remember(question.id) { mutableStateOf(draft.strokes.isNotEmpty() || draft.dirty) }
    var drawing by remember(question.id) { mutableStateOf(false) }
    var tool by remember { mutableStateOf("pen") }
    var argb by remember { mutableStateOf(0xFF2855B1L) }
    var widthDp by remember { mutableStateOf(2.6f) }
    var confirmClear by remember { mutableStateOf(false) }

    LaunchedEffect(question.inkStrokes, draft) { draft.sync(question.inkStrokes) }

    fun persist() {
        if (!draft.dirty) return
        try {
            check(InkGeometry.withinLimits(draft.strokes)) { "笔迹数据超出兼容格式限制，请撤销后重试。" }
            saveCallback(currentQuestion.copy(inkStrokes = draft.strokes))
            draft.markSaved()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) {
            draft.saveFailed("笔迹尚未保存：${failure.message ?: "保存失败，请重试。"}")
        }
    }

    val writer = editable && expanded && drawing
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (question.images.isNotEmpty() || draft.strokes.any { it.anchor == "images" }) {
            InkRegion("images", draft, writer, tool, argb, widthDp, onCommitted = ::persist) {
                if (question.images.isEmpty()) Text("原图片区域批注，当前题目没有图片。", style = MaterialTheme.typography.bodySmall)
                question.images.sortedBy { it.order }.forEach { image ->
                    key(image.id, image.localPath) { QuestionImageView(image, platform) }
                }
            }
        }

        if (editable || draft.strokes.isNotEmpty()) {
            OutlinedButton(onClick = { expanded = !expanded; if (!expanded) { drawing = false; draft.cancel() } }) {
                Icon(ShitiIcons.Brush, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (expanded) "收起批注" else if (draft.strokes.isEmpty()) "添加笔迹批注" else "展开笔迹 · ${draft.strokes.size} 笔")
            }
        }
        if (!expanded && draft.warning.isNotBlank()) ShitiNoticeBanner(draft.warning, ShitiTone.Error)
        if (expanded && (editable || draft.strokes.isNotEmpty())) {
            ShitiSubCard(contentPadding = 12.dp) {
                if (editable) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { drawing = !drawing; if (!drawing) draft.cancel() }) { Text(if (drawing) "结束书写" else "开始书写") }
                        OutlinedButton(onClick = { draft.undo(); persist() }, enabled = draft.canUndo) { Text("撤销") }
                        OutlinedButton(onClick = { confirmClear = true }, enabled = draft.strokes.isNotEmpty()) { Text("清空笔迹") }
                        OutlinedButton(onClick = ::persist, enabled = draft.dirty && draft.pending == null) { Text("重试保存") }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(tool == "pen", { tool = "pen"; widthDp = 2.6f }, label = { Text("钢笔") })
                        FilterChip(tool == "marker", { tool = "marker"; widthDp = 14f }, label = { Text("荧光笔") })
                        FilterChip(tool == "eraser", { tool = "eraser" }, label = { Text("橡皮擦") })
                        listOf(0xFF2855B1L to "蓝", 0xFFD4343AL to "红", 0xFF202124L to "黑", 0xFF187A49L to "绿").forEach { (value, label) ->
                            FilterChip(
                                selected = argb == value,
                                onClick = { argb = value },
                                leadingIcon = {
                                    Surface(shape = CircleShape, color = Color(value.toInt()), modifier = Modifier.size(12.dp)) {}
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val widths = if (tool == "eraser") emptyList() else if (tool == "marker") listOf(8f, 14f, 20f) else listOf(1.5f, 2.6f, 5f)
                        widths.forEachIndexed { index, value -> FilterChip(widthDp == value, { widthDp = value }, label = { Text(listOf("细", "中", "粗")[index]) }) }
                    }
                    Text(
                        text = if (drawing) "书写已开启：在下方题干、原选项、图片或草稿区域拖动批注；每笔结束自动保存。结束书写后可正常滚动。"
                        else "批注按原选项标记保存，选项乱序后仍对应原题；点击“开始书写”后可用鼠标或触笔拖动。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (draft.warning.isNotBlank()) ShitiNoticeBanner(draft.warning, ShitiTone.Error)
                if (draft.dirty) ShitiNoticeBanner("当前有待保存的笔迹，请重试保存后再离开本题。", ShitiTone.Error)

                val represented = mutableSetOf("images")
                fun show(anchor: String) = editable || draft.strokes.any { it.anchor == anchor }
                // Whole-card coordinates stay on their original canvas, without a
                // reflowed desktop question underneath. Editing uses the same x ratio
                // and absolute y in dp as Android, preserving every older stroke.
                represented += ""
                if (show("")) {
                    Text("整题笔迹原稿", style = MaterialTheme.typography.labelLarge)
                    Text("手机与电脑的题目排版不同，整题笔迹在此单独展示，可在原稿上续写或擦除。原稿保留已有笔迹位置，跨设备显示时与文字的对齐可能变化。",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val cardHeight = draft.strokes.filter { it.anchor.isEmpty() }.maxOfOrNull { stroke ->
                        maxOf(stroke.referenceHeightDp, (stroke.points.maxOfOrNull { it.yDp } ?: 0f) + 20f)
                    } ?: 240f
                    Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).verticalScroll(rememberScrollState())) {
                      InkRegion("", draft, writer, tool, argb, widthDp, onCommitted = ::persist,
                        modifier = Modifier.height(cardHeight.coerceIn(64f, 20000f).dp)) {}
                    }
                }
                if (show("stem")) {
                    Text("题干批注", style = MaterialTheme.typography.labelLarge)
                    InkRegion("stem", draft, writer, tool, argb, widthDp, onCommitted = ::persist) { Text(question.question) }
                }
                represented += "stem"
                question.options.forEach { option ->
                    val anchor = "option:${option.key}"
                    represented += anchor
                    if (show(anchor)) {
                        Text("原选项 ${option.key} 批注", style = MaterialTheme.typography.labelLarge)
                        InkRegion(anchor, draft, writer, tool, argb, widthDp, onCommitted = ::persist) { Text("${option.key}. ${option.text}") }
                    }
                }
                if ((question.clozeItems.isNotEmpty() || question.type in setOf(
                        com.shiti.quiz.importer.model.QuestionType.READING,
                        com.shiti.quiz.importer.model.QuestionType.MATCHING,
                        com.shiti.quiz.importer.model.QuestionType.WORD_BANK,
                        com.shiti.quiz.importer.model.QuestionType.ORDERING
                    )) && show("cloze")) {
                    represented += "cloze"
                    Text("复合题答题区批注", style = MaterialTheme.typography.labelLarge)
                    InkRegion("cloze", draft, writer, tool, argb, widthDp, onCommitted = ::persist) {
                        question.clozeItems.forEach { item ->
                            Text("第 ${item.number} 空", style = MaterialTheme.typography.labelLarge)
                            item.options.forEach { option -> Text("${option.key}. ${option.text}") }
                        }
                        question.options.forEach { option -> Text("${option.key}. ${option.text}") }
                        question.subQuestions.forEachIndexed { index, sub ->
                            Text("小题 ${sub.number.ifBlank { (index + 1).toString() }}：${sub.question}")
                            sub.options.forEach { option -> Text("${option.key}. ${option.text}") }
                        }
                    }
                }
                represented += "scratch"
                if (show("scratch")) {
                    Text("自由草稿", style = MaterialTheme.typography.labelLarge)
                    InkRegion("scratch", draft, writer, tool, argb, widthDp, onCommitted = ::persist, modifier = Modifier.height(240.dp)) {
                        if (draft.strokes.none { it.anchor == "scratch" }) Text("在此书写草稿", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                // 旧卡片相对坐标以及已经没有对应选项的区域仍完整保留，避免编辑题目丢失历史批注。
                draft.strokes.map { it.anchor }.distinct().filter { it !in represented }.forEach { anchor ->
                    val strokes = draft.strokes.filter { it.anchor == anchor }
                    val height = if (anchor.isEmpty()) (strokes.flatMap { it.points }.maxOfOrNull { it.yDp } ?: 120f) + 20f
                    else strokes.maxOfOrNull { it.referenceHeightDp } ?: 160f
                    Text(if (anchor.isEmpty()) "旧版卡片批注" else "原区域批注 · $anchor", style = MaterialTheme.typography.labelLarge)
                    Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                        InkRegion(
                            anchor, draft, false, tool, argb, widthDp, onCommitted = ::persist,
                            modifier = Modifier.height(height.coerceIn(100f, 20000f).dp)
                        ) {}
                    }
                }
                if (draft.strokes.isNotEmpty()) Text("已保留 ${draft.strokes.size} 笔 / ${draft.strokes.sumOf { it.points.size }} 点。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false }, title = { Text("清空本题全部笔迹？") },
        text = { Text("题干、图片、原选项、草稿及旧版批注都会清空；可用撤销恢复本次清空。") },
        confirmButton = { TextButton(onClick = { confirmClear = false; draft.clear(); persist() }) { Text("清空并保存", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } }
    )
}

private data class DecodedImage(val bitmap: ImageBitmap? = null, val loading: Boolean = true, val error: String = "")

@Composable
private fun QuestionImageView(image: QuestionImage, platform: PlatformServices?) {
    val decoded by produceState(DecodedImage(), image.localPath, platform) {
        value = if (platform == null) DecodedImage(loading = false, error = "当前宿主未提供图片显示服务。") else {
            try {
                val bitmap = withContext(Dispatchers.IO) { platform.decodeImage(image.localPath) }
                DecodedImage(bitmap, loading = false, error = if (bitmap == null) "图片不可读取，请重新导入含图片的 ZIP 备份。" else "")
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { DecodedImage(loading = false, error = failure.message ?: "图片显示失败。") }
        }
    }
    when {
        decoded.loading -> Text("正在读取题目图片…", style = MaterialTheme.typography.bodySmall)
        decoded.bitmap != null -> Image(
            decoded.bitmap!!,
            contentDescription = "题目图片：${image.sourceName.ifBlank { "第 ${image.order + 1} 张" }}",
            modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp, max = 640.dp), contentScale = ContentScale.Fit
        )
        else -> Text("${image.sourceName.ifBlank { "题目图片" }}：${decoded.error}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun InkRegion(
    anchor: String,
    draft: QuestionInkDraft,
    drawing: Boolean,
    tool: String,
    argb: Long,
    widthDp: Float,
    onCommitted: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current.density
    var regionSize by remember { mutableStateOf(IntSize.Zero) }
    val committed by rememberUpdatedState(onCommitted)
    val input = if (!drawing) Modifier else Modifier.pointerInput(anchor, draft, tool, argb, widthDp, density) {
        detectDragGestures(
            onDragStart = { position -> draft.begin(anchor, position.x, position.y, regionSize.width.toFloat(), regionSize.height.toFloat(), density, tool, argb, widthDp) },
            onDrag = { change, _ -> change.consume(); draft.append(change.position.x, change.position.y) },
            onDragEnd = { draft.finish(); committed() },
            onDragCancel = { draft.cancel() }
        )
    }
    val dark = shitiIsDarkTheme()
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(BorderStroke(if (drawing) 1.5.dp else 1.dp, if (drawing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant), shape)
            .clipToBounds()
            .onSizeChanged { regionSize = it }
            .then(input)
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
        val strokes = draft.strokes.filter { it.anchor == anchor } + listOfNotNull(draft.pending?.takeIf { it.anchor == anchor })
        Canvas(Modifier.matchParentSize()) {
            strokes.forEach { stroke ->
                if (stroke.points.isEmpty()) return@forEach
                val heightDp = size.height / density
                val scale = if (stroke.anchor.isEmpty() || stroke.referenceHeightDp <= 0f || heightDp <= 0f) 1f
                else (heightDp / stroke.referenceHeightDp).coerceIn(0.1f, 10f)
                val rawColor = Color(stroke.argb.toInt())
                val adaptedColor = when {
                    dark && stroke.argb == 0xFF202124L -> Color(0xFFF1F5FC)
                    !dark && stroke.argb == 0xFFFFFFFFL -> Color(0xFF18243A)
                    else -> rawColor
                }
                val color = adaptedColor.copy(alpha = if (stroke.tool == "marker") 0.32f else 1f)
                fun position(index: Int) = stroke.points[index].let { Offset(it.x * size.width, it.yDp * scale * density) }
                val width = stroke.widthDp * density
                if (stroke.points.size == 1) drawCircle(color, width / 2, position(0))
                else {
                    val path = Path().apply {
                        val first = position(0); moveTo(first.x, first.y)
                        for (index in 1 until stroke.points.size) { val point = position(index); lineTo(point.x, point.y) }
                    }
                    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        }
    }
}
