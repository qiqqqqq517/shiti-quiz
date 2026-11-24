package com.shiti.quiz.compose.platform

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.shiti.quiz.cloud.webdav.WebDavBackupEntry
import com.shiti.quiz.cloud.webdav.WebDavSettings
import com.shiti.quiz.compose.platform.cloud.*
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
            // 页面退出通过任务 token 取消准备/网络阶段；已经开始的事务必须完成并通知应用壳刷新。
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
    /** 上传、列表、下载和删除一律使用已保存配置，避免把完整备份发到尚未保存的临时地址。 */
    fun networkSaved(label: String, action: (CloudConnection, CloudBackupTask) -> String) {
        try {
            val connection = service.connection()
            run(label) { task -> action(connection, task) }
        } catch (error: Exception) { status = error.message ?: "请先保存 WebDAV 配置和应用密码。" }
    }
    fun targetChanged() { entries = emptyList(); prepared = null; preview = null }
    fun restore(bytes: ByteArray, replace: Boolean) {
        run(if (replace) "正在恢复…" else "正在导入副本…", onSuccess = { prepared = null; preview = null }) { task ->
            service.restore(bytes, replace, task) { committing = true; status = "正在保存本机数据，请等待完成。" }
        }
    }

    if (confirmReplace) AlertDialog(onDismissRequest = { confirmReplace = false }, title = { Text("替换本机全部题库与学习数据？") }, text = { Text("题库、错题、收藏和学习记录会被备份内容替换；备份中的外观与学习偏好也会一并恢复，只有接口凭据不会被覆盖。") },
        confirmButton = { TextButton(enabled = !busy, onClick = { confirmReplace = false; val bytes = prepared ?: return@TextButton; restore(bytes, true) }) { Text("确认替换") } },
        dismissButton = { TextButton(onClick = { confirmReplace = false }) { Text("取消") } })
    deleteEntry?.let { entry -> AlertDialog(onDismissRequest = { deleteEntry = null; deleteSecond = false }, title = { Text(if (deleteSecond) "最后确认删除" else "删除云端备份？") }, text = { Text(entry.fileName) },
        confirmButton = { TextButton(onClick = {
            if (!deleteSecond) deleteSecond = true
            else { deleteEntry = null; deleteSecond = false; networkSaved("正在删除…") { connection, task -> service.delete(entry, connection, task); entries = service.list(connection, task); "云端备份已删除。" } }
        }) { Text(if (deleteSecond) "永久删除" else "继续") } }, dismissButton = { TextButton(onClick = { deleteEntry = null; deleteSecond = false }) { Text("取消") } }) }

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("WebDAV 云端备份", style = MaterialTheme.typography.headlineMedium); Text("通过完整备份交换手机和电脑的题库、图片与学习数据。连接需要 HTTPS。") }
        item { OutlinedTextField(base, { base = it; targetChanged() }, enabled = !busy, label = { Text("服务地址") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
        item { OutlinedTextField(username, { username = it; targetChanged() }, enabled = !busy, label = { Text("用户名") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
        item { OutlinedTextField(directory, { directory = it; targetChanged() }, enabled = !busy, label = { Text("远端目录") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
        item { OutlinedTextField(password, { password = it }, enabled = !busy, label = { Text("应用密码（同一服务账户留空可沿用）") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), singleLine = true) }
        item { Row { Checkbox(rememberPassword, { rememberPassword = it }, enabled = !busy); Text("加密保存应用密码") } }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(enabled = !busy, onClick = {
                val value = draft(); val submittedPassword = password
                run("正在保存配置…", onSuccess = {
                    if (value.rememberPassword) password = ""
                    savedSettings = runCatching { service.settings() }.getOrDefault(value)
                    autoDays = platform.loadSetting("webdav.auto.days")?.toIntOrNull() ?: 0
                }) {
                    service.save(value, submittedPassword); "配置已保存。"
                }
            }) { Text("保存配置") }
            OutlinedButton(enabled = !busy, onClick = { network("正在测试连接…") { connection, task -> service.test(connection, task); "连接正常。" } }) { Text("测试连接") }
            OutlinedButton(enabled = !busy, onClick = { network("正在创建目录…") { connection, task -> service.createDirectory(connection, task); "远端目录已创建。" } }) { Text("创建目录") }
        } }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(enabled = !busy, onClick = { networkSaved("正在上传备份…") { connection, task -> val entry = service.upload(connection, task); entries = service.list(connection, task); "备份已上传：${entry.fileName}" } }) { Text("立即备份") }
            OutlinedButton(enabled = !busy, onClick = { networkSaved("正在读取列表…") { connection, task -> entries = service.list(connection, task); "读取 ${entries.size} 个备份。" } }) { Text("刷新列表") }
            if (busy) OutlinedButton(enabled = !committing, onClick = { status = if (service.cancel()) "正在取消…" else "正在保存本机数据，请等待完成。" }) { Text(if (committing) "正在保存" else "取消任务") }
        } }
        if (configDirty) item { Text("连接配置有未保存的修改；立即备份、刷新、下载和删除会使用已保存的配置，请先保存。", color = MaterialTheme.colorScheme.error) }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        item { Text(status) }
        item { Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("自动备份", style = MaterialTheme.typography.titleLarge)
            Text("电脑应用运行期间检查并执行；应用关闭时不会运行。需要加密保存密码。")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { listOf(0, 1, 7).forEach { days -> FilterChip(autoDays == days, {
                if (days > 0 && runCatching { service.connection() }.isFailure) status = "请先加密保存 WebDAV 配置和应用密码。"
                else {
                    autoDays = days; platform.saveSetting("webdav.auto.days", days.toString())
                    if (platform.loadSetting("webdav.last.success") == null) platform.saveSetting("webdav.last.success", System.currentTimeMillis().toString())
                    status = "自动备份设置已保存。"
                }
            }, enabled = !busy, label = { Text(if (days == 0) "关闭" else "每 $days 天") }) } }
            Row { Checkbox(unmetered, { unmetered = it; platform.saveSetting("webdav.auto.unmetered", it.toString()) }); Text("仅非计费网络") }
            Row { Checkbox(charging, { charging = it; platform.saveSetting("webdav.auto.charging", it.toString()) }); Text("仅接通电源时") }
            Row { Checkbox(prune, { prune = it; platform.saveSetting("webdav.auto.prune", it.toString()) }); Text("自动删除超出保留数量的 Windows 备份") }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { listOf(5, 10, 20).forEach { count -> FilterChip(keepCount == count, { keepCount = count; platform.saveSetting("webdav.auto.keep", count.toString()) }, label = { Text("保留 $count 个") }) } }
            Text("最近自动备份状态：${platform.loadSetting("webdav.auto.status") ?: "尚未执行"}")
        } } }
        preview?.let { value -> item { Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("恢复预览：${value.bankCount} 个题库、${value.questionCount} 道题、${value.assetCount} 张图片")
            Text("错题 ${value.wrongCount} · 收藏 ${value.favoriteCount} · 斩题 ${value.slashedCount} · 记录 ${value.recordCount}")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(enabled = !busy, onClick = { val bytes = prepared ?: return@Button; restore(bytes, false) }) { Text("导入副本") }
                OutlinedButton(enabled = !busy, onClick = { confirmReplace = true }) { Text("替换内容") }
                OutlinedButton(enabled = !busy, onClick = { val bytes = prepared ?: return@OutlinedButton; run("正在保存下载…") { if (platform.saveDocument("拾题云端备份.zip", bytes)) "已保存到所选文件。" else "已取消保存。" } }) { Text("另存为文件") }
            }
        } } } }
        items(entries, key = { it.fileName }) { entry -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(entry.createdAt?.let { SimpleDateFormat("yyyy-MM-dd HH:mm").format(Date(it)) } ?: entry.fileName)
            Text("${entry.source} · ${entry.sizeBytes.coerceAtLeast(0) / 1024} KB · ${if (entry.integrityAvailable) "可校验" else "缺少校验信息"}")
            Text(entry.fileName, style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(enabled = !busy && entry.integrityAvailable, onClick = { networkSaved("正在校验下载…") { connection, task -> val bytes = service.download(entry, connection, task); val value = service.preview(bytes); prepared = bytes; preview = value; "下载和完整性校验完成，请核对后恢复。" } }) { Text("下载与预览") }
                TextButton(enabled = !busy, onClick = { deleteEntry = entry; deleteSecond = false }) { Text("删除") }
            }
        } } }
    }
}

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
                if (days in listOf(1, 7) && System.currentTimeMillis() - last >= days * 86_400_000L && System.currentTimeMillis() - lastAttempt >= 30 * 60_000L &&
                    (!unmeteredRequired || platform.isUnmeteredNetwork()) && (!chargingRequired || platform.isCharging())) {
                    val task = service.newTask()
                    platform.saveSetting("webdav.auto.last.attempt", System.currentTimeMillis().toString())
                    runCatching {
                        val connection = service.connection()
                        val uploaded = service.upload(connection, task)
                        if (platform.loadSetting("webdav.auto.prune") == "true") service.pruneOwnBackups(platform.loadSetting("webdav.auto.keep")?.toIntOrNull()?.takeIf { it in listOf(5, 10, 20) } ?: 10, uploaded.fileName, connection, task)
                    }
                        .onSuccess { platform.saveSetting("webdav.auto.status", "${SimpleDateFormat("MM-dd HH:mm").format(Date())} 备份成功") }
                        .onFailure { platform.saveSetting("webdav.auto.status", "自动备份失败，请在云端备份页面检查连接。") }
                    task.complete()
                }
            }
        }
    }
}
