package com.shiti.quiz.desktop

import com.shiti.quiz.ai.AiEndpointPolicy
import com.shiti.quiz.ai.AiProfile
import com.shiti.quiz.ai.AiProfileStore
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.Properties
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** 配置与密文存放在应用目录；密钥只能由当前 Windows 用户解密。 */
class DesktopAiProfileStore(private val dataRoot: File) : AiProfileStore {
    private val profileFile = File(dataRoot, "ai-profile.properties")

    @Synchronized
    override fun load(): AiProfile? {
        if (!profileFile.exists()) return null
        try {
            val properties = Properties().apply { profileFile.inputStream().use(::load) }
            check(properties.getProperty("format") == "1")
            val base = properties.getProperty("apiBaseUrl") ?: error("missing base")
            val model = properties.getProperty("modelName") ?: error("missing model")
            val timeout = properties.getProperty("timeoutSeconds")?.toIntOrNull() ?: error("missing timeout")
            val encryptedKey = properties.getProperty("protectedKey") ?: error("missing key")
            AiEndpointPolicy.endpoint(base)
            check(model.isNotBlank() && timeout in 15..180 && encryptedKey.length <= 65536)
            val key = if (encryptedKey.isEmpty()) "" else WindowsDpapi.transform(encryptedKey, protect = false)
            return AiProfile(base, key, model, timeout)
        } catch (error: Exception) {
            throw IllegalStateException("无法读取 AI 配置或解密密钥，请在当前 Windows 账户中重新配置。", error)
        }
    }

    @Synchronized
    override fun save(profile: AiProfile) {
        AiEndpointPolicy.endpoint(profile.apiBaseUrl)
        require(profile.modelName.isNotBlank()) { "请填写模型名称。" }
        require(profile.timeoutSeconds in 15..180) { "超时应在 15–180 秒之间。" }
        require(profile.apiKey.length <= 8192) { "API Key 过长。" }
        val key = profile.apiKey.trim()
        require(!AiEndpointPolicy.requiresApiKey(profile.apiBaseUrl) || key.isNotEmpty()) { "公网 HTTPS 接口需要 API Key。" }
        val encrypted = if (key.isEmpty()) "" else WindowsDpapi.transform(key, protect = true)
        val properties = Properties().apply {
            setProperty("format", "1")
            setProperty("apiBaseUrl", profile.apiBaseUrl.trim())
            setProperty("modelName", profile.modelName.trim())
            setProperty("timeoutSeconds", profile.timeoutSeconds.toString())
            setProperty("protectedKey", encrypted)
        }
        Files.createDirectories(dataRoot.toPath())
        val temporary = Files.createTempFile(dataRoot.toPath(), "ai-profile-", ".tmp")
        try {
            Files.newOutputStream(temporary).use { properties.store(it, "Shiti AI profile - Windows current-user DPAPI") }
            try {
                Files.move(temporary, profileFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, profileFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    @Synchronized
    override fun clear() {
        Files.deleteIfExists(profileFile.toPath())
    }
}

internal object WindowsDpapi {
    // 脚本固定，输入仅走标准输入；命令行、环境变量及错误消息都不包含凭据。
    private val script = """
        ${'$'}ErrorActionPreference = 'Stop'
        Add-Type -AssemblyName System.Security
        ${'$'}inputBytes = [Convert]::FromBase64String([Console]::In.ReadToEnd())
        ${'$'}entropy = [Convert]::FromBase64String('%s')
        ${'$'}scope = [Security.Cryptography.DataProtectionScope]::CurrentUser
        ${'$'}outputBytes = [Security.Cryptography.ProtectedData]::%s(${'$'}inputBytes, ${'$'}entropy, ${'$'}scope)
        [Console]::Out.Write([Convert]::ToBase64String(${'$'}outputBytes))
    """.trimIndent()

    fun transform(value: String, protect: Boolean, entropy: String = "shiti.ai.profile.v1"): String {
        check(System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) { "AI 凭据存储需要 Windows 用户保护。" }
        val executable = File(System.getenv("SystemRoot") ?: "C:\\Windows", "System32/WindowsPowerShell/v1.0/powershell.exe")
        val process = ProcessBuilder(
            executable.absolutePath, "-NoLogo", "-NoProfile", "-NonInteractive", "-Command",
            script.format(Base64.getEncoder().encodeToString(entropy.toByteArray(Charsets.UTF_8)), if (protect) "Protect" else "Unprotect")
        ).start()
        val io = Executors.newFixedThreadPool(3) { task -> Thread(task, "shiti-dpapi-io").apply { isDaemon = true } }
        val output = CompletableFuture.supplyAsync({ process.inputStream.use { it.readBytes().toString(Charsets.US_ASCII) } }, io)
        val discardedErrors = CompletableFuture.runAsync({ process.errorStream.use { it.copyTo(java.io.OutputStream.nullOutputStream()) } }, io)
        val input = if (protect) Base64.getEncoder().encodeToString(value.toByteArray(Charsets.UTF_8)) else value
        val written = CompletableFuture.runAsync({ process.outputStream.use { it.write(input.toByteArray(Charsets.US_ASCII)) } }, io)
        try {
            // 此期限包含 PowerShell 启动与程序集加载，为冷启动的 Windows 主机保留余量。
            check(process.waitFor(60, TimeUnit.SECONDS)) { "Windows 密钥保护操作超时。" }
            written.get(3, TimeUnit.SECONDS)
            check(process.exitValue() == 0) { "Windows 无法保护或解密此密钥。" }
            val result = output.get(3, TimeUnit.SECONDS).trim()
            check(result.isNotBlank() && result.length <= 65536) { "Windows 密钥保护返回无效数据。" }
            return if (protect) result else Base64.getDecoder().decode(result).toString(Charsets.UTF_8)
        } catch (error: Exception) {
            throw IllegalStateException("Windows 密钥保护失败，现有配置已保留。", error)
        } finally {
            if (process.isAlive) process.destroyForcibly()
            output.cancel(true)
            discardedErrors.cancel(true)
            written.cancel(true)
            io.shutdownNow()
        }
    }
}
