package com.shiti.quiz.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import com.shiti.quiz.ui.components.shitiNoRippleClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import com.shiti.quiz.R
import com.shiti.quiz.ai.ShitiAiClient
import com.shiti.quiz.state.QuizBank
import com.shiti.quiz.importer.assets.BoundedImportReader
import com.shiti.quiz.state.BackupExportException
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.ui.components.ActionPillButton
import com.shiti.quiz.ui.components.launchDocumentPicker
import com.shiti.quiz.ui.components.GlassCard
import com.shiti.quiz.ui.components.NoticeCard
import com.shiti.quiz.ui.components.ShitiBrandHeroCard
import com.shiti.quiz.ui.components.ShitiDangerConfirmDialog
import com.shiti.quiz.ui.components.ShitiHeader
import com.shiti.quiz.ui.components.ShitiIconBadge
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiMotion
import com.shiti.quiz.ui.theme.ShitiRadius
import com.shiti.quiz.ui.theme.ShitiSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MeScreen(
    onOpenAppearancePreference: () -> Unit,
    onOpenPracticePreference: () -> Unit,
    onOpenWrongBookPreference: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onOpenDataManagement: () -> Unit,
    onOpenStandardFormat: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(
                start = ShitiDimens.PageHorizontalPadding,
                top = ShitiDimens.PageVerticalPadding,
                end = ShitiDimens.PageHorizontalPadding,
                bottom = ShitiSpacing.Xxl
            ),
        verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)
    ) {
        ShitiHeader(
            kicker = "我的",
            title = "设置与资料",
            subtitle = "",
            trailing = {
                Surface(
                    modifier = Modifier
                        .size(42.dp)
                        .shitiNoRippleClickable {
                            QuizRepository.setDarkThemeEnabled(context, !QuizRepository.darkThemeEnabled)
                        },
                    shape = CircleShape,
                    color = ShitiColors.CardSoft,
                    border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSoft)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (QuizRepository.darkThemeEnabled) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = if (QuizRepository.darkThemeEnabled) "切换浅色模式" else "切换暗夜模式",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        )
        ShitiBrandHeroCard(contentPadding = ShitiSpacing.Lg) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ShitiSpacing.Md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(ShitiRadius.Pill),
                        color = ShitiColors.HeroOverlayGlass,
                        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.HeroOverlayBorder)
                    ) {
                        Text(
                            text = "本地学习档案",
                            style = MaterialTheme.typography.labelSmall,
                            color = ShitiColors.HeroTextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = "拾题 · 专注自主刷题",
                        style = MaterialTheme.typography.titleLarge,
                        color = ShitiColors.HeroTextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "自导入题库 · 练习 · 考试 · 本地存储",
                        style = MaterialTheme.typography.bodySmall,
                        color = ShitiColors.HeroTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (QuizRepository.shitiModeEnabled) {
                    Surface(
                        modifier = Modifier.size(74.dp),
                        shape = RoundedCornerShape(22.dp),
                        color = Color.White.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.34f))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Image(
                                painter = painterResource(R.drawable.illus_me_settings),
                                contentDescription = null,
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(RoundedCornerShape(16.dp)),
                                contentScale = ContentScale.Fit
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "题库" to QuizRepository.banks.size.toString(),
                    "学习记录" to QuizRepository.studyRecords.size.toString(),
                    "重点收藏" to QuizRepository.favoriteQuestions.size.toString()
                ).forEach { (label, valText) ->
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        color = ShitiColors.HeroOverlayGlass,
                        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.HeroOverlayBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = valText,
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                color = ShitiColors.HeroTextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = ShitiColors.HeroTextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Sm)) {
            Text(
                text = "个性化与学习",
                style = MaterialTheme.typography.labelLarge,
                color = ShitiColors.TextSecondary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 6.dp)
            )
            GlassCard(contentPadding = 14.dp) {
                FeaturePlanStrip(
                    icon = Icons.Rounded.Palette,
                    title = "外观偏好",
                    desc = "主题、动画、开屏图和图标。",
                    iconTint = MaterialTheme.colorScheme.primary,
                    iconBadgeColor = ShitiColors.IconBadgePrimary,
                    onClick = onOpenAppearancePreference
                )
                HorizontalDivider(color = ShitiColors.DividerSubtle)
                FeaturePlanStrip(
                    icon = Icons.Rounded.Tune,
                    title = "刷题偏好",
                    desc = "答题方式、组题与切题设置。",
                    iconTint = ShitiColors.StateSuccess,
                    iconBadgeColor = ShitiColors.IconBadgeSuccess,
                    onClick = onOpenPracticePreference
                )
                HorizontalDivider(color = ShitiColors.DividerSubtle)
                FeaturePlanStrip(
                    icon = Icons.AutoMirrored.Rounded.FactCheck,
                    title = "错题本",
                    desc = "错题收录、掌握与智能复习。",
                    iconTint = ShitiColors.StateDanger,
                    iconBadgeColor = ShitiColors.IconBadgeDanger,
                    onClick = onOpenWrongBookPreference
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Sm)) {
            Text(
                text = "智能与数据",
                style = MaterialTheme.typography.labelLarge,
                color = ShitiColors.TextSecondary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 6.dp)
            )
            GlassCard(contentPadding = 14.dp) {
                FeaturePlanStrip(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "AI 设置",
                    desc = "接口配置、导入辅助与题目分析。",
                    iconTint = ShitiColors.AccentViolet,
                    iconBadgeColor = ShitiColors.IconBadgeViolet,
                    onClick = onOpenAiSettings
                )
                HorizontalDivider(color = ShitiColors.DividerSubtle)
                FeaturePlanStrip(
                    icon = Icons.Rounded.Storage,
                    title = "数据管理",
                    desc = "题库导入导出、备份与清理。",
                    iconTint = MaterialTheme.colorScheme.primary,
                    iconBadgeColor = ShitiColors.IconBadgePrimary,
                    onClick = onOpenDataManagement
                )
                HorizontalDivider(color = ShitiColors.DividerSubtle)
                FeaturePlanStrip(
                    icon = Icons.AutoMirrored.Rounded.Article,
                    title = "标准导入格式",
                    desc = "查看题库、答案与解析格式。",
                    iconTint = ShitiColors.StateWarning,
                    iconBadgeColor = ShitiColors.IconBadgeWarm,
                    onClick = onOpenStandardFormat
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Sm)) {
            Text(
                text = "应用信息",
                style = MaterialTheme.typography.labelLarge,
                color = ShitiColors.TextSecondary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 6.dp)
            )
            GlassCard(contentPadding = 14.dp) {
                FeaturePlanStrip(
                    icon = Icons.Rounded.Info,
                    title = "关于 拾题",
                    desc = "版本、项目与开源信息。",
                    iconTint = MaterialTheme.colorScheme.primary,
                    iconBadgeColor = ShitiColors.IconBadgePrimary,
                    onClick = onOpenAbout
                )
            }
        }
    }
}


@Composable
fun DataManagementScreen(
    onBack: () -> Unit,
    onOpenCloudBackup: () -> Unit
) {
    DataManagementScreenImpl(onBack, onOpenCloudBackup, exportTestHooks = null)
}

