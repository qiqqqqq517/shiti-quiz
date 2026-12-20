package com.shiti.quiz.compose.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import com.shiti.quiz.compose.ui.ShitiButton as Button
import com.shiti.quiz.compose.ui.ShitiFilterChip as FilterChip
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shiti.quiz.compose.platform.PlatformServices
import com.shiti.quiz.compose.ui.ShitiCard
import com.shiti.quiz.compose.ui.ShitiCheckRow
import com.shiti.quiz.compose.ui.ShitiIcons
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiSectionHeader
import com.shiti.quiz.compose.ui.ShitiSubCard
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.data.BackupCodec
import com.shiti.quiz.data.BackupPreview
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class PreparedBackup(val name: String, val bytes: ByteArray, val preview: BackupPreview)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalBackupPanel(database: QuizDatabase, platform: PlatformServices?, revision: Int, onChanged: () -> Unit) {
    val catalog = remember(database) { QuestionBankStore(database) }
    val banks = remember(catalog, revision) { catalog.banks() }
    val codec = remember(database, platform) { platform?.let { BackupCodec(database, it.assetRoot) } }
    val scope = rememberCoroutineScope()
    var allData by remember { mutableStateOf(true) }
    var selectedBanks by remember { mutableStateOf(emptySet<String>()) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var prepared by remember { mutableStateOf<PreparedBackup?>(null) }
    var restoreMode by remember { mutableStateOf<Boolean?>(null) }

    fun export(zip: Boolean) {
        val currentPlatform = platform ?: return
        val currentCodec = codec ?: return
        val fullBackup = allData
        val selected = if (fullBackup) null else selectedBanks.intersect(banks.map { it.id }.toSet())
        if (selected != null && selected.isEmpty()) { status = "请至少选择一个要导出的题库。"; return }
        busy = true
        status = "正在生成备份…"
        scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    val bytes = if (zip) currentCodec.exportZip(selected) else currentCodec.exportJson(selected).toByteArray(Charsets.UTF_8)
                    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
                    currentPlatform.saveDocument("拾题-${if (fullBackup) "完整备份" else "题库导出"}-$stamp.${if (zip) "zip" else "json"}", bytes)
                }
                status = if (saved) "备份已保存。" else "已取消保存。"
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { status = failure.message ?: "备份导出失败，请重试。" }
            finally { busy = false }
        }
    }

    fun selectRestoreFile() {
        val currentPlatform = platform ?: return
        val currentCodec = codec ?: return
        busy = true
        status = "请选择 JSON 或 ZIP 备份。"
        prepared = null
        scope.launch {
            try {
                val selected = withContext(Dispatchers.IO) {
                    currentPlatform.chooseImportDocument()?.let { document ->
                        PreparedBackup(document.name, document.bytes, currentCodec.preview(document.bytes))
                    }
                }
                prepared = selected
                status = if (selected == null) "已取消选择。" else "备份校验完成，请核对预览并选择恢复方式。"
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { status = failure.message ?: "备份无法读取，请检查文件。" }
            finally { busy = false }
        }
    }

    fun restore(replace: Boolean) {
        val incoming = prepared ?: return
        val currentCodec = codec ?: return
        busy = true
        status = "正在恢复备份…"
        scope.launch {
            try {
                status = withContext(Dispatchers.IO) { currentCodec.restore(incoming.bytes, replace) }
                prepared = null
                onChanged()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { status = failure.message ?: "恢复失败，原有数据已保留。" }
            finally { busy = false }
        }
    }

    ShitiCard {
        ShitiSectionHeader("本地备份与恢复", icon = ShitiIcons.ImportExport)
        if (platform == null) ShitiNoticeBanner("当前宿主未提供文件读写服务，本地备份暂不可用。", ShitiTone.Neutral)
        else {
            Text("完整备份包含题库、错题、收藏、斩题、学习记录、进度与普通设置。ZIP 打包图片，JSON 内嵌图片。AI 密钥和其他设备凭据单独保管。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(allData, { allData = true }, enabled = !busy, label = { Text("完整备份") })
                FilterChip(!allData, { allData = false }, enabled = !busy, label = { Text("选择题库导出") })
            }
            if (!allData) {
                Text("仅导出选中的题库及图片；学习集合、记录、进度和设置请使用完整备份。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (banks.isEmpty()) Text("还没有可导出的题库。", style = MaterialTheme.typography.bodySmall)
                else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        Text(
                            "已选 ${banks.count { it.id in selectedBanks }} / ${banks.size} 个题库",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { selectedBanks = banks.map { it.id }.toSet() }, enabled = !busy && selectedBanks.size < banks.size) { Text("全选") }
                            TextButton(onClick = { selectedBanks = emptySet() }, enabled = !busy && selectedBanks.isNotEmpty()) { Text("清空") }
                        }
                    }
                    ShitiSubCard(contentPadding = 10.dp) {
                        Column(Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                            banks.forEach { bank ->
                                ShitiCheckRow(
                                    checked = bank.id in selectedBanks,
                                    onCheckedChange = { checked -> selectedBanks = if (checked) selectedBanks + bank.id else selectedBanks - bank.id },
                                    label = "${bank.groupName} / ${bank.name}",
                                    enabled = !busy
                                )
                            }
                        }
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { export(true) }, enabled = !busy) { Text("导出 ZIP") }
                OutlinedButton(onClick = { export(false) }, enabled = !busy) { Text("导出 JSON") }
                OutlinedButton(onClick = ::selectRestoreFile, enabled = !busy) { Text("选择备份并预览") }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (status.isNotBlank()) {
                val tone = if (status.contains("失败") || status.contains("无法") || status.contains("请至少")) ShitiTone.Error else ShitiTone.Primary
                ShitiNoticeBanner(status, tone)
            }
            prepared?.let { incoming ->
                ShitiSubCard(tone = ShitiTone.Primary, contentPadding = 14.dp) {
                    Text("恢复预览 · ${incoming.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    val data = incoming.preview
                    Text("${data.bankCount} 个题库 · ${data.questionCount} 道题 · ${data.assetCount} 个图片资源")
                    Text("错题 ${data.wrongCount} · 收藏 ${data.favoriteCount} · 斩题 ${data.slashedCount} · 学习记录 ${data.recordCount}", style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(onClick = { restoreMode = false }, enabled = !busy) { Text("作为副本合并") }
                        OutlinedButton(onClick = { restoreMode = true }, enabled = !busy) { Text("替换恢复") }
                        TextButton(onClick = { prepared = null; status = "已取消恢复。" }, enabled = !busy) { Text("取消") }
                    }
                }
            }
        }
    }

    restoreMode?.let { replace ->
        AlertDialog(
            onDismissRequest = { restoreMode = null },
            title = { Text(if (replace) "确认替换本机数据？" else "确认导入备份副本？") },
            text = {
                Text(
                    if (replace)
                        "本机现有题库和学习数据将被备份替换；完整备份也会恢复普通设置。建议先导出当前完整备份。设备凭据独立保留。"
                    else "会新建题库与学习记录副本，并保留本机现有数据。备份中的普通设置不会覆盖本机设置。"
                )
            },
            confirmButton = {
                TextButton(onClick = { restoreMode = null; restore(replace) }) {
                    Text(if (replace) "确认替换" else "导入副本", color = if (replace) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = { TextButton(onClick = { restoreMode = null }) { Text("取消") } }
        )
    }
}
