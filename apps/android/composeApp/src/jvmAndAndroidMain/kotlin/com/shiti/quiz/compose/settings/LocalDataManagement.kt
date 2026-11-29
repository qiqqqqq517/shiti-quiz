package com.shiti.quiz.compose.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.shiti.quiz.compose.ui.ShitiOutlinedButton as OutlinedButton
import androidx.compose.material3.Text
import com.shiti.quiz.compose.ui.ShitiTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.shiti.quiz.compose.platform.PlatformServices
import com.shiti.quiz.compose.ui.ShitiCard
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiSectionHeader
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 只移除已清除内容引用的受管图片，不触碰识别草稿、备份或外部文件。 */
internal fun removeClearedQuestionAssets(assetRoot: File, paths: List<String>): Boolean {
    val declaredRoot = assetRoot.absoluteFile.toPath().normalize()
    val canonicalRoot = runCatching { assetRoot.canonicalFile.toPath() }.getOrElse { return false }
    var removed = true
    paths.distinct().forEach { path ->
        try {
            val file = File(path)
            if (!file.isAbsolute) return@forEach
            val absolute = file.absoluteFile.toPath().normalize()
            val relative = when {
                absolute.startsWith(declaredRoot) -> declaredRoot.relativize(absolute)
                absolute.startsWith(canonicalRoot) -> canonicalRoot.relativize(absolute)
                else -> return@forEach
            }
            val target = file.canonicalFile
            if (target.toPath() != canonicalRoot.resolve(relative) || !target.isFile) return@forEach
            if (!target.delete()) removed = false
        } catch (_: Exception) {
            removed = false
        }
    }
    return removed
}

@Composable
internal fun LocalDataManagementPanel(database: QuizDatabase, platform: PlatformServices?, onChanged: () -> Unit) {
    val catalog = remember(database) { QuestionBankStore(database) }
    val study = remember(database) { StudyStore(database) }
    val scope = rememberCoroutineScope()
    var confirming by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }

    ShitiCard {
        ShitiSectionHeader("本机数据管理", icon = Icons.Rounded.Delete)
        Text("清除题库、错题、收藏、斩题、学习记录和进度。保留外观与学习偏好，以及本设备的独立凭据。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = { confirming = true }, enabled = !busy) { Text("清除本机学习数据", color = MaterialTheme.colorScheme.error) }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (notice.isNotBlank()) {
            ShitiNoticeBanner(notice, if (notice.contains("失败") || notice.contains("未能")) ShitiTone.Warning else ShitiTone.Success)
        }
    }
    if (confirming) AlertDialog(
        onDismissRequest = { confirming = false },
        title = { Text("确认清除本机学习数据？") },
        text = { Text("将删除本机全部题库和学习记录，此操作不可撤销。建议先导出完整备份。云端归档与已导出的备份文件会保留。") },
        confirmButton = {
            TextButton(onClick = {
                confirming = false
                busy = true
                scope.launch {
                    try {
                        val cleaned = withContext(Dispatchers.IO) {
                            val questions = catalog.banks().flatMap { catalog.bankQuestions(it.id) } +
                                study.wrongEntries().map { it.question } + study.favorites().map { it.question } +
                                study.records().flatMap { it.questionResults.map { result -> result.question } }
                            val paths = questions.flatMap { it.images }.map { it.localPath }
                            study.clearLearningData()
                            platform?.let { removeClearedQuestionAssets(it.assetRoot, paths) } ?: true
                        }
                        notice = if (cleaned) "本机学习数据已清除。" else "学习数据已清除，部分题图文件未能清理。"
                        onChanged()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        notice = failure.message ?: "清除失败，请重试。"
                    } finally {
                        busy = false
                    }
                }
            }) { Text("确认清除", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { confirming = false }) { Text("取消") } }
    )
}