@Composable
internal fun DataManagementScreenForTest(
    onBack: () -> Unit,
    onOpenCloudBackup: () -> Unit,
    exportTestHooks: BackupExportTestHooks
) {
    DataManagementScreenImpl(onBack, onOpenCloudBackup, exportTestHooks)
}

internal data class BackupExportTestHooks(
    val beforeEncode: (() -> Unit)? = null,
    val beforeCacheWrite: ((File, ByteArray) -> Unit)? = null,
    val beforeProviderWrite: ((Context, Uri, File) -> Unit)? = null,
    val beforePickerFailureCleanup: (() -> Unit)? = null
)

internal class BackupExportViewModel : ViewModel() {
    var encodingBackup by mutableStateOf(false)
        private set
    var pendingFileName by mutableStateOf<String?>(null)
        private set
    var pendingPickerLaunchFileName by mutableStateOf<String?>(null)
        private set
    var statusMessage by mutableStateOf<String?>(null)
        private set
    var restoreBackupPreferences by mutableStateOf(false)
        private set
    var importingBackup by mutableStateOf(false)
        private set
    private var reservation: Any? = null
    private var stagedFile: File? = null
    var pendingDisplayFileName: String? = null
        private set

    override fun onCleared() {
        stagedFile?.let { runCatching { it.delete() } }
        stagedFile = null
    }

    fun reserve(): Any? {
        if (encodingBackup || pendingFileName != null) return null
        return Any().also {
            reservation = it
            encodingBackup = true
            statusMessage = null
        }
    }

    fun stageForPicker(token: Any, file: File, displayFileName: String) {
        if (reservation !== token) return
        stagedFile = file
        pendingDisplayFileName = displayFileName
        pendingFileName = file.name
        pendingPickerLaunchFileName = file.name
        release(token)
    }

    fun markPickerLaunched(fileName: String) {
        if (pendingPickerLaunchFileName == fileName) pendingPickerLaunchFileName = null
    }

    fun failPickerLaunch(fileName: String, message: String) {
        if (pendingFileName == fileName) pendingFileName = null
        if (pendingPickerLaunchFileName == fileName) pendingPickerLaunchFileName = null
        if (stagedFile?.name == fileName) {
            stagedFile = null
            pendingDisplayFileName = null
        }
        statusMessage = message
    }

    fun finishPickerResult(fileName: String?, message: String) {
        if (fileName != null && pendingFileName == fileName) pendingFileName = null
        if (fileName != null && pendingPickerLaunchFileName == fileName) pendingPickerLaunchFileName = null
        if (stagedFile?.name == fileName) {
            stagedFile = null
            pendingDisplayFileName = null
        }
        statusMessage = message
    }

    fun setStatus(message: String) { statusMessage = message }

    fun updateRestoreBackupPreferences(enabled: Boolean) {
        restoreBackupPreferences = enabled
    }

    fun beginBackupImport(): Boolean {
        if (importingBackup) return false
        importingBackup = true
        statusMessage = "正在后台读取并导入备份…"
        return true
    }

    fun finishBackupImport(message: String) {
        importingBackup = false
        statusMessage = message
    }

    fun release(token: Any) {
        if (reservation === token) {
            reservation = null
            encodingBackup = false
        }
    }
}

