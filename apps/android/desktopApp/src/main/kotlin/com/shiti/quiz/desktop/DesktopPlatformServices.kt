package com.shiti.quiz.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.shiti.quiz.compose.platform.ImportDocument
import com.shiti.quiz.compose.platform.PlatformServices
import com.shiti.quiz.importer.model.QuestionImage
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.UUID
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter
import org.jetbrains.skia.Image

class DesktopPlatformServices(private val dataRoot: File) : PlatformServices {
    override val appVersion: String = DesktopBuildInfo.VERSION
    override val assetRoot: File = File(dataRoot, "question_assets").apply { mkdirs() }
    private val settings = File(dataRoot, "platform.properties")
    private val secrets = File(dataRoot, "platform-secrets.properties")

    override fun chooseImportDocument(): ImportDocument? = choose("选择题库或备份", arrayOf("txt", "csv", "tsv", "md", "json", "zip", "docx", "xlsx", "pdf"))
    override fun choosePdfDocument(): ImportDocument? = choose("选择 PDF 文档", arrayOf("pdf"))

    private fun choose(title: String, extensions: Array<String>): ImportDocument? {
        val selected = onSwingThread {
            val dialog = JFileChooser().apply {
                dialogTitle = title
                isAcceptAllFileFilterUsed = false
                fileFilter = FileNameExtensionFilter(extensions.joinToString("、") { "*.$it" }, *extensions)
            }
            if (dialog.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) dialog.selectedFile else null
        } ?: return null
        require(selected.isFile && selected.length() in 1..(512L * 1024 * 1024)) { "文件为空、不可读取或超过 512 MB。" }
        return ImportDocument(selected.name, selected.inputStream().use { input ->
            val bytes = input.readNBytes(512 * 1024 * 1024 + 1)
            require(bytes.size <= 512 * 1024 * 1024) { "文件超过 512 MB。" }
            bytes
        })
    }

    override fun saveDocument(suggestedName: String, bytes: ByteArray): Boolean {
        val selected = onSwingThread {
            val dialog = JFileChooser().apply { dialogTitle = "保存文件"; selectedFile = File(suggestedName) }
            if (dialog.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) dialog.selectedFile else null
        } ?: return false
        if (selected.exists()) {
            val approved = onSwingThread { javax.swing.JOptionPane.showConfirmDialog(null, "文件已存在，是否替换？", "保存文件", javax.swing.JOptionPane.YES_NO_OPTION) == javax.swing.JOptionPane.YES_OPTION }
            if (!approved) return false
        }
        atomicWrite(selected, bytes)
        return true
    }

    override fun decodeImage(path: String): ImageBitmap? = runCatching {
        val file = File(path).canonicalFile
        require(file.toPath().startsWith(assetRoot.canonicalFile.toPath()) && file.isFile && file.length() <= 16L * 1024 * 1024)
        Image.makeFromEncoded(file.readBytes()).toComposeImageBitmap()
    }.getOrNull()

    override fun saveImage(sourceName: String, order: Int, bytes: ByteArray): QuestionImage {
        require(sourceName.isNotBlank() && !sourceName.contains("..") && sourceName.none { it == '/' || it == '\\' }) { "图片文件名无效。" }
        require(bytes.isNotEmpty() && bytes.size <= 16 * 1024 * 1024) { "图片为空或超过 16 MB。" }
        val image = runCatching { Image.makeFromEncoded(bytes) }.getOrElse { throw IllegalArgumentException("图片无法解码。") }
        image.use {
            require(it.width > 0 && it.height > 0 && it.width.toLong() * it.height <= 40_000_000) { "图片尺寸超过限制。" }
            val extension = sourceName.substringAfterLast('.', "png").lowercase().takeIf { ext -> ext in listOf("png", "jpg", "jpeg", "webp", "gif", "bmp") } ?: "png"
            val file = File(assetRoot, "${UUID.randomUUID()}.$extension")
            atomicWrite(file, bytes)
            return QuestionImage(localPath = file.absolutePath, sourceName = sourceName, order = order, width = it.width, height = it.height, sizeBytes = bytes.size.toLong())
        }
    }

