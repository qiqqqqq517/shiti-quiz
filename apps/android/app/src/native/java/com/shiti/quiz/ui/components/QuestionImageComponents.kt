package com.shiti.quiz.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiRadius
import java.util.Locale
import kotlin.math.roundToInt

private sealed interface QuestionImageUiState {
    data object Loading : QuestionImageUiState
    data class Ready(val bitmap: ImageBitmap, val fileSizeBytes: Long) : QuestionImageUiState
    data class Failed(val message: String) : QuestionImageUiState
}

@Composable
fun QuestionImagesBlock(
    images: List<QuestionImage>,
    modifier: Modifier = Modifier,
    maxPreviewHeight: Dp = 320.dp,
    showMeta: Boolean = true
) {
    if (images.isEmpty()) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        images.forEach { image ->
            key(image.localPath, image.order) {
                QuestionImagePreview(
                    image = image,
                    maxPreviewHeight = maxPreviewHeight,
                    showMeta = showMeta
                )
            }
        }
    }
}

@Composable
private fun QuestionImagePreview(
    image: QuestionImage,
    maxPreviewHeight: Dp,
    showMeta: Boolean
) {
    var expanded by remember(image.localPath) { mutableStateOf(false) }
    var previewWidthPx by remember(image.localPath) { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val previewTargetHeightPx = with(density) {
        maxPreviewHeight.roundToPx()
    }.coerceAtLeast(1)
    val previewState by rememberQuestionImageState(
        path = image.localPath,
        targetWidthPx = previewWidthPx,
        targetHeightPx = previewTargetHeightPx,
        maxPixels = QuestionImageDecoder.PreviewMaxPixels
    )
    val previewBitmap = (previewState as? QuestionImageUiState.Ready)?.bitmap
    val previewSizeBytes = (previewState as? QuestionImageUiState.Ready)?.fileSizeBytes

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ShitiRadius.Lg),
        color = ShitiColors.CardWhite86,
        border = androidx.compose.foundation.BorderStroke(1.dp, ShitiColors.LineStrong)
    ) {
        Column(
            Modifier
                .padding(10.dp)
                .onSizeChanged { previewWidthPx = it.width }
        ) {
            when (val state = previewState) {
                QuestionImageUiState.Loading -> QuestionImageLoadingBox()
                is QuestionImageUiState.Failed -> QuestionImageFailureBox(state.message)
                is QuestionImageUiState.Ready -> {
                    Image(
                        bitmap = state.bitmap,
                        contentDescription = image.sourceName.ifBlank { "题目图片" },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxPreviewHeight)
                            .clip(RoundedCornerShape(ShitiRadius.Md))
                            .shitiNoRippleClickable { expanded = true },
                        contentScale = ContentScale.Fit
                    )
                }
            }

            if (showMeta) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = imageMetaText(
                        image = image,
                        decodedSizeBytes = previewSizeBytes,
                        loading = previewState == QuestionImageUiState.Loading
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
        }
    }

    if (expanded) {
        QuestionImageDialog(
            image = image,
            previewBitmap = previewBitmap,
            onDismiss = { expanded = false }
        )
    }
}

@Composable
private fun QuestionImageDialog(
    image: QuestionImage,
    previewBitmap: ImageBitmap?,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black.copy(alpha = 0.94f)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .shitiNoRippleClickable(onClick = onDismiss)
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                val fullState by rememberQuestionImageState(
                    path = image.localPath,
                    targetWidthPx = constraints.maxWidth,
                    targetHeightPx = constraints.maxHeight,
                    maxPixels = QuestionImageDecoder.ExpandedMaxPixels
                )
                val fullBitmap = (fullState as? QuestionImageUiState.Ready)?.bitmap
                val shownBitmap = fullBitmap ?: previewBitmap

                if (shownBitmap != null) {
                    Image(
                        bitmap = shownBitmap,
                        contentDescription = image.sourceName.ifBlank { "题目图片大图" },
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                    when (fullState) {
                        QuestionImageUiState.Loading -> DialogStatusText("正在加载清晰版本…")
                        is QuestionImageUiState.Failed -> DialogStatusText("清晰版本加载失败，当前为预览图")
                        is QuestionImageUiState.Ready -> Unit
                    }
                } else {
                    when (val state = fullState) {
                        QuestionImageUiState.Loading -> Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.height(10.dp))
                            Text("正在加载图片…", color = Color.White)
                        }
                        is QuestionImageUiState.Failed -> Text(
                            text = state.message,
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        is QuestionImageUiState.Ready -> Unit
                    }
                }
                androidx.compose.material3.IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .background(Color.Black.copy(alpha = 0.45f), androidx.compose.foundation.shape.CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭大图预览",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberQuestionImageState(
    path: String,
    targetWidthPx: Int,
    targetHeightPx: Int,
    maxPixels: Long
): State<QuestionImageUiState> {
    val state = remember(path, targetWidthPx, targetHeightPx, maxPixels) {
        mutableStateOf<QuestionImageUiState>(QuestionImageUiState.Loading)
    }
    LaunchedEffect(path, targetWidthPx, targetHeightPx, maxPixels) {
        state.value = QuestionImageUiState.Loading
        if (targetWidthPx <= 0 || targetHeightPx <= 0) return@LaunchedEffect
        val result = QuestionImageDecoder.decodeFileBounded(
            path = path,
            targetWidthPx = targetWidthPx,
            targetHeightPx = targetHeightPx,
            maxPixels = maxPixels
        )
        state.value = when (result) {
            is QuestionImageDecodeResult.Success -> QuestionImageUiState.Ready(
                bitmap = result.bitmap.asImageBitmap(),
                fileSizeBytes = result.fileSizeBytes
            )
            is QuestionImageDecodeResult.Failure -> QuestionImageUiState.Failed(result.message)
        }
    }
    return state
}

@Composable
private fun QuestionImageLoadingBox() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 120.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                strokeWidth = 2.dp
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "正在读取图片…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun QuestionImageFailureBox(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 120.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.BrokenImage,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = MaterialTheme.colorScheme.error
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "图片文件无法读取，请在沉浸核对中检查。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
            if (message.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun BoxScope.DialogStatusText(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 8.dp)
            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(ShitiRadius.Pill))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        color = Color.White.copy(alpha = 0.82f),
        style = MaterialTheme.typography.labelMedium
    )
}

private fun imageMetaText(
    image: QuestionImage,
    decodedSizeBytes: Long?,
    loading: Boolean
): String {
    val knownSize = image.sizeBytes.takeIf { it > 0 } ?: decodedSizeBytes?.takeIf { it > 0 }
    val size = knownSize?.let(::formatBytes) ?: if (loading) "读取中" else "未知大小"
    val dimension = if (image.width != null && image.height != null) "${image.width}×${image.height}" else "尺寸未知"
    return "图片 ${image.order.takeIf { it > 0 } ?: ""} · $dimension · $size · 点击放大"
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "${bytes}B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "${kb.roundToInt()}KB"
    val mb = kb / 1024.0
    return "${String.format(Locale.ROOT, "%.1f", mb)}MB"
}