@Composable
private fun DataManagementScreenImpl(
    onBack: () -> Unit,
    onOpenCloudBackup: () -> Unit,
    exportTestHooks: BackupExportTestHooks?
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val activity = remember(context) { context.backupExportActivity() }
    val exportViewModel = remember(activity) {
        (activity as? ViewModelStoreOwner)?.let { owner -> ViewModelProvider(owner)[BackupExportViewModel::class.java] }
            ?: BackupExportViewModel()
    }
    var showBankExportDialog by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    var showClearSecondDialog by remember { mutableStateOf(false) }
    val restoreBackupPreferences = exportViewModel.restoreBackupPreferences
    val importingBackup = exportViewModel.importingBackup
    var selectedBankIds by remember { mutableStateOf(QuizRepository.banks.map { it.id }.toSet()) }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val fileName = exportViewModel.pendingFileName
        val file = fileName?.let { File(context.cacheDir, it) }
        exportViewModel.viewModelScope.launch {
            var result = if (uri == null) "已取消导出。" else "导出失败：无法写入文件。"
            try {
                result = withContext(Dispatchers.IO) {
                    when {
                        uri == null -> "已取消导出。"
                        file == null || !file.isFile -> "导出失败：待导出的备份已失效，请重新导出。"
                        else -> {
                            exportTestHooks?.beforeProviderWrite?.invoke(context.applicationContext, uri, file)
                            if (writeBackupFileToUri(context.applicationContext, uri, file)) {
                                "已导出 ZIP 备份到所选位置。"
                            } else {
                                "导出失败：无法写入文件。"
                            }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                result = "导出失败：无法写入文件。"
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { file?.let { runCatching { it.delete() } } }
                exportViewModel.finishPickerResult(fileName, result)
            }
        }
    }

    LaunchedEffect(exportViewModel.pendingPickerLaunchFileName) {
        val fileName = exportViewModel.pendingPickerLaunchFileName ?: return@LaunchedEffect
        exportViewModel.markPickerLaunched(fileName)
        val launchFailure = try {
            if (createDocumentLauncher.launchDocumentPicker(context, exportViewModel.pendingDisplayFileName ?: fileName)) null
            else "无法打开系统文件选择器，请检查系统文件应用后重试。"
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            "无法创建备份。"
        }
        if (launchFailure != null) {
            val beforeCleanup = exportTestHooks?.beforePickerFailureCleanup
            exportViewModel.viewModelScope.launch {
                withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { beforeCleanup?.invoke() }
                    runCatching { File(appContext.cacheDir, fileName).delete() }
                }
                exportViewModel.failPickerLaunch(fileName, "导出失败：$launchFailure")
            }
        }
    }

    fun exportBackup(fileName: String, snapshot: () -> com.shiti.quiz.state.BackupExportSnapshot) {
        val reservation = exportViewModel.reserve() ?: return
        val frozenSnapshot = try {
            snapshot()
        } catch (error: Exception) {
            exportViewModel.release(reservation)
            exportViewModel.setStatus("导出失败：" + if (error is BackupExportException) error.message else "无法创建备份。")
            return
        }
        exportViewModel.viewModelScope.launch {
            var stagedFile: File? = null
            try {
                val file = withContext(Dispatchers.IO) {
                    exportTestHooks?.beforeEncode?.invoke()
                    val bytes = QuizRepository.encodeBackupExport(frozenSnapshot)
                    File.createTempFile("shiti-backup-export-", ".zip", appContext.cacheDir).also { staged ->
                        stagedFile = staged
                        exportTestHooks?.beforeCacheWrite?.invoke(staged, bytes)
                        staged.writeBytes(bytes)
                    }
                }
                withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                    exportViewModel.stageForPicker(reservation, file, fileName)
                }
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable + Dispatchers.IO) { stagedFile?.let { runCatching { it.delete() } } }
                throw cancelled
            } catch (error: Exception) {
                withContext(NonCancellable + Dispatchers.IO) { stagedFile?.let { runCatching { it.delete() } } }
                exportViewModel.setStatus("导出失败：" + if (error is BackupExportException) error.message else "无法创建备份。")
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { runCatching { frozenSnapshot.assetLease.close() } }
                exportViewModel.release(reservation)
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (!exportViewModel.beginBackupImport()) return@rememberLauncherForActivityResult
        val restorePreferences = exportViewModel.restoreBackupPreferences
        exportViewModel.viewModelScope.launch {
            var resultText: String? = null
            try {
                val input = withContext(Dispatchers.IO) {
                    val fileName = queryDisplayName(context, uri)
                    val fileSizeCheck = checkBackupFileSize(context, uri, fileName)
                    Triple(fileName, fileSizeCheck, if (fileSizeCheck.blockMessage == null)
                        readBackupBytesFromUri(context, uri, fileName) else null)
                }
                val (fileName, fileSizeCheck, bytes) = input
                resultText = if (fileSizeCheck.blockMessage != null) fileSizeCheck.blockMessage else if (bytes == null || bytes.isEmpty()) {
                    "导入失败：没有读取到有效内容。"
                } else {
                    val result = QuizRepository.importBackupBytesInBackground(context, fileName, bytes, restorePreferences)
                    fileSizeCheck.warnMessage?.let { "$it\n$result" } ?: result
                }
            } catch (_: BoundedImportReader.FileTooLargeException) {
                resultText = "导入失败：备份文件过大。ZIP 最多 100 MiB，JSON 最多 150 MiB。"
            } catch (cancelled: CancellationException) {
                resultText = "导入已取消。"
                throw cancelled
            } catch (error: Exception) {
                resultText = "导入失败：${error.message ?: "无法读取或恢复备份。"}"
            } finally {
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    exportViewModel.finishBackupImport(resultText ?: "导入失败：操作未完成，请重试。")
                }
            }
            selectedBankIds = QuizRepository.banks.map { it.id }.toSet()
        }
    }

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = ShitiDimens.PageHorizontalPadding,
                vertical = ShitiDimens.PageVerticalPadding
            ),
        verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)
    ) {
        ShitiHeader(
            kicker = "数据管理",
            title = "数据管理",
            subtitle = "管理本地题库导入、导出、备份和清除。",
            trailing = { BackToSettingsButton(onBack = onBack) }
        )

        GlassCard {
            Text(
                text = "题库与备份",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { exportViewModel.updateRestoreBackupPreferences(!restoreBackupPreferences) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = restoreBackupPreferences, onCheckedChange = exportViewModel::updateRestoreBackupPreferences)
                Text("导入时同时恢复备份中的学习与外观偏好（不含接口和密钥）", style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DataActionTile(
                    icon = Icons.Rounded.FileUpload,
                    title = "导入题库",
                    desc = "导入 ZIP / JSON",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = { importBackupLauncher.launchDocumentPicker(context, arrayOf("application/zip", "application/json", "text/*", "*/*")) }
                )
                DataActionTile(
                    icon = Icons.Rounded.FileDownload,
                    title = "导出题库",
                    desc = "多选导出",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = {
                        selectedBankIds = QuizRepository.banks.map { it.id }.toSet()
                        showBankExportDialog = true
                    }
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DataActionTile(
                    icon = Icons.Rounded.Archive,
                    title = "导出全部",
                    desc = "完整备份",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = {
                        exportBackup(
                            "shiti_full_backup_${backupTimeStamp()}.zip",
                            QuizRepository::snapshotFullBackupExport
                        )
                    }
                )
                DataActionTile(
                    icon = Icons.Rounded.DeleteOutline,
                    title = "清除数据",
                    desc = "需二次确认",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    warning = true,
                    onClick = { showClearDialog = true }
                )
            }

            exportViewModel.statusMessage?.let { message ->
                Spacer(Modifier.height(10.dp))
                NoticeCard(text = message, warning = message.contains("失败") || message.contains("清除"))
            }
        }
        GlassCard {
            FeaturePlanStrip(icon = Icons.Rounded.CloudUpload, title = "云端备份", desc = "WebDAV 备份与恢复。", onClick = onOpenCloudBackup)
        }
    }

    if (importingBackup) {
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            title = { Text("正在导入备份") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator()
                    Text("正在后台校验和保存数据，请稍候。")
                }
            },
            confirmButton = {}
        )
    }
    if (showBankExportDialog) {
        BankExportDialog(
            banks = QuizRepository.banks,
            selectedBankIds = selectedBankIds,
            onSelectedChange = { selectedBankIds = it },
            onDismiss = { showBankExportDialog = false },
            onExport = {
                if (selectedBankIds.isEmpty()) {
                    exportViewModel.setStatus("请至少选择一个题库。")
                } else {
                    val selectedIds = selectedBankIds.toSet()
                    exportBackup(
                        "shiti_selected_banks_${backupTimeStamp()}.zip",
                        { QuizRepository.snapshotBanksBackupExport(selectedIds) }
                    )
                }
                showBankExportDialog = false
            }
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("确认清除本地全部数据？") },
            text = { Text("这会删除本地题库、错题本、学习记录和当前状态。操作不可撤销，建议先导出全部数据。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        showClearSecondDialog = true
                    }
                ) { Text("确认清除") }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("取消") }
            }
        )
    }

    if (showClearSecondDialog) {
        ShitiDangerConfirmDialog(
            title = "再次确认：永久清除全部数据？",
            message = "这将立即清空本机全部题库、学习记录、错题、收藏和答题进度。此操作无法撤销。",
            confirmText = "永久清除全部数据",
            onDismiss = { showClearSecondDialog = false },
            onConfirm = {
                exportViewModel.setStatus(QuizRepository.clearAllLocalData(context))
                selectedBankIds = QuizRepository.banks.map { it.id }.toSet()
                showClearSecondDialog = false
            }
        )
    }
}