    @Synchronized override fun loadSetting(key: String): String? = readProperties(settings).getProperty(key)
    @Synchronized override fun saveSetting(key: String, value: String?) = updateProperties(settings, key, value)
    @Synchronized override fun loadSecret(key: String): String? = readProperties(secrets).getProperty(key)?.let { WindowsDpapi.transform(it, false, "shiti.platform.secret.v1:$key") }
    @Synchronized override fun saveSecret(key: String, value: String?) {
        require(key.matches(Regex("[A-Za-z0-9._-]{1,80}"))) { "凭据名称无效。" }
        require(value == null || value.length <= 16_384) { "凭据超过长度限制。" }
        updateProperties(secrets, key, value?.takeIf { it.isNotEmpty() }?.let { WindowsDpapi.transform(it, true, "shiti.platform.secret.v1:$key") })
    }

    override fun isUnmeteredNetwork(): Boolean = windowsBoolean("""
        ${'$'}null = [Windows.Networking.Connectivity.NetworkInformation,Windows.Networking.Connectivity,ContentType=WindowsRuntime]
        ${'$'}profile = [Windows.Networking.Connectivity.NetworkInformation]::GetInternetConnectionProfile()
        [Console]::Write((${'$'}null -ne ${'$'}profile -and ${'$'}profile.GetConnectionCost().NetworkCostType.ToString() -eq 'Unrestricted'))
    """.trimIndent())

    override fun isCharging(): Boolean = windowsBoolean("""
        Add-Type -AssemblyName System.Windows.Forms
        [Console]::Write([System.Windows.Forms.SystemInformation]::PowerStatus.PowerLineStatus.ToString() -eq 'Online')
    """.trimIndent())

    private fun windowsBoolean(script: String): Boolean = runCatching {
        val executable = File(System.getenv("SystemRoot") ?: "C:\\Windows", "System32/WindowsPowerShell/v1.0/powershell.exe")
        val process = ProcessBuilder(executable.absolutePath, "-NoProfile", "-NonInteractive", "-Command", script).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        try {
            if (!process.waitFor(8, java.util.concurrent.TimeUnit.SECONDS)) return false
            process.exitValue() == 0 && process.inputStream.bufferedReader().readText().trim().equals("True", true)
        } finally { if (process.isAlive) process.destroyForcibly() }
    }.getOrDefault(false)

    private fun readProperties(file: File): Properties = Properties().apply { if (file.exists()) file.inputStream().use(::load) }
    private fun updateProperties(file: File, key: String, value: String?) {
        val properties = readProperties(file)
        if (value == null) properties.remove(key) else properties.setProperty(key, value)
        val output = java.io.ByteArrayOutputStream().also { properties.store(it, "Shiti device preferences") }.toByteArray()
        atomicWrite(file, output)
    }

    private fun <T> onSwingThread(action: () -> T): T {
        if (SwingUtilities.isEventDispatchThread()) return action()
        var result: Result<T>? = null
        SwingUtilities.invokeAndWait { result = runCatching(action) }
        return result!!.getOrThrow()
    }

    private fun atomicWrite(file: File, bytes: ByteArray) {
        val parent = file.absoluteFile.parentFile.toPath()
        Files.createDirectories(parent)
        val temporary = Files.createTempFile(parent, "shiti-save-", ".tmp")
        try {
            Files.write(temporary, bytes)
            try { Files.move(temporary, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING) }
            catch (_: AtomicMoveNotSupportedException) { Files.move(temporary, file.toPath(), StandardCopyOption.REPLACE_EXISTING) }
        } finally { Files.deleteIfExists(temporary) }
    }
}
