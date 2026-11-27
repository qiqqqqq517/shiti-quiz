package com.shiti.quiz.desktop

import androidx.compose.runtime.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.window.Window
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.shiti.quiz.compose.ShitiSharedApp
import com.shiti.quiz.compose.settings.ShitiDesktopTheme
import com.shiti.quiz.application.GetStudyRecord
import com.shiti.quiz.data.SqlStudyQueries
import com.shiti.quiz.data.DatabaseFactory
import com.shiti.quiz.data.DesktopDatabaseDriverFactory
import com.shiti.quiz.importer.parser.TextImportDecoder
import java.awt.Dimension
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

fun main() = application {
    val dataRoot = remember {
        File(
            System.getenv("LOCALAPPDATA")?.takeIf(String::isNotBlank) ?: File(System.getProperty("user.home"), ".shiti").absolutePath,
            "ShitiQuiz"
        ).apply { mkdirs() }
    }
    val driver = remember(dataRoot) { DesktopDatabaseDriverFactory(File(dataRoot, "quiz.sqlite")).createDriver() }
    val database = remember(driver) { DatabaseFactory.create(driver) }
    val getStudyRecord = remember(database) { SqlStudyQueries(database).getStudyRecord }
    val aiProfileStore = remember(dataRoot) { DesktopAiProfileStore(dataRoot) }
    val platformServices = remember(dataRoot) { DesktopPlatformServices(dataRoot) }
    var activeSession by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }
    var sessionCloseRequest by remember { mutableIntStateOf(0) }
    Window(
        onCloseRequest = { if (activeSession) confirmClose = true else exitApplication() },
        title = "拾题",
        state = rememberWindowState(size = DpSize(1180.dp, 780.dp))
    ) {
        LaunchedEffect(window) {
            window.minimumSize = Dimension(760, 560)
        }
        ShitiSharedApp(
            database = database,
            getStudyRecord = getStudyRecord,
            platformServices = platformServices,
            appVersion = DesktopBuildInfo.VERSION,
            aiProfileStore = aiProfileStore,
            onSessionStateChanged = { activeSession = it },
            sessionCloseRequest = sessionCloseRequest,
            onSessionCloseCompleted = ::exitApplication,
            onChooseImportFile = {
                val chooser = JFileChooser().apply {
                    dialogTitle = "选择题库文件"
                    isAcceptAllFileFilterUsed = true
                    fileFilter = FileNameExtensionFilter("题库文件 (*.txt, *.csv, *.tsv, *.docx, *.xlsx, *.pdf)", "txt", "csv", "tsv", "docx", "xlsx", "pdf")
                }
                if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) null
                else {
                    val file = chooser.selectedFile
                    TextImportDecoder.decode(file.readBytes(), file.name)
                }
            }
        )
        if (confirmClose) ShitiDesktopTheme(database) {
            AlertDialog(
                onDismissRequest = { confirmClose = false },
                title = { Text("关闭并放弃当前学习？") },
                text = { Text("当前学习尚未完成。已保存的答题结果和顺序进度会保留，未交卷的考试和当前草稿将放弃。可返回完成并保存后再关闭。") },
                confirmButton = {
                    TextButton(onClick = { confirmClose = false; sessionCloseRequest++ }) {
                        Text("放弃并关闭", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = { TextButton(onClick = { confirmClose = false }) { Text("继续作答") } }
            )
        }
    }
    DisposableEffect(Unit) {
        onDispose { driver.close() }
    }
}