@Composable
private fun BankExportDialog(
    banks: List<QuizBank>,
    selectedBankIds: Set<String>,
    onSelectedChange: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
    onExport: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择要导出的题库") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (banks.isEmpty()) {
                    Text("当前没有可导出的题库。")
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .shitiNoRippleClickable {
                                onSelectedChange(if (selectedBankIds.size == banks.size) emptySet() else banks.map { it.id }.toSet())
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = selectedBankIds.size == banks.size,
                            onCheckedChange = { checked ->
                                onSelectedChange(if (checked) banks.map { it.id }.toSet() else emptySet())
                            }
                        )
                        Text("全选")
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        banks.forEach { bank ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .shitiNoRippleClickable {
                                        onSelectedChange(
                                            if (bank.id in selectedBankIds) selectedBankIds - bank.id else selectedBankIds + bank.id
                                        )
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = bank.id in selectedBankIds,
                                    onCheckedChange = { checked ->
                                        onSelectedChange(if (checked) selectedBankIds + bank.id else selectedBankIds - bank.id)
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = bank.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${bank.questions.size} 题",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onExport, enabled = selectedBankIds.isNotEmpty()) { Text("导出选中") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun DataActionTile(
    icon: ImageVector,
    title: String,
    desc: String,
    modifier: Modifier = Modifier,
    warning: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.shitiNoRippleClickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = ShitiColors.CardWhite68,
        border = BorderStroke(ShitiDimens.Hairline, if (warning) ShitiColors.StateWarningSoft else ShitiColors.LineSoft)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (warning) ShitiColors.IconWarning else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(21.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun AppearancePreferenceScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = ShitiDimens.PageHorizontalPadding,
                vertical = ShitiDimens.PageVerticalPadding
            ),
        verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)
    ) {
        ShitiHeader(
            kicker = "外观偏好",
            title = "外观偏好",
            subtitle = "管理主题、动画、插画和阅读显示。",
            trailing = { BackToSettingsButton(onBack = onBack) }
        )

        GlassCard {
            Text(
                text = "外观设置",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(12.dp))
            ThemeChoiceRow(
                darkThemeEnabled = QuizRepository.darkThemeEnabled,
                onThemeChange = { enabled -> QuizRepository.setDarkThemeEnabled(context, enabled) }
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "卡片动画",
                desc = "页面过渡、展开收起与交互微动效；设备卡顿时可关闭。",
                checked = QuizRepository.cardAnimationEnabled,
                onCheckedChange = { enabled -> QuizRepository.setCardAnimationEnabled(context, enabled) }
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "插画与开屏",
                desc = "显示开屏图、页面插画和桌面图标。",
                checked = QuizRepository.shitiModeEnabled,
                onCheckedChange = { enabled -> QuizRepository.setShitiModeEnabled(context, enabled) }
            )
            if (QuizRepository.shitiModeEnabled) {
                Spacer(Modifier.height(12.dp))
                PreferenceSwitchRow(
                    title = "启动开屏图",
                    desc = "下次启动时显示学习主题开屏图。",
                    checked = QuizRepository.startupSplashEnabled,
                    onCheckedChange = { enabled -> QuizRepository.setStartupSplashEnabled(context, enabled) }
                )
            }
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "平板侧边导航",
                desc = "宽屏设备将底部导航移至左侧。",
                checked = QuizRepository.tabletSideNavigationEnabled,
                onCheckedChange = { enabled -> QuizRepository.setTabletSideNavigationEnabled(context, enabled) }
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "手机批注入口",
                desc = "平板默认显示批注入口；手机需要时可手动开启。",
                checked = QuizRepository.phoneInkAnnotationsEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPhoneInkAnnotationsEnabled(context, enabled) }
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "图标切换可能因桌面缓存延迟生效。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }




        GlassCard {
            Text(
                text = "阅读显示",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(12.dp))
            ReadingSizeChoiceRow(
                title = "题干字号",
                desc = "调整练习和考试的题干大小。",
                currentMode = QuizRepository.questionFontSizeMode,
                onSelect = { mode -> QuizRepository.setQuestionFontSizeMode(context, mode) }
            )
            Spacer(Modifier.height(14.dp))
            ReadingSizeChoiceRow(
                title = "选项字号",
                desc = "调整练习和考试的选项大小。",
                currentMode = QuizRepository.optionFontSizeMode,
                onSelect = { mode -> QuizRepository.setOptionFontSizeMode(context, mode) }
            )
            Spacer(Modifier.height(14.dp))
            PreferenceSwitchRow(
                title = "紧凑选项模式",
                desc = "减少选项背景和间距，适合长题。",
                checked = QuizRepository.compactOptionsEnabled,
                onCheckedChange = { enabled -> QuizRepository.setCompactOptionsEnabled(context, enabled) }
            )
        }
    }
}



@Composable
private fun ReadingSizeChoiceRow(
    title: String,
    desc: String,
    currentMode: String,
    onSelect: (String) -> Unit
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = desc,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(
            "small" to "小",
            "standard" to "标准",
            "large" to "大"
        ).forEach { (mode, label) ->
            ActionPillButton(
                icon = Icons.Rounded.Tune,
                text = label,
                primary = currentMode == mode,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 42.dp),
                fillWidthContent = true,
                onClick = { onSelect(mode) }
            )
        }
    }
}


