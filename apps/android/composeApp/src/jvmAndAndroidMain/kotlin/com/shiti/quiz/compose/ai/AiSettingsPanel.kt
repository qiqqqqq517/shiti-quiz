package com.shiti.quiz.compose.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import com.shiti.quiz.compose.ui.ShitiButton as Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.shiti.quiz.compose.ui.ShitiOutlinedButton as OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import com.shiti.quiz.compose.ui.ShitiTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.shiti.quiz.ai.AiFeatureService
import com.shiti.quiz.ai.AiProfile
import com.shiti.quiz.ai.AiProfileStore
import com.shiti.quiz.compose.ui.ShitiCard
import com.shiti.quiz.compose.ui.ShitiIcons
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiSectionHeader
import com.shiti.quiz.compose.ui.ShitiTone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun AiSettingsPanel(
    profileStore: AiProfileStore,
    service: AiFeatureService,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var endpoint by remember(profileStore) { mutableStateOf("") }
    var model by remember(profileStore) { mutableStateOf("") }
    var apiKey by remember(profileStore) { mutableStateOf("") }
    var timeout by remember(profileStore) { mutableStateOf("60") }
    var loading by remember(profileStore) { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    LaunchedEffect(profileStore) {
        try {
            val profile = withContext(Dispatchers.IO) { profileStore.load() }
            profile?.let { endpoint = it.apiBaseUrl; model = it.modelName; apiKey = it.apiKey; timeout = it.timeoutSeconds.toString() }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = aiFailureMessage(failure) }
        finally { loading = false }
    }
    DisposableEffect(profileStore) { onDispose { job?.cancel() } }

    fun profile(): AiProfile {
        require(endpoint.isNotBlank()) { "请填写 AI 接口地址。" }
        require(model.isNotBlank()) { "请填写模型名称。" }
        val seconds = timeout.toIntOrNull()
        require(seconds != null && seconds in 15..180) { "超时需要填写 15–180 之间的秒数。" }
        return AiProfile(endpoint.trim(), apiKey.trim(), model.trim(), seconds)
    }

    fun runOperation(test: Boolean) {
        if (busy || loading) return
        busy = true; error = ""; status = ""
        job = scope.launch {
            var submitted: AiProfile? = null
            try {
                val currentProfile = profile()
                submitted = currentProfile
                if (test) {
                    val result = service.testConnection(currentProfile)
                    ensureActive()
                    status = "连接成功：$result（配置尚未自动保存）"
                } else {
                    withContext(Dispatchers.IO) { profileStore.save(currentProfile) }
                    ensureActive()
                    status = "AI 设置已保存。"
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { error = aiFailureMessage(failure, submitted) }
            finally { busy = false }
        }
    }

    ShitiCard(modifier = modifier) {
        ShitiSectionHeader(
            title = "AI 设置",
            icon = ShitiIcons.Sparkles,
            subtitle = "支持 OpenAI-compatible 接口、本机 Ollama 和 LM Studio；HTTP 仅用于可信内网。密钥保存在当前设备，不随题库导出。"
        )
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        OutlinedTextField(endpoint, { endpoint = it }, label = { Text("API 地址") }, placeholder = { Text("https://api.example.com/v1") }, singleLine = true, enabled = !loading && !busy, shape = com.shiti.quiz.compose.ui.ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { endpoint = "http://127.0.0.1:11434/v1" }, enabled = !loading && !busy) { Text("填入本机 Ollama") }
            OutlinedButton(onClick = { endpoint = "http://127.0.0.1:1234/v1" }, enabled = !loading && !busy) { Text("填入本机 LM Studio") }
        }
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 460.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(model, { model = it }, label = { Text("模型名称") }, singleLine = true, enabled = !loading && !busy, shape = com.shiti.quiz.compose.ui.ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(timeout, { timeout = it }, label = { Text("超时（15–180 秒）") }, singleLine = true, enabled = !loading && !busy, shape = com.shiti.quiz.compose.ui.ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(model, { model = it }, label = { Text("模型名称") }, singleLine = true, enabled = !loading && !busy, shape = com.shiti.quiz.compose.ui.ShitiTextFieldShape, modifier = Modifier.weight(1f))
                    OutlinedTextField(timeout, { timeout = it }, label = { Text("超时（15–180 秒）") }, singleLine = true, enabled = !loading && !busy, shape = com.shiti.quiz.compose.ui.ShitiTextFieldShape, modifier = Modifier.weight(0.6f))
                }
            }
        }
        var showApiKey by remember { mutableStateOf(false) }
        OutlinedTextField(
            apiKey, { apiKey = it },
            label = { Text("API Key（本地服务可留空）") },
            visualTransformation = if (showApiKey) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = { TextButton(onClick = { showApiKey = !showApiKey }) { Text(if (showApiKey) "隐藏" else "显示") } },
            singleLine = true, enabled = !loading && !busy,
            shape = com.shiti.quiz.compose.ui.ShitiTextFieldShape,
            modifier = Modifier.fillMaxWidth()
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { runOperation(false) }, enabled = !loading && !busy) { Text("保存设置") }
            OutlinedButton(onClick = { runOperation(true) }, enabled = !loading && !busy) { Text("测试连接") }
            TextButton(onClick = { confirmClear = true }, enabled = !loading && !busy) { Text("清除本机配置", color = MaterialTheme.colorScheme.error) }
            if (busy) OutlinedButton(onClick = { job?.cancel(); status = "操作已停止。" }) { Text("停止") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotBlank()) ShitiNoticeBanner(status, ShitiTone.Success)
        AiWarning(error)
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("清除本机 AI 配置") },
        text = { Text("将移除已保存的接口、模型和密钥，题库内容不受影响。") },
        confirmButton = {
            TextButton(onClick = {
                confirmClear = false
                job = scope.launch {
                    busy = true; error = ""; status = ""
                    try {
                        withContext(Dispatchers.IO) { profileStore.clear() }
                        ensureActive()
                        endpoint = ""; model = ""; apiKey = ""; timeout = "60"; status = "本机 AI 配置已清除。"
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) { error = aiFailureMessage(failure) }
                    finally { busy = false }
                }
            }) { Text("确认清除", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } }
    )
}
