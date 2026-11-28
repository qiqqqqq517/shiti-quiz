package com.shiti.quiz.compose.text

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.shiti.quiz.core.text.LatexDisplayFormatter
import com.shiti.quiz.core.text.LatexSegment
import com.shiti.quiz.core.text.LatexSegmenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class FormulaBitmap(val image: ImageBitmap, val widthPx: Int, val heightPx: Int)

internal expect fun renderFormulaBitmap(latex: String, display: Boolean, fontSizePx: Float, argb: Int): FormulaBitmap?

/** Raw question text stays untouched; unsupported formulas retain the readable text fallback. */
@Composable
internal fun QuestionText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    textAlign: TextAlign? = null
) {
    val segments = remember(text) { LatexSegmenter.split(text) }
    if (segments.none { it is LatexSegment.Math }) {
        Text(LatexDisplayFormatter.format(text), modifier, color = color, fontWeight = fontWeight,
            maxLines = maxLines, overflow = overflow, textAlign = textAlign, style = style)
        return
    }
    val density = LocalDensity.current
    val resolvedColor = if (color != Color.Unspecified) color else if (style.color != Color.Unspecified) style.color else LocalContentColor.current
    val fontSize = if (style.fontSize.isSp && style.fontSize.value.isFinite()) style.fontSize else 16.sp
    val fontSizePx = with(density) { fontSize.toPx() }
    val rasterScale = density.density * density.fontScale
    val argb = resolvedColor.toArgb()
    val formulas = remember(segments) { segments.filterIsInstance<LatexSegment.Math>() }
    val rendered by produceState<Map<LatexSegment.Math, FormulaBitmap?>>(emptyMap(), formulas, fontSizePx, argb) {
        value = withContext(Dispatchers.Default) {
            val results = LinkedHashMap<LatexSegment.Math, FormulaBitmap?>(formulas.size)
            for (formula in formulas) {
                currentCoroutineContext().ensureActive()
                results[formula] = renderFormulaBitmap(formula.latex, formula.display, fontSizePx, argb)
            }
            results
        }
    }
    val paragraphs = remember(segments) { formulaParagraphs(segments) }
    val accessible = remember(text) { AnnotatedString(LatexDisplayFormatter.format(text).ifBlank { text }) }
    BoxWithConstraints(modifier.clearAndSetSemantics { this.text = accessible }) {
        val availableWidthPx = with(density) { maxWidth.toPx() }
        val inline = mutableMapOf<String, InlineTextContent>()
        val annotated = buildAnnotatedString {
            paragraphs.forEachIndexed { paragraphIndex, paragraph ->
                if (paragraphIndex > 0) append('\n')
                paragraph.forEachIndexed { index, segment ->
                    when (segment) {
                        is LatexSegment.PlainText -> append(segment.text)
                        is LatexSegment.Math -> {
                            val bitmap = rendered[segment]
                            val fallback = LatexDisplayFormatter.format(segment.raw).ifBlank { segment.raw }
                            if (bitmap == null) append(fallback)
                            else {
                                val scale = if (availableWidthPx.isFinite() && availableWidthPx > 0f)
                                    minOf(1f, availableWidthPx / bitmap.widthPx) else 1f
                                val id = "formula-$paragraphIndex-$index"
                                appendInlineContent(id, fallback)
                                inline[id] = InlineTextContent(Placeholder(
                                    (bitmap.widthPx * scale / rasterScale).sp,
                                    (bitmap.heightPx * scale / rasterScale).sp,
                                    PlaceholderVerticalAlign.TextCenter
                                )) { Image(bitmap.image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
                            }
                        }
                    }
                }
            }
        }
        Text(annotated, color = resolvedColor, fontWeight = fontWeight, maxLines = maxLines,
            overflow = overflow, textAlign = textAlign, style = style, inlineContent = inline)
    }
}

internal fun formulaParagraphs(segments: List<LatexSegment>): List<List<LatexSegment>> {
    val result = mutableListOf<List<LatexSegment>>()
    var inline = mutableListOf<LatexSegment>()
    segments.forEach { segment ->
        if (segment is LatexSegment.Math && segment.display) {
            if (inline.isNotEmpty()) result += inline.toList()
            result += listOf(segment)
            inline = mutableListOf()
        } else inline += segment
    }
    if (inline.isNotEmpty()) result += inline
    return result
}