@Composable
fun WrongBookPreferenceScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = ShitiDimens.PageHorizontalPadding,
                vertical = ShitiDimens.PageVerticalPadding
            ),
        verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)
    ) {
        ShitiHeader(
            kicker = "错题本设置",
            title = "错题本",
            subtitle = "管理错题收录、掌握和智能复习。",
            trailing = { BackToSettingsButton(onBack = onBack) }
        )

        GlassCard {
            Text(
                text = "错题练习面板",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "错题练习高级设置",
                desc = "开启后可筛选题型和题量；关闭后默认练习当前范围内全部可用错题。",
                checked = QuizRepository.wrongBookAdvancedReviewSettingsEnabled,
                onCheckedChange = { enabled ->
                    QuizRepository.setWrongBookAdvancedReviewSettingsEnabled(context, enabled)
                }
            )
            Spacer(Modifier.height(10.dp))
            PreferenceSwitchRow(
                title = "记住错题本状态",
                desc = "下次进入时恢复上次选择的范围、掌握筛选、题型、题量和排序。",
                checked = QuizRepository.rememberWrongBookStateEnabled,
                onCheckedChange = { enabled ->
                    QuizRepository.setRememberWrongBookStateEnabled(context, enabled)
                }
            )
        }

        GlassCard {
            Text(
                text = "错题智能复习",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "启用错题智能复习",
                desc = "显示今日复习入口，并同步首页待复习数量。",
                checked = QuizRepository.wrongBookSmartReviewEnabled,
                onCheckedChange = { enabled -> QuizRepository.setWrongBookSmartReviewEnabled(context, enabled) }
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "关闭后仍保留错题统计和掌握判定。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        GlassCard {
            Text(
                text = "错题与复习规则",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.FactCheck,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "默认错题本逻辑",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "练习、考试和错题复习中答错的题会自动收录，并累计答错、答对次数。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "连续答对 2 次标记为已掌握；再次答错则回到未掌握。背题不计入，斩题不等于已掌握。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = ShitiColors.DividerSubtle)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "智能复习逻辑",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "根据答题表现安排今日复习：未掌握题更频繁，已掌握题逐步延长间隔。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "再次答错会回到未掌握；首页待复习数量与错题本同步。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun PracticePreferenceScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var showDefaultBatchSizeDialog by remember { mutableStateOf(false) }
    var defaultBatchSizeText by remember(QuizRepository.preferredPracticeBatchCustomSize) {
        mutableStateOf(QuizRepository.preferredPracticeBatchCustomSize.coerceAtLeast(1).toString())
    }

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = ShitiDimens.PageHorizontalPadding,
                vertical = ShitiDimens.PageVerticalPadding
            ),
        verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)
    ) {
        ShitiHeader(
            kicker = "刷题偏好",
            title = "刷题偏好",
            subtitle = "分别管理综合交互、练习方式与考试体验。",
            trailing = { BackToSettingsButton(onBack = onBack) }
        )

        GlassCard {
            Text(
                text = "综合体验",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "启用滑动切题",
                desc = "练习和考试中左滑下一题，右滑上一题。",
                checked = QuizRepository.swipeNavigationEnabled,
                onCheckedChange = { enabled -> QuizRepository.setSwipeNavigationEnabled(context, enabled) }
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "读屏辅助优化",
                desc = "为 TalkBack 等屏幕阅读器优化选项状态、答题结果和切题提示。",
                checked = QuizRepository.screenReaderAssistEnabled,
                onCheckedChange = { enabled -> QuizRepository.setScreenReaderAssistEnabled(context, enabled) }
            )
        }

        GlassCard {
            Text(
                text = "练习方式",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "记住上次练习设置",
                desc = "恢复上次题量、题型、组题和答题方式。",
                checked = QuizRepository.rememberPracticeSettingsEnabled,
                onCheckedChange = { enabled -> QuizRepository.setRememberPracticeSettingsEnabled(context, enabled) }
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "随机练习优先未做题",
                desc = "随机组题时优先抽取尚未练习过的题；数量不足时再从已做题中随机补足。",
                checked = QuizRepository.practicePreferUnseenEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPracticePreferUnseenEnabled(context, enabled) }
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "练习页答题方式切换",
                desc = "练习页显示答题方式和每组题数设置。",
                checked = QuizRepository.practiceInlineAnswerSettingsEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPracticeInlineAnswerSettingsEnabled(context, enabled) }
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "默认答题方式",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionPillButton(
                    icon = Icons.Rounded.Bolt,
                    text = "即时反馈",
                    primary = QuizRepository.preferredPracticeMode == QuizRepository.PRACTICE_MODE_INSTANT,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp),
                    fillWidthContent = true,
                    onClick = { QuizRepository.setPreferredPracticeMode(context, QuizRepository.PRACTICE_MODE_INSTANT) }
                )
                ActionPillButton(
                    icon = Icons.Rounded.Layers,
                    text = "批量做题",
                    primary = QuizRepository.preferredPracticeMode == QuizRepository.PRACTICE_MODE_BATCH,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp),
                    fillWidthContent = true,
                    onClick = { QuizRepository.setPreferredPracticeMode(context, QuizRepository.PRACTICE_MODE_BATCH) }
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "默认每组题数",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionPillButton(
                    icon = Icons.Rounded.Tag,
                    text = "10题",
                    primary = QuizRepository.preferredPracticeBatchSizeMode == "10",
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp),
                    fillWidthContent = true,
                    onClick = { QuizRepository.setPreferredPracticeBatchSize(context, "10") }
                )
                ActionPillButton(
                    icon = Icons.Rounded.Tag,
                    text = "20题",
                    primary = QuizRepository.preferredPracticeBatchSizeMode == "20",
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp),
                    fillWidthContent = true,
                    onClick = { QuizRepository.setPreferredPracticeBatchSize(context, "20") }
                )
                ActionPillButton(
                    icon = Icons.Rounded.Tune,
                    text = "自定义",
                    primary = QuizRepository.preferredPracticeBatchSizeMode == "custom",
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp),
                    fillWidthContent = true,
                    onClick = {
                        defaultBatchSizeText = QuizRepository.preferredPracticeBatchCustomSize.coerceAtLeast(1).toString()
                        showDefaultBatchSizeDialog = true
                    }
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "每组统一提交。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "练习打乱选项",
                desc = "只打乱选项内容，字母和原始答案不变。",
                checked = QuizRepository.practiceOptionShuffleEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPracticeOptionShuffleEnabled(context, enabled) }
            )
        }

        GlassCard {
            Text(
                text = "练习交互",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "选择后立即判题",
                desc = "仅即时练习：单选、判断选后立即判题。",
                checked = QuizRepository.practiceAutoSubmitEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPracticeAutoSubmitEnabled(context, enabled) }
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "答对后自动下一题",
                desc = "即时练习答对自动切题，答错停留。",
                checked = QuizRepository.practiceAutoNextEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPracticeAutoNextEnabled(context, enabled) }
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "批量做题自动切题",
                desc = "单选、判断选后进入本组下一题，不判题、不提交。",
                checked = QuizRepository.practiceBatchAutoNextEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPracticeBatchAutoNextEnabled(context, enabled) }
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "限制练习下一题",
                desc = "提交答案或查看解析后才能切题。",
                checked = QuizRepository.practiceNextRequiresResult,
                onCheckedChange = { enabled -> QuizRepository.setPracticeNextRequiresResult(context, enabled) }
            )
        }

        GlassCard {
            Text(
                text = "练习辅助",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "背题模式",
                desc = "直接显示答案与解析，不提交、不计成绩或错题。",
                checked = QuizRepository.practiceReciteModeEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPracticeReciteModeEnabled(context, enabled) }
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "斩题功能",
                desc = "显示斩题按钮，将已掌握题移出后续练习。",
                checked = QuizRepository.practiceSlashEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPracticeSlashEnabled(context, enabled) }
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "题目快速编辑",
                desc = "练习时可直接编辑当前题目。",
                checked = QuizRepository.practiceQuickEditEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPracticeQuickEditEnabled(context, enabled) }
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "无答案题使用 AI 临时参考",
                desc = "练习题缺少题库答案时，提交后临时请求 AI 作为本次判题参考；不会写回题库。请求可能耗时并消耗接口额度。",
                checked = QuizRepository.aiMissingAnswerReferenceEnabled,
                onCheckedChange = { enabled -> QuizRepository.setAiMissingAnswerReferenceEnabled(context, enabled) }
            )
        }

        GlassCard {
            Text(
                text = "考试体验",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "记住上次考试设置",
                desc = "恢复上次题量、时长和组题方式。",
                checked = QuizRepository.rememberExamSettingsEnabled,
                onCheckedChange = { enabled -> QuizRepository.setRememberExamSettingsEnabled(context, enabled) }
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "考试打乱选项",
                desc = "只打乱选项内容，字母、答案和记录不变。",
                checked = QuizRepository.examOptionShuffleEnabled,
                onCheckedChange = { enabled -> QuizRepository.setExamOptionShuffleEnabled(context, enabled) }
            )
            Spacer(Modifier.height(12.dp))
            PreferenceSwitchRow(
                title = "考试自动切题",
                desc = "单选、判断选后进入下一题；最后一题不会自动交卷。",
                checked = QuizRepository.examAutoNextEnabled,
                onCheckedChange = { enabled -> QuizRepository.setExamAutoNextEnabled(context, enabled) }
            )
        }
    }

    if (showDefaultBatchSizeDialog) {
        AlertDialog(
            onDismissRequest = { showDefaultBatchSizeDialog = false },
            title = { Text("自定义默认每组题数") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "请输入批量做题默认每组题数。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = defaultBatchSizeText,
                        onValueChange = { value -> defaultBatchSizeText = value.filter { it.isDigit() }.take(3) },
                        singleLine = true,
                        label = { Text("每组题数") }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val count = defaultBatchSizeText.toIntOrNull()?.coerceAtLeast(1) ?: 10
                        QuizRepository.setPreferredPracticeBatchSize(context, "custom", count)
                        showDefaultBatchSizeDialog = false
                    }
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showDefaultBatchSizeDialog = false }) { Text("取消") } }
        )
    }
}


