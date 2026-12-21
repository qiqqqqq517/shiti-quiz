package com.shiti.quiz.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.shiti.quiz.cloud.webdav.WebDavBackupEntry
import com.shiti.quiz.cloud.webdav.WebDavSettings
import com.shiti.quiz.sync.webdav.*
import com.shiti.quiz.ui.components.ActionPillButton
import com.shiti.quiz.ui.components.launchDocumentPicker
import com.shiti.quiz.ui.components.GlassCard
import com.shiti.quiz.ui.components.NoticeCard
import com.shiti.quiz.ui.components.ShitiDangerConfirmDialog
import com.shiti.quiz.ui.components.ShitiHeader
import com.shiti.quiz.ui.components.ShitiProgressBar
import com.shiti.quiz.ui.components.StatusChip
import com.shiti.quiz.ui.components.shitiNoRippleClickable
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiRadius
import com.shiti.quiz.ui.theme.ShitiSpacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebDavBackupScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val manager = remember { WebDavBackupManager.getInstance(context) }
    val settings by manager.settings.collectAsState()
    val task by manager.task.collectAsState()
    val entries by manager.backups.collectAsState()
    val prepared by manager.preparedRestore.collectAsState()
    val downloaded by manager.downloadedFile.collectAsState()
    val downloadSaveResult by manager.downloadSaveResult.collectAsState()
    val savingDownload by manager.savingDownload.collectAsState()
    var endpoint by rememberSaveable { mutableStateOf(settings.baseUrl) }
    var username by rememberSaveable { mutableStateOf(settings.username) }
    var directory by rememberSaveable { mutableStateOf(settings.remoteDirectory) }
    var rememberPassword by rememberSaveable { mutableStateOf(settings.rememberPassword) }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var deleteEntry by remember { mutableStateOf<WebDavBackupEntry?>(null) }
    var restoreMode by remember { mutableStateOf(WebDavRestoreMode.IMPORT_COPY) }
    var confirmOverwrite by remember { mutableStateOf(false) }
    var confirmClearConfig by remember { mutableStateOf(false) }
    var saveFileName by rememberSaveable { mutableStateOf("shiti_cloud_backup.zip") }
    var pendingSaveFileName by rememberSaveable { mutableStateOf("shiti_cloud_backup.zip") }
    var pendingSavePath by rememberSaveable { mutableStateOf(manager.pendingDownloadedSavePath()) }
    val networkBusy = task?.stage == WebDavTaskStage.RUNNING || task?.stage == WebDavTaskStage.CANCELLING
    val busy = networkBusy || savingDownload
    val saveDownload = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val path = pendingSavePath ?: manager.pendingDownloadedSavePath()
        try {
            if (path == null || !manager.saveDownloadedFile(path, uri)) {
                message = "下载保存状态不存在或正在写入，请查看待保存提示。"
            }
        } catch (error: Exception) {
            message = error.message ?: "无法保存，请重新选择位置或取消。"
        }
    }
    LaunchedEffect(downloadSaveResult) {
        pendingSavePath = manager.pendingDownloadedSavePath()
        downloadSaveResult?.let { message = it }
    }
    LaunchedEffect(downloaded?.absolutePath, pendingSavePath) {
        downloaded?.let { source ->
            if (pendingSavePath == null) {
                try {
                    if (manager.consumeDownloadedFile(source)) {
                        pendingSavePath = source.absolutePath
                        pendingSaveFileName = saveFileName
                        saveDownload.launchDocumentPicker(context, pendingSaveFileName)
                    }
                } catch (error: Exception) {
                    message = error.message ?: "无法打开保存位置选择器，可点击继续保存重试。"
                }
            }
        }
    }
    LaunchedEffect(prepared?.token) { restoreMode = WebDavRestoreMode.IMPORT_COPY; confirmOverwrite = false }
    fun run(action: () -> Boolean) {
        try { if (!action()) message = "当前任务尚未结束，请稍后再试。" }
        catch (error: Exception) { message = error.message ?: "操作失败，请检查配置。" }
    }
    val configDirty = endpoint != settings.baseUrl || username != settings.username ||
        directory != settings.remoteDirectory || rememberPassword != settings.rememberPassword || password.isNotEmpty()
    fun runWithSavedConfig(action: () -> Boolean) {
        if (configDirty) {
            message = "连接配置有未保存的修改，请先点击“保存配置”，再执行云端操作。"
            return
        }
        run(action)
    }
    fun clearCloudConfig() {
        run {
            val cleared = manager.clearSettings()
            if (cleared) {
                endpoint = ""; username = ""; directory = WebDavSettings.DEFAULT_REMOTE_DIRECTORY
                password = ""; rememberPassword = false
                WebDavAutoBackup.save(context, WebDavAutoBackupSettings())
                message = "配置已清除，自动备份已关闭。"
            }
            cleared
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = ShitiDimens.PageHorizontalPadding,
                vertical = ShitiDimens.PageVerticalPadding
            ),
        verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)
    ) {
        ShitiHeader(
            kicker = "云端备份",
            title = "云端备份",
            subtitle = "通过自己的 WebDAV 保存与恢复完整备份。",
            trailing = {
                ActionPillButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    text = "返回",
                    primary = false,
                    modifier = Modifier.heightIn(min = 40.dp),
                    onClick = onBack
                )
            }
        )
        GlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("连接配置", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(endpoint, { endpoint = it }, label = { Text("HTTPS 服务地址") }, enabled = !busy,
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(username, { username = it }, label = { Text("用户名") }, enabled = !busy,
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(password, { password = it }, label = { Text(if (manager.hasPassword()) "应用密码（留空保留已保存密码）" else "应用密码") },
                    enabled = !busy, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(directory, { directory = it }, label = { Text("远程目录") }, enabled = !busy,
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (!busy) {
                                Modifier.shitiNoRippleClickable { rememberPassword = !rememberPassword }
                            } else {
                                Modifier
                            }
                        )
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(rememberPassword, { rememberPassword = it }, enabled = !busy)
                    Text("加密保存应用密码到本机", style = MaterialTheme.typography.bodyMedium)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ActionPillButton(
                        icon = Icons.Rounded.Done,
                        text = "保存配置",
                        primary = true,
                        enabled = !busy,
                        onClick = {
                            run {
                                val saved = manager.saveSettings(
                                    WebDavSettings(endpoint, username, directory, rememberPassword),
                                    password.takeIf { it.isNotEmpty() }
                                )
                                if (saved) {
                                    val stored = manager.settings.value
                                    endpoint = stored.baseUrl
                                    username = stored.username
                                    directory = stored.remoteDirectory
                                    rememberPassword = stored.rememberPassword
                                    password = ""
                                    if (!rememberPassword || !manager.hasPassword()) {
                                        val automatic = WebDavAutoBackup.load(context)
                                        if (automatic.intervalDays > 0) {
                                            WebDavAutoBackup.save(context, automatic.copy(intervalDays = 0))
                                        }
                                    }
                                    message = "配置已保存。"
                                }
                                saved
                            }
                        }
                    )
                    ActionPillButton(
                        icon = Icons.Rounded.NetworkCheck,
                        text = "测试连接",
                        primary = false,
                        enabled = !busy,
                        onClick = { runWithSavedConfig(manager::testConnection) }
                    )
                    ActionPillButton(
                        icon = Icons.Rounded.CreateNewFolder,
                        text = "创建备份目录",
                        primary = false,
                        enabled = !busy,
                        onClick = { runWithSavedConfig(manager::createDirectoryByUserRequest) }
                    )
                }
                TextButton(enabled = !busy, onClick = { confirmClearConfig = true }) {
                    Text("清除云端配置", color = MaterialTheme.colorScheme.error)
                }
                if (configDirty) {
                    NoticeCard(
                        text = "连接配置有未保存的修改；测试连接、上传、恢复等操作会先要求保存配置。",
                        warning = true
                    )
                }
                Text(
                    "建议使用服务商应用专用密码。请先保存配置；未勾选保存密码时，仅本次应用运行可用。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        message?.let { NoticeCard(it, warning = it.contains("失败")) }
        pendingSavePath?.let { path ->
            GlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (savingDownload) "正在保存下载文件" else "下载文件待保存", style = MaterialTheme.typography.titleLarge)
                    Text("已校验的下载文件会保留到保存成功或明确取消；重新打开本页后可继续保存。")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(enabled = !busy, onClick = {
                            runCatching { saveDownload.launchDocumentPicker(context, pendingSaveFileName) }
                                .onFailure { message = "无法打开保存位置选择器，请重试或取消。" }
                        }) { Text("继续保存") }
                        TextButton(enabled = !busy, onClick = {
                            run { manager.saveDownloadedFile(path, null) }
                        }) { Text("取消保存") }
                    }
                }
            }
        }
        task?.let { current ->
            GlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(webDavActionLabel(current.kind), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    if (networkBusy) {
                        val totalBytes = current.totalBytes ?: 0L
                        if (totalBytes > 0L) {
                            ShitiProgressBar(
                                progress = (current.transferredBytes.toFloat() / totalBytes).coerceIn(0f, 1f),
                                height = 6.dp
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(ShitiRadius.Pill)),
                                strokeCap = StrokeCap.Round
                            )
                        }
                    }
                    Text(current.message.ifBlank { "正在处理，请稍候……" }, style = MaterialTheme.typography.bodyMedium)
                    if (networkBusy) TextButton(onClick = { manager.cancelCurrentTask() }) { Text("取消当前任务") }
                    else TextButton(onClick = { manager.dismissFinishedTask() }) { Text("收起任务提示") }
                }
            }
        }
        GlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("完整备份", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    "包含已保存的题库、图片、错题、收藏和学习记录。OCR 草稿与服务密钥不上传。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ActionPillButton(
                        icon = Icons.Rounded.CloudUpload,
                        text = "上传当前备份",
                        primary = true,
                        enabled = !busy,
                        onClick = { runWithSavedConfig(manager::uploadBackup) }
                    )
                    ActionPillButton(
                        icon = Icons.Rounded.Refresh,
                        text = "刷新云端列表",
                        primary = false,
                        enabled = !busy,
                        onClick = { runWithSavedConfig(manager::refreshBackups) }
                    )
                }
            }
        }
        GlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("云端备份 · ${entries.size} 份", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                if (entries.isEmpty()) {
                    Text(
                        "点击刷新读取远程备份。首次使用时，请先测试连接并创建备份目录。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                entries.forEach { entry ->
                    val sourceLabel = when (entry.source) {
                        "android" -> "Android 原生"
                        "windows" -> "Windows"
                        "web" -> "Web"
                        else -> "来源未知"
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(ShitiRadius.Md),
                        color = ShitiColors.CardWhite62,
                        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSoft)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    entry.createdAt?.let { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(it)) } ?: "时间未知",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                StatusChip(sourceLabel, selected = false)
                            }
                            Text(
                                "${"%.1f".format(entry.sizeBytes / 1048576.0)} MB · ${entry.appVersion}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(entry.fileName, style = MaterialTheme.typography.bodySmall)
                            if (!entry.integrityAvailable) {
                                Text(
                                    "旧备份缺少完整校验信息，无法安全恢复。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ActionPillButton(
                                    icon = Icons.Rounded.Restore,
                                    text = "恢复",
                                    primary = true,
                                    enabled = !busy && entry.integrityAvailable,
                                    onClick = { runWithSavedConfig { manager.prepareRestore(entry) } }
                                )
                                ActionPillButton(
                                    icon = Icons.Rounded.Download,
                                    text = "下载到本地",
                                    primary = false,
                                    enabled = !busy && entry.integrityAvailable,
                                    onClick = {
                                        saveFileName = entry.fileName
                                        runWithSavedConfig { manager.downloadBackup(entry) }
                                    }
                                )
                                TextButton(
                                    enabled = !busy,
                                    onClick = { deleteEntry = entry }
                                ) {
                                    Text("删除", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
        key(settings) { WebDavAutoBackupCard(enabled = !busy) }
        Spacer(Modifier.height(ShitiSpacing.Md))
    }
    if (confirmClearConfig) {
        ShitiDangerConfirmDialog(
            title = "清除云端配置？",
            message = "将删除已保存的 WebDAV 地址、账户与密码，并关闭自动备份。此操作不可撤销；云端已有备份文件不会被删除。",
            confirmText = "确认清除",
            onDismiss = { confirmClearConfig = false },
            onConfirm = { confirmClearConfig = false; clearCloudConfig() }
        )
    }
    prepared?.let { value ->
        if (!confirmOverwrite) AlertDialog(onDismissRequest = { manager.discardPreparedRestore() }, title = { Text("确认恢复方式") },
            text = { Column {
                val preview = value.preview
                Text("${preview.bankCount} 个题库、${preview.questionCount} 道题、${preview.wrongCount} 条错题、${preview.favoriteCount} 条收藏、${preview.recordCount} 条记录。")
                listOf(WebDavRestoreMode.IMPORT_COPY to "导入为副本：保留当前数据", WebDavRestoreMode.REPLACE_CONTENT_KEEP_SETTINGS to "覆盖恢复：替换题库内容，保留本机设置").forEach { (mode, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !busy) { restoreMode = mode }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(restoreMode == mode, onClick = { restoreMode = mode }, enabled = !busy)
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } }, confirmButton = { TextButton(enabled = !busy, onClick = {
                if (restoreMode == WebDavRestoreMode.REPLACE_CONTENT_KEEP_SETTINGS) confirmOverwrite = true
                else run { manager.restorePrepared(value.token, restoreMode, userConfirmed = true) }
            }) { Text("继续") } }, dismissButton = { TextButton(enabled = !busy, onClick = { manager.discardPreparedRestore() }) { Text("取消") } })
        else AlertDialog(onDismissRequest = { confirmOverwrite = false }, title = { Text("覆盖当前题库内容？") },
            text = { Text("当前题库、错题、收藏、斩题和学习记录会被备份内容替换。系统会先保存本地安全备份，失败时回滚；外观与服务配置保持不变。") },
            confirmButton = { TextButton(enabled = !busy, onClick = { run { manager.restorePrepared(value.token, WebDavRestoreMode.REPLACE_CONTENT_KEEP_SETTINGS, true) } }) { Text("确认覆盖恢复") } },
            dismissButton = { TextButton(enabled = !busy, onClick = { confirmOverwrite = false }) { Text("返回选择") } })
    }
    deleteEntry?.let { entry ->
        AlertDialog(onDismissRequest = { deleteEntry = null }, title = { Text("删除云端备份？") }, text = { Text("将删除 ${entry.fileName}，本地题库不会改变。") },
            confirmButton = { TextButton(onClick = { deleteEntry = null; runWithSavedConfig { manager.deleteBackup(entry, true) } }) { Text("确认删除") } },
            dismissButton = { TextButton(onClick = { deleteEntry = null }) { Text("取消") } })
    }
}

internal fun webDavActionLabel(kind: WebDavTaskKind): String = when (kind) {
    WebDavTaskKind.TEST_CONNECTION -> "测试连接"
    WebDavTaskKind.CREATE_DIRECTORY -> "创建远程目录"
    WebDavTaskKind.LIST -> "读取云端备份"
    WebDavTaskKind.UPLOAD -> "上传完整备份"
    WebDavTaskKind.PREVIEW -> "下载与校验备份"
    WebDavTaskKind.DOWNLOAD -> "下载到本地"
    WebDavTaskKind.RESTORE -> "恢复题库内容"
    WebDavTaskKind.DELETE -> "删除云端备份"
    WebDavTaskKind.CLEAN_CACHE -> "清理临时缓存"
}
