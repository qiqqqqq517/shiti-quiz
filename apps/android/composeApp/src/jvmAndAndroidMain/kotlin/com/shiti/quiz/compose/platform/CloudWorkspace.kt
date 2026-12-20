package com.shiti.quiz.compose.platform

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import com.shiti.quiz.compose.ui.ShitiButton as Button
import com.shiti.quiz.compose.ui.ShitiFilterChip as FilterChip
import com.shiti.quiz.compose.ui.ShitiOutlinedButton as OutlinedButton
import com.shiti.quiz.compose.ui.ShitiTextButton as TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.shiti.quiz.cloud.webdav.WebDavBackupEntry
import com.shiti.quiz.cloud.webdav.WebDavSettings
import com.shiti.quiz.compose.platform.cloud.*
import com.shiti.quiz.compose.ui.ShitiCard
import com.shiti.quiz.compose.ui.ShitiCheckRow
import com.shiti.quiz.compose.ui.ShitiIcons
import com.shiti.quiz.compose.ui.ShitiLazyPage
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiPageHeader
import com.shiti.quiz.compose.ui.ShitiSectionHeader
import com.shiti.quiz.compose.ui.ShitiStatusBadge
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.data.BackupPreview
import com.shiti.quiz.data.QuizDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CloudWorkspace(database: QuizDatabase, platform: PlatformServices, onChanged: () -> Unit) {
    val service = remember(database, platform) { CloudBackupService(database, platform) }
    val settings = remember(service) { runCatching { service.settings() }.getOrDefault(WebDavSettings()) }
    var savedSettings by remember(service) { mutableStateOf(settings) }
    val scope = rememberCoroutineScope()
    var base by remember { mutableStateOf(settings.baseUrl) }
    var username by remember { mutableStateOf(settings.username) }
    var directory by remember { mutableStateOf(settings.remoteDirectory) }
    var password by remember { mutableStateOf("") }
    var rememberPassword by remember { mutableStateOf(settings.rememberPassword) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var committing by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf(emptyList<WebDavBackupEntry>()) }
    var prepared by remember { mutableStateOf<ByteArray?>(null) }
    var preview by remember { mutableStateOf<BackupPreview?>(null) }
    var confirmReplace by remember { mutableStateOf(false) }
    var deleteEntry by remember { mutableStateOf<WebDavBackupEntry?>(null) }
    var deleteSecond by remember { mutableStateOf(false) }
    var autoDays by remember { mutableStateOf(platform.loadSetting("webdav.auto.days")?.toIntOrNull() ?: 0) }
    var unmetered by remember { mutableStateOf(platform.loadSetting("webdav.auto.unmetered") != "false") }
    var charging by remember { mutableStateOf(platform.loadSetting("webdav.auto.charging") == "true") }
    var prune by remember { mutableStateOf(platform.loadSetting("webdav.auto.prune") == "true") }
    var keepCount by remember { mutableStateOf(platform.loadSetting("webdav.auto.keep")?.toIntOrNull()?.takeIf { it in listOf(5, 10, 20) } ?: 10) }
    DisposableEffect(service) { onDispose { service.cancel() } }
    val changed by rememberUpdatedState(onChanged)

    fun run(label: String, onSuccess: () -> Unit = {}, action: (CloudBackupTask) -> String) {
        if (busy) return
        val task = service.newTask()
        busy = true; committing = false; status = label
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable + Dispatchers.IO) {
                val result = runCatching { task.checkCancelled(); action(task) }
                task.complete()
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    result.onSuccess { status = it; onSuccess(); changed() }
                        .onFailure { status = if (it is java.util.concurrent.CancellationException) "云端任务已取消。" else it.message ?: "云端操作失败。" }
                    busy = false; committing = false
                }
            }
        }
    }
    fun draft() = WebDavSettings(base, username, directory, rememberPassword)
    val configDirty = base != savedSettings.baseUrl || username != savedSettings.username ||
        directory != savedSettings.remoteDirectory || rememberPassword != savedSettings.rememberPassword || password.isNotEmpty()
    fun network(label: String, action: (CloudConnection, CloudBackupTask) -> String) {
        try {
            val connection = service.connection(draft(), password)
            run(label) { task -> action(connection, task) }
        } catch (error: Exception) { status = error.message ?: "请检查 WebDAV 配置。" }
    }
    fun networkSaved(label: String, action: (CloudConnection, CloudBackupTask) -> String) {
        try {
            val connection = service.connection()
            run(label) { task -> action(connection, task) }
        } catch (error: Exception) { status = error.message ?: "请先保存 WebDAV 配置和应用密码。" }
    }
    fun targetChanged() {
        entries = emptyList(); prepared = null; preview = null; deleteEntry = null; deleteSecond = false
    }
    fun restore(bytes: ByteArray, replace: Boolean) {
        run(if (replace) "正在恢复…" else "正在导入副本…", onSuccess = { prepared = null; preview = null }) { task ->
            service.restore(bytes, replace, task) { committing = true; status = "正在保存本机数据，请等待完成。" }
        }
    }

    if (confirmReplace) AlertDialog(
        onDismissRequest = { confirmReplace = false },
        title = { Text("替换本机全部题库与学习数据？") },
        text = { Text("题库、错题、收藏和学习记录会被备份内容替换；备份中的外观与学习偏好也会一并恢复，只有接口凭据不会被覆盖。") },
        confirmButton = { TextButton(enabled = !busy, onClick = { confirmReplace = false; val bytes = prepared ?: return@TextButton; restore(bytes, true) }) { Text("确认替换", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmReplace = false }) { Text("取消") } }
    )
    deleteEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleteEntry = null; deleteSecond = false },
            title = { Text(if (deleteSecond) "最后确认删除" else "删除云端备份？") },
            text = { Text(entry.fileName) },
            confirmButton = {
                TextButton(onClick = {
                    if (!deleteSecond) deleteSecond = true
                    else { deleteEntry = null; deleteSecond = false; networkSaved("正在删除…") { connection, task -> service.delete(entry, connection, task); entries = service.list(connection, task); "云端备份已删除。" } }
                }) { Text(if (deleteSecond) "永久删除" else "继续", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteEntry = null; deleteSecond = false }) { Text("取消") } }
        )
    }

    ShitiLazyPage {
        item {
            ShitiPageHeader(
                kicker = "云端备份",
                title = "WebDAV 云端备份",
                subtitle = "通过完整备份交换手机和电脑的题库、图片与学习数据。连接需要 HTTPS。"
            )
        }
        item {
            ShitiCard {
                ShitiSectionHeader("服务器配置", icon = ShitiIcons.CloudUpload)
                OutlinedTextField(base, { base = it; targetChanged() }, enabled = !busy, label = { Text("服务地址") }, shape = com.shiti.quiz.compose.ui.ShitiTextFieldShape, modifier = Modifier.fillMaxWidth(), singleLine = true)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth < 460.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(username, { username = it; targetChanged() }, enabled = !busy, label = { Text("用户名") }, shape = com.shiti.quiz.compose.ui.ShitiTextFieldShape, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            OutlinedTextField(directory, { directory = it; targetChanged() }, enabled = !busy, label = { Text("远端目录") }, shape = com.shiti.quiz.compose.ui.ShitiTextFieldShape, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(username, { username = it; targetChanged() }, enabled = !busy, label = { Text("用户名") }, shape = com.shiti.quiz.compose.ui.ShitiTextFieldShape, modifier = Modifier.weight(1f), singleLine = true)
                            OutlinedTextField(directory, { directory = it; targetChanged() }, enabled = !busy, label = { Text("远端目录") }, shape = com.shiti.quiz.compose.ui.ShitiTextFieldShape, modifier = Modifier.weight(1f), singleLine = true)
                        }
                    }
                }
                var showPassword by remember { mutableStateOf(false) }
                OutlinedTextField(
                    password, { password = it }, enabled = !busy,
                    label = { Text("应用密码（同一服务账户留空可沿用）") },
                    visualTransformation = if (showPassword) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = { TextButton(onClick = { showPassword = !showPassword }) { Text(if (showPassword) "隐藏" else "显示") } },
                    shape = com.shiti.quiz.compose.ui.ShitiTextFieldShape,
                    modifier = Modifier.fillMaxWidth(), singleLine = true
                )
                ShitiCheckRow(rememberPassword, { rememberPassword = it }, "加密保存应用密码到本机", enabled = !busy)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(enabled = !busy, onClick = {
                        val value = draft(); val submittedPassword = password
                        run("正在保存配置…", onSuccess = {
                            if (value.rememberPassword) password = ""
                            val refreshed = runCatching { service.settings() }.getOrDefault(value)
                            val targetChangedAfterSave = webDavTargetChanged(savedSettings, refreshed)
                            savedSettings = refreshed
                            if (targetChangedAfterSave) {
                                entries = emptyList(); prepared = null; preview = null; deleteEntry = null; deleteSecond = false
                            }
                            autoDays = platform.loadSetting("webdav.auto.days")?.toIntOrNull() ?: 0
                        }) {
                            service.save(value, submittedPassword); "配置已保存。"
                        }
                    }) { Text("保存配置") }
                    OutlinedButton(enabled = !busy, onClick = { network("正在测试连接…") { connection, task -> service.test(connection, task); "连接正常。" } }) { Text("测试连接") }
                    OutlinedButton(enabled = !busy, onClick = { network("正在创建目录…") { connection, task -> service.createDirectory(connection, task); "远端目录已创建。" } }) { Text("创建目录") }
                }
                if (configDirty) ShitiNoticeBanner("连接配置有未保存的修改；立即备份、刷新、下载和删除会使用已保存的配置，请先保存。", ShitiTone.Warning)
            }
        }
        item {
            ShitiCard {
                ShitiSectionHeader("云端同步操作", icon = ShitiIcons.History)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(enabled = !busy, onClick = { networkSaved("正在上传备份…") { connection, task -> val entry = service.upload(connection, task); entries = service.list(connection, task); "备份已上传：${entry.fileName}" } }) { Text("立即备份") }
                    OutlinedButton(enabled = !busy, onClick = { networkSaved("正在读取列表…") { connection, task -> entries = service.list(connection, task); "读取 ${entries.size} 个备份。" } }) { Text("刷新列表") }
                    if (busy) OutlinedButton(enabled = !committing, onClick = { status = if (service.cancel()) "正在取消…" else "正在保存本机数据，请等待完成。" }) { Text(if (committing) "正在保存" else "取消任务") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (status.isNotBlank()) {
                    val tone = when {
                        status.contains("失败") || status.contains("请先") -> ShitiTone.Error
                        status.contains("取消") -> ShitiTone.Neutral
                        else -> ShitiTone.Primary
                    }
                    ShitiNoticeBanner(status, tone)
                }
            }
        }
        item {
            ShitiCard {
                ShitiSectionHeader("自动备份", icon = ShitiIcons.Timer, subtitle = "应用运行期间检查并执行，需先加密保存密码。")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(0, 1, 7).forEach { days ->
                        FilterChip(autoDays == days, {
                            if (days > 0 && runCatching { service.connection() }.isFailure) status = "请先加密保存 WebDAV 配置和应用密码。"
                            else {
                                autoDays = days; platform.saveSetting("webdav.auto.days", days.toString())
                                if (platform.loadSetting("webdav.last.success") == null) platform.saveSetting("webdav.last.success", System.currentTimeMillis().toString())
                                status = "自动备份设置已保存。"
                            }
                        }, enabled = !busy, label = { Text(if (days == 0) "关闭" else "每 $days 天") })
                    }
                }
                ShitiCheckRow(unmetered, { unmetered = it; platform.saveSetting("webdav.auto.unmetered", it.toString()) }, "仅非计费网络")
                ShitiCheckRow(charging, { charging = it; platform.saveSetting("webdav.auto.charging", it.toString()) }, "仅接通电源时")
                ShitiCheckRow(prune, { prune = it; platform.saveSetting("webdav.auto.prune", it.toString()) }, "自动删除超出保留数量的 Windows 备份")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(5, 10, 20).forEach { count ->
                        FilterChip(keepCount == count, { keepCount = count; platform.saveSetting("webdav.auto.keep", count.toString()) }, label = { Text("保留 $count 个") })
                    }
                }
                Text("最近自动备份状态：${platform.loadSetting("webdav.auto.status") ?: "尚未执行"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        preview?.let { value ->
            item {
                ShitiCard(tone = ShitiTone.Primary) {
                    Text("恢复预览：${value.bankCount} 个题库、${value.questionCount} 道题、${value.assetCount} 张图片", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("错题 ${value.wrongCount} · 收藏 ${value.favoriteCount} · 斩题 ${value.slashedCount} · 记录 ${value.recordCount}")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(enabled = !busy, onClick = { val bytes = prepared ?: return@Button; restore(bytes, false) }) { Text("导入副本") }
                        OutlinedButton(enabled = !busy, onClick = { confirmReplace = true }) { Text("替换内容") }
                        OutlinedButton(enabled = !busy, onClick = { val bytes = prepared ?: return@OutlinedButton; run("正在保存下载…") { if (platform.saveDocument("拾题云端备份.zip", bytes)) "已保存到所选文件。" else "已取消保存。" } }) { Text("另存为文件") }
                    }
                }
            }
        }
        items(entries, key = { it.fileName }) { entry ->
            ShitiCard(contentPadding = 16.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = entry.createdAt?.let { SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(Date(it)) } ?: entry.fileName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    ShitiStatusBadge(if (entry.integrityAvailable) "可校验" else "缺少校验", if (entry.integrityAvailable) ShitiTone.Success else ShitiTone.Warning)
                }
                Text("${entry.source} · ${entry.sizeBytes.coerceAtLeast(0) / 1024} KB · ${entry.fileName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(enabled = !busy && entry.integrityAvailable, onClick = {
                        prepared = null
                        preview = null
                        networkSaved("正在校验下载…") { connection, task ->
                            val bytes = service.download(entry, connection, task)
                            val value = service.preview(bytes)
                            prepared = bytes
                            preview = value
                            "下载和完整性校验完成，请核对后恢复。"
                        }
                    }) { Text("下载与预览") }
                    TextButton(enabled = !busy, onClick = { deleteEntry = entry; deleteSecond = false }) { Text("删除", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
}

/** 连接目标变化后，旧目标加载的列表、预览和待删除项必须丢弃。 */
internal fun webDavTargetChanged(before: WebDavSettings, after: WebDavSettings): Boolean =
    before.baseUrl != after.baseUrl || before.username != after.username ||
        before.remoteDirectory != after.remoteDirectory

/** 应由应用壳持有，切换页面仍继续调度；关闭应用后停止。 */
@Composable
fun PlatformAutoBackup(database: QuizDatabase, platform: PlatformServices) {
    val service = remember(database, platform) { CloudBackupService(database, platform) }
    DisposableEffect(service) { onDispose { service.cancel() } }
    LaunchedEffect(service) {
        while (true) {
            delay(60_000)
            withContext(Dispatchers.IO) {
                val days = platform.loadSetting("webdav.auto.days")?.toIntOrNull() ?: 0
                val last = platform.loadSetting("webdav.last.success")?.toLongOrNull() ?: 0
                val lastAttempt = platform.loadSetting("webdav.auto.last.attempt")?.toLongOrNull() ?: 0
                val unmeteredRequired = platform.loadSetting("webdav.auto.unmetered") != "false"
                val chargingRequired = platform.loadSetting("webdav.auto.charging") == "true"
                if (desktopAutoBackupDue(days, System.currentTimeMillis(), last, lastAttempt) &&
                    (!unmeteredRequired || platform.isUnmeteredNetwork()) && (!chargingRequired || platform.isCharging())
                ) {
                    val task = service.newTask()
                    platform.saveSetting("webdav.auto.last.attempt", System.currentTimeMillis().toString())
                    runCatching {
                        val connection = service.connection()
                        val uploaded = service.upload(connection, task)
                        if (platform.loadSetting("webdav.auto.prune") == "true") service.pruneOwnBackups(platform.loadSetting("webdav.auto.keep")?.toIntOrNull()?.takeIf { it in listOf(5, 10, 20) } ?: 10, uploaded.fileName, connection, task)
                    }
                        .onSuccess { platform.saveSetting("webdav.auto.status", "${SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault()).format(Date())} 备份成功") }
                        .onFailure { platform.saveSetting("webdav.auto.status", "自动备份失败，请在云端备份页面检查连接。") }
                    task.complete()
                }
            }
        }
    }
}