@Composable
fun AiSettingsScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = ShitiDimens.PageHorizontalPadding,
                vertical = ShitiDimens.PageVerticalPadding
            ),
        verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)
    ) {
        ShitiHeader(
            kicker = "AI 设置",
            title = "AI 设置",
            subtitle = "配置接口及导入、题目页的 AI 辅助功能",
            trailing = { BackToSettingsButton(onBack = onBack) }
        )

        AiSettingsPanel(context = context)
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiSettingsPanel(context: Context) {
    var provider by remember { mutableStateOf(QuizRepository.aiProvider) }
    var apiBaseUrl by remember {
        mutableStateOf(QuizRepository.aiApiBaseUrl.ifBlank { aiProviderPreset(QuizRepository.aiProvider)?.apiBaseUrl.orEmpty() })
    }
    var apiKey by remember { mutableStateOf(QuizRepository.aiApiKey) }
    var modelName by remember {
        mutableStateOf(QuizRepository.aiModelName.ifBlank { aiProviderPreset(QuizRepository.aiProvider)?.modelName.orEmpty() })
    }
    var maxQuestions by remember { mutableStateOf(QuizRepository.aiMaxQuestions.toString()) }
    var timeoutSeconds by remember { mutableStateOf(QuizRepository.aiTimeoutSeconds.toString()) }
    var refactorMaxChars by remember { mutableStateOf(QuizRepository.aiRefactorMaxChars.toString()) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var limitStatusText by remember { mutableStateOf<String?>(null) }
    var statusWarning by remember { mutableStateOf(false) }
    var isTestingConnection by remember { mutableStateOf(false) }
    var showClearAiConfigConfirm by remember { mutableStateOf(false) }
    val aiScope = rememberCoroutineScope()
    LaunchedEffect(QuizRepository.aiCredentialWarning) {
        QuizRepository.aiCredentialWarning?.let { statusText = it; statusWarning = true }
    }

    if (showClearAiConfigConfirm) {
        ShitiDangerConfirmDialog(
            title = "确认清除 AI 配置？",
            message = "这会清除 API 地址、API Key 和模型名称，并关闭所有 AI 功能。之后需重新配置才能继续使用。",
            confirmText = "确认清除",
            onDismiss = { showClearAiConfigConfirm = false },
            onConfirm = {
                val cleared = QuizRepository.clearAiConfig(context)
                if (cleared) {
                    apiBaseUrl = ""
                    apiKey = ""
                    modelName = ""
                }
                statusText = QuizRepository.aiCredentialWarning ?: if (cleared) "AI 配置已清除。" else "AI 配置清除失败。"
                statusWarning = true
                showClearAiConfigConfirm = false
            }
        )
    }

    GlassCard {
        Text(
            text = "接口配置",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(10.dp))
        AiProviderChoiceRow(
            selectedProvider = provider,
            onProviderChange = { selected ->
                provider = selected
                aiProviderPreset(selected)?.let { preset ->
                    if (shouldReplaceAiEndpoint(apiBaseUrl)) apiBaseUrl = preset.apiBaseUrl
                    if (shouldReplaceAiModel(modelName)) modelName = preset.modelName
                    statusText = "已切换到 $selected，并填入推荐地址和模型；如使用代理或兼容服务，可继续手动修改。"
                    statusWarning = false
                } ?: run {
                    statusText = "已切换到自定义接口，请按服务商要求填写 API 地址和模型名称。"
                    statusWarning = false
                }
            }
        )
        aiProviderPreset(provider)?.let { preset ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = preset.hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = apiBaseUrl,
            onValueChange = { apiBaseUrl = it },
            label = { Text("API 地址") },
            placeholder = { Text("https://api.example.com/v1") },
            supportingText = { Text("支持 HTTP 回环 / 内网模型；HTTP 明文传输，请仅在可信网络使用。手机的 127.0.0.1 指向手机自身。") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("API Key（HTTP 内网模型可留空）") },
            placeholder = { Text("sk-...") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = modelName,
            onValueChange = { modelName = it },
            label = { Text("模型名称") },
            placeholder = { Text("deepseek-chat / gpt-4o-mini / 自定义模型") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(ShitiSpacing.Sm),
            verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Sm)
        ) {
            ActionPillButton(
                icon = Icons.Rounded.Done,
                text = "保存配置",
                primary = true,
                onClick = {
                    val saved = QuizRepository.setAiInterfaceConfig(
                        context = context,
                        provider = provider,
                        apiBaseUrl = apiBaseUrl,
                        apiKey = apiKey,
                        modelName = modelName
                    )
                    statusText = QuizRepository.aiCredentialWarning ?: if (saved) "AI 接口配置已保存。" else "AI 接口配置保存失败。"
                    statusWarning = !saved || QuizRepository.aiCredentialWarning != null
                }
            )
            ActionPillButton(
                icon = Icons.Rounded.NetworkCheck,
                text = if (isTestingConnection) "测试中" else "测试连接",
                primary = false,
                enabled = !isTestingConnection,
                onClick = {
                    if (apiBaseUrl.isBlank() || modelName.isBlank()) {
                        statusText = "请先填写 API 地址和模型名称。"
                        statusWarning = true
                        return@ActionPillButton
                    }
                    isTestingConnection = true
                    statusText = "正在测试 AI 接口连接……"
                    statusWarning = false
                    aiScope.launch {
                        val result = runCatching {
                            withContext(Dispatchers.IO) {
                                ShitiAiClient.testConnection(
                                    apiBaseUrl = apiBaseUrl,
                                    apiKey = apiKey,
                                    modelName = modelName,
                                    timeoutSeconds = timeoutSeconds.toIntOrNull() ?: QuizRepository.aiTimeoutSeconds
                                )
                            }
                        }
                        result.onSuccess { message ->
                            statusText = message.ifBlank { "AI 接口连接成功。" }
                            statusWarning = false
                        }.onFailure { error ->
                            statusText = "AI 接口连接失败：${error.message ?: "请检查配置"}"
                            statusWarning = true
                        }
                        isTestingConnection = false
                    }
                }
            )
            TextButton(
                onClick = { showClearAiConfigConfirm = true }
            ) {
                Text("清除配置", color = MaterialTheme.colorScheme.error)
            }
        }

        statusText?.let {
            Spacer(Modifier.height(10.dp))
            NoticeCard(
                text = it,
                warning = statusWarning
            )
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = "AI 辅助功能",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(10.dp))
        PreferenceSwitchRow(
            title = "启用 AI 整理",
            desc = "导入结果出现题量或切题异常时，先清洗原文并重新解析，必要时采用 AI 整理结果。",
            checked = QuizRepository.aiRefactorEnabled,
            onCheckedChange = { enabled -> QuizRepository.setAiRefactorEnabled(context, enabled) }
        )
        Spacer(Modifier.height(10.dp))
        PreferenceSwitchRow(
            title = "启用 AI 核对",
            desc = "检查导入结果的题型、答案、选项和解析，只生成核对提示与建议。",
            checked = QuizRepository.aiReviewEnabled,
            onCheckedChange = { enabled -> QuizRepository.setAiReviewEnabled(context, enabled) }
        )
        Spacer(Modifier.height(10.dp))
        PreferenceSwitchRow(
            title = "启用导入页 AI 解析",
            desc = "为缺少或过短的解析生成内容，并写入导入页待核对结果。",
            checked = QuizRepository.aiAnalysisEnabled,
            onCheckedChange = { enabled -> QuizRepository.setAiAnalysisEnabled(context, enabled) }
        )
        Spacer(Modifier.height(10.dp))
        PreferenceSwitchRow(
            title = "启用导入页 AI 补答案",
            desc = "只为完全没有答案的题目推断答案并写入待核对结果；已有答案不会被覆盖，客观题会校验选项合法性。",
            checked = QuizRepository.aiAnswerEnabled,
            onCheckedChange = { enabled -> QuizRepository.setAiAnswerEnabled(context, enabled) }
        )
        Spacer(Modifier.height(10.dp))
        PreferenceSwitchRow(
            title = "启用题目页 AI 分析",
            desc = "答题结果显示后或背题模式中，可补解析、连续追问，并由用户确认后保存解析。",
            checked = QuizRepository.aiSingleQuestionAnalysisEnabled,
            onCheckedChange = { enabled -> QuizRepository.setAiSingleQuestionAnalysisEnabled(context, enabled) }
        )

        Spacer(Modifier.height(12.dp))
        val crashLogFile = remember { java.io.File(context.filesDir, "crash/last_crash.txt") }
        var crashLogText by remember { mutableStateOf<String?>(null) }
        val hasCrashLog = crashLogFile.exists()
        TextButton(
            enabled = hasCrashLog,
            onClick = {
                crashLogText = runCatching { crashLogFile.readText() }
                    .getOrElse { "读取崩溃日志失败：${it.message}" }
            }
        ) {
            Text(if (hasCrashLog) "查看上次崩溃日志" else "暂无崩溃日志")
        }
        if (crashLogText != null) {
            AlertDialog(
                onDismissRequest = { crashLogText = null },
                title = { Text("上次崩溃日志") },
                text = {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(text = crashLogText.orEmpty(), style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            manager.setPrimaryClip(ClipData.newPlainText("crash-log", crashLogText.orEmpty()))
                        }
                    ) {
                        Text("复制内容")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { crashLogText = null }) { Text("关闭") }
                }
            )
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = "处理限制与提示",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(ShitiSpacing.Sm)) {
            OutlinedTextField(
                value = maxQuestions,
                onValueChange = { value -> maxQuestions = value.filter { it.isDigit() }.take(3) },
                label = { Text("每批请求题数") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = timeoutSeconds,
                onValueChange = { value -> timeoutSeconds = value.filter { it.isDigit() }.take(3) },
                label = { Text("超时秒数") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = refactorMaxChars,
            onValueChange = { value -> refactorMaxChars = value.filter { it.isDigit() }.take(5) },
            label = { Text("重构原文上限") },
            placeholder = { Text("30000") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "可设置范围：AI核对每批 5–100 题；AI补解析为避免长文本截断，每批最多10题。导入页可另外选择本次总处理量，由软件自动分批。超时 15–180 秒，重构原文上限 5000–80000 字。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        ActionPillButton(
            icon = Icons.Rounded.Done,
            text = "保存处理限制",
            primary = true,
            onClick = {
                QuizRepository.setAiProcessingLimits(
                    context = context,
                    maxQuestions = maxQuestions.toIntOrNull() ?: QuizRepository.aiMaxQuestions,
                    timeoutSeconds = timeoutSeconds.toIntOrNull() ?: QuizRepository.aiTimeoutSeconds
                )
                QuizRepository.setAiRefactorMaxChars(
                    context = context,
                    maxChars = refactorMaxChars.toIntOrNull() ?: QuizRepository.aiRefactorMaxChars
                )
                maxQuestions = QuizRepository.aiMaxQuestions.toString()
                timeoutSeconds = QuizRepository.aiTimeoutSeconds.toString()
                refactorMaxChars = QuizRepository.aiRefactorMaxChars.toString()
                limitStatusText = "处理限制已保存：AI核对每批 ${QuizRepository.aiMaxQuestions} 题，AI补解析每批最多 ${QuizRepository.aiMaxQuestions.coerceAtMost(10)} 题，超时 ${QuizRepository.aiTimeoutSeconds} 秒，重构原文上限 ${QuizRepository.aiRefactorMaxChars} 字。"
            }
        )
        limitStatusText?.let {
            Spacer(Modifier.height(10.dp))
            NoticeCard(
                text = it,
                warning = false
            )
        }
        Spacer(Modifier.height(8.dp))
        NoticeCard(
            text = "AI 功能会消耗接口额度。AI 整理会先清洗原文并重新本地解析，必要时采用 AI 整理结果；未超过上限的原文可能整体发送给所配置的 AI 服务。AI 核对和 AI 补解析会在导入页选择范围与总量，并自动分批处理。所有结果都应人工检查后再保存题库。",
            warning = false
        )
    }
}

@Composable
private fun AiProviderChoiceRow(
    selectedProvider: String,
    onProviderChange: (String) -> Unit
) {
    val providers = listOf("DeepSeek", "OpenAI 兼容", "自定义接口")
    Column(verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Sm)) {
        Row(horizontalArrangement = Arrangement.spacedBy(ShitiSpacing.Sm)) {
            providers.take(2).forEach { provider ->
                ThemeChoiceTile(
                    icon = Icons.Rounded.AutoAwesome,
                    title = provider,
                    selected = selectedProvider == provider,
                    modifier = Modifier.weight(1f),
                    onClick = { onProviderChange(provider) }
                )
            }
        }
        ThemeChoiceTile(
            icon = Icons.Rounded.Settings,
            title = providers.last(),
            selected = selectedProvider == providers.last(),
            modifier = Modifier.fillMaxWidth(),
            onClick = { onProviderChange(providers.last()) }
        )
    }
}

private data class AiProviderPreset(
    val apiBaseUrl: String,
    val modelName: String,
    val hint: String
)

private fun aiProviderPreset(provider: String): AiProviderPreset? = when (provider) {
    "DeepSeek" -> AiProviderPreset(
        apiBaseUrl = "https://api.deepseek.com",
        modelName = "deepseek-chat",
        hint = "DeepSeek 推荐地址：https://api.deepseek.com；默认模型：deepseek-chat。"
    )
    "OpenAI 兼容" -> AiProviderPreset(
        apiBaseUrl = "https://api.openai.com/v1",
        modelName = "gpt-4o-mini",
        hint = "OpenAI 兼容接口通常填写到 /v1，程序会自动拼接 /chat/completions。"
    )
    else -> null
}

private fun shouldReplaceAiEndpoint(value: String): Boolean {
    val clean = value.trim().trimEnd('/')
    return clean.isBlank() || clean in setOf(
        "https://api.example.com/v1",
        "https://api.deepseek.com",
        "https://api.deepseek.com/v1",
        "https://api.openai.com/v1"
    )
}

private fun shouldReplaceAiModel(value: String): Boolean {
    val clean = value.trim()
    return clean.isBlank() || clean in setOf("deepseek-chat", "gpt-4o-mini")
}


@Composable
private fun ThemeChoiceRow(
    darkThemeEnabled: Boolean,
    onThemeChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ShitiSpacing.Sm)
    ) {
        ThemeChoiceTile(
            icon = Icons.Rounded.LightMode,
            title = "浅色模式",
            selected = !darkThemeEnabled,
            modifier = Modifier.weight(1f),
            onClick = { onThemeChange(false) }
        )
        ThemeChoiceTile(
            icon = Icons.Rounded.DarkMode,
            title = "暗夜模式",
            selected = darkThemeEnabled,
            modifier = Modifier.weight(1f),
            onClick = { onThemeChange(true) }
        )
    }
}

@Composable
private fun ThemeChoiceTile(
    icon: ImageVector,
    title: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val motionDuration = if (QuizRepository.cardAnimationEnabled) ShitiMotion.OptionColorMillis else 0
    val bgColor by animateColorAsState(
        targetValue = if (selected) ShitiColors.BrandPrimarySoft else ShitiColors.CardInnerSurface,
        animationSpec = tween(motionDuration),
        label = "theme_tile_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) ShitiColors.LineSelected.copy(alpha = 0.65f) else ShitiColors.LineSoft,
        animationSpec = tween(motionDuration),
        label = "theme_tile_border"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(motionDuration),
        label = "theme_tile_content"
    )

    Surface(
        modifier = modifier.shitiNoRippleClickable(onClick = onClick),
        shape = RoundedCornerShape(ShitiRadius.Md),
        color = bgColor,
        border = BorderStroke(if (selected) 1.3.dp else ShitiDimens.Hairline, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else ShitiColors.TextSecondary,
                modifier = Modifier.size(19.dp)
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (selected) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.Done,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}


@Composable
private fun PreferenceInfoRow(
    icon: ImageVector,
    title: String,
    desc: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ShitiIconBadge(
            icon = icon,
            size = 38.dp,
            iconSize = 19.dp,
            cornerRadius = 12.dp
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = desc,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PreferenceSwitchRow(
    title: String,
    desc: String,
    checked: Boolean,
    icon: ImageVector? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shitiNoRippleClickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            ShitiIconBadge(
                icon = icon,
                size = 38.dp,
                iconSize = 19.dp,
                cornerRadius = 12.dp
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = desc,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ShitiColors.TextOnBrand,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = ShitiColors.TextSecondary,
                uncheckedTrackColor = ShitiColors.CardInnerSurface,
                uncheckedBorderColor = ShitiColors.LineStrong
            )
        )
    }
}

@Composable
private fun FeaturePlanStrip(
    icon: ImageVector,
    title: String,
    desc: String,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    iconBadgeColor: Color = ShitiColors.IconBadgePrimary,
    onClick: () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shitiNoRippleClickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ShitiIconBadge(
            icon = icon,
            tint = iconTint,
            containerColor = iconBadgeColor,
            size = 38.dp,
            iconSize = 19.dp,
            cornerRadius = 12.dp
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = desc,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = ShitiColors.TextTertiary,
            modifier = Modifier.size(20.dp)
        )
    }
}


@Composable
private fun BackToSettingsButton(
    onBack: () -> Unit
) {
    ActionPillButton(
        icon = Icons.AutoMirrored.Rounded.ArrowBack,
        text = "返回设置",
        primary = false,
        textMaxLines = 1,
        modifier = Modifier.heightIn(min = 40.dp),
        onClick = onBack
    )
}

private fun readBackupBytesFromUri(context: Context, uri: Uri, fileName: String): ByteArray? {
    return context.contentResolver.openInputStream(uri)?.buffered()?.use { input ->
        input.mark(4)
        val prefix = ByteArray(4) { input.read().toByte() }
        input.reset()
        val isZip = QuizRepository.isZipBackup(fileName, prefix)
        val limit = if (isZip) QuizRepository.BACKUP_TOTAL_LIMIT else QuizRepository.BACKUP_JSON_LIMIT
        BoundedImportReader.readBytes(input, limit.toLong())
    }
}

private data class BackupFileSizeCheck(
    val warnMessage: String? = null,
    val blockMessage: String? = null
)

private const val BACKUP_JSON_WARN_BYTES = 30L * 1024L * 1024L
private const val BACKUP_JSON_STRONG_WARN_BYTES = 80L * 1024L * 1024L

private fun checkBackupFileSize(context: Context, uri: Uri, fileName: String): BackupFileSizeCheck {
    val size = queryFileSize(context, uri) ?: return BackupFileSizeCheck()
    val isZip = isZipBackupFile(context, uri, fileName)
    val sizeText = formatBackupFileSize(size)
    val limit = if (fileName.endsWith(".zip", ignoreCase = true)) {
        QuizRepository.BACKUP_TOTAL_LIMIT
    } else QuizRepository.BACKUP_JSON_LIMIT
    if (size > limit) {
        val typeText = if (isZip) "ZIP 备份" else "JSON 备份"
        return BackupFileSizeCheck(
            blockMessage = "$typeText 文件过大：$fileName（约 $sizeText）。为避免导入时内存不足，本次未读取文件；建议拆分题库、减少图片，或改用更轻量的题库导出。"
        )
    }
    if (!isZip && size > BACKUP_JSON_STRONG_WARN_BYTES) {
        return BackupFileSizeCheck(
            warnMessage = "完整 JSON 备份较大：$fileName（约 $sizeText），会继续尝试导入，但包含大量图片、错题或记录时可能耗时较长。"
        )
    }
    if (size > BACKUP_JSON_WARN_BYTES) {
        val typeText = if (isZip) "备份文件" else "完整 JSON 备份"
        return BackupFileSizeCheck(
            warnMessage = "$typeText 较大：$fileName（约 $sizeText），导入可能需要等待一段时间。"
        )
    }
    return BackupFileSizeCheck()
}

private fun isZipBackupFile(context: Context, uri: Uri, fileName: String): Boolean {
    val lowerName = fileName.lowercase(Locale.ROOT)
    val mime = context.contentResolver.getType(uri).orEmpty().lowercase(Locale.ROOT)
    return lowerName.endsWith(".zip") || "zip" in mime
}

private fun queryDisplayName(context: Context, uri: Uri): String {
    val cursor = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
    cursor?.use {
        val index = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (index >= 0 && it.moveToFirst()) {
            val name = it.getString(index)
            if (!name.isNullOrBlank()) return name
        }
    }
    return uri.lastPathSegment ?: "未命名文件"
}

private fun queryFileSize(context: Context, uri: Uri): Long? {
    val cursor = context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
    cursor?.use {
        val index = it.getColumnIndex(OpenableColumns.SIZE)
        if (index >= 0 && it.moveToFirst()) {
            val size = it.getLong(index)
            if (size > 0) return size
        }
    }
    return null
}

private fun formatBackupFileSize(bytes: Long): String {
    val mb = bytes.toDouble() / 1024.0 / 1024.0
    return if (mb >= 10.0) {
        String.format(Locale.ROOT, "%.0f MB", mb)
    } else {
        String.format(Locale.ROOT, "%.1f MB", mb)
    }
}

private tailrec fun Context.backupExportActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.backupExportActivity()
    else -> null
}

private fun writeBackupFileToUri(context: Context, uri: Uri, file: File): Boolean {
    return runCatching {
        context.contentResolver.openOutputStream(uri)?.use { output ->
            file.inputStream().use { input -> input.copyTo(output) }
            output.flush()
        } ?: return false
        true
    }.getOrDefault(false)
}

private fun backupTimeStamp(): String {
    return SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
}
