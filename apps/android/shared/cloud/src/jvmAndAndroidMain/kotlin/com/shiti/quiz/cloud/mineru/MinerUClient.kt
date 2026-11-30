package com.shiti.quiz.cloud.mineru

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

class MinerUClient private constructor(
    client: OkHttpClient,
    private val responsePolicy: MinerUResponseUrlPolicy
) {
    constructor() : this(defaultClient())
    constructor(client: OkHttpClient) : this(client, MinerUResponseUrlPolicy())

    private val client = client.newBuilder().followRedirects(false).followSslRedirects(false).build()
    private val responseClient = responsePolicy.client(this.client)

    fun requestFreeUpload(
        fileName: String,
        settings: MinerUSettings
    ): MinerUUploadTicket {
        val payload = JSONObject()
            .put("file_name", fileName)
            .put("language", settings.language)
            .put("enable_table", settings.enableTable)
            .put("is_ocr", settings.isOcr)
            .put("enable_formula", settings.enableFormula)
        settings.pageRange.trim().takeIf { it.isNotBlank() }?.let { payload.put("page_range", it) }

        val root = executeJson(
            Request.Builder()
                .url(FREE_UPLOAD_ENDPOINT)
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
        )
        val data = requireSuccess(root)
        return MinerUUploadTicket(
            taskId = data.requireText("task_id"),
            uploadUrl = data.requireHttpsUrl("file_url")
        )
    }

    fun requestPreciseUpload(
        fileName: String,
        token: String,
        settings: MinerUSettings,
        dataId: String
    ): MinerUUploadTicket {
        val file = JSONObject()
            .put("name", fileName)
            .put("data_id", dataId)
            .put("is_ocr", settings.isOcr)
        settings.pageRange.trim().takeIf { it.isNotBlank() }?.let { file.put("page_ranges", it) }

        val payload = JSONObject()
            .put("files", JSONArray().put(file))
            .put("model_version", settings.modelVersion.apiValue)
            .put("extra_formats", JSONArray(settings.extraFormats.filter { it in listOf("docx", "html", "latex") }))
            .put("language", settings.language)
            .put("enable_table", settings.enableTable)
            .put("enable_formula", settings.enableFormula)

        val root = executeJson(
            Request.Builder()
                .url(PRECISE_UPLOAD_ENDPOINT)
                .header("Authorization", "Bearer ${token.trim()}")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
        )
        val data = requireSuccess(root)
        val urls = data.optJSONArray("file_urls")
            ?: throw MinerUException("MinerU 未返回文件上传地址。")
        val uploadUrl = requirePublicHttpsUrl(urls.optString(0), "MinerU 返回的上传地址")
        return MinerUUploadTicket(
            batchId = data.requireText("batch_id"),
            uploadUrl = uploadUrl
        )
    }

    /** The signed MinerU upload explicitly requires no Content-Type header. */
    fun uploadSignedFile(uploadUrl: String, source: File, onProgress: (Long) -> Unit = {}) {
        require(source.isFile && source.length() > 0L) { "待上传 PDF 不存在或为空。" }
        val safeUrl = requirePublicHttpsUrl(uploadUrl, "MinerU 返回的上传地址")
        val request = Request.Builder()
            .url(safeUrl)
            .put(object : RequestBody() {
                override fun contentType() = null
                override fun contentLength() = source.length()
                override fun writeTo(sink: BufferedSink) {
                    source.inputStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        var uploaded = 0L
                        var lastReportedAt = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            sink.write(buffer, 0, read)
                            uploaded += read
                            val now = System.nanoTime()
                            if (now - lastReportedAt >= 200_000_000 || uploaded == source.length()) {
                                onProgress(uploaded)
                                lastReportedAt = now
                            }
                        }
                    }
                }
            })
            .build()
        withSafeFailure {
            execute(request, responseClient).use { response ->
                if (response.code !in setOf(200, 201, 204)) {
                    // No response body is needed to explain an upload failure.
                    throw MinerUException("PDF 上传失败（HTTP ${response.code}）。")
                }
            }
        }
    }

    fun queryFree(taskId: String): MinerUTaskStatus {
        val root = executeJson(
            Request.Builder()
                .url("$FREE_QUERY_ENDPOINT/${encodePathSegment(taskId)}")
                .get()
                .build()
        )
        val data = requireSuccess(root)
        return MinerUTaskStatus(
            state = knownTaskState(data.optString("state", "pending")),
            resultUrl = data.optNullableHttpsUrl("markdown_url"),
            errorCode = knownErrorCode(data.opt("err_code")?.toString().orEmpty()),
            errorMessage = taskErrorMessage(data)
        )
    }

    fun queryPrecise(batchId: String, token: String, fileName: String): MinerUTaskStatus {
        val root = executeJson(
            Request.Builder()
                .url("$PRECISE_QUERY_ENDPOINT/${encodePathSegment(batchId)}")
                .header("Authorization", "Bearer ${token.trim()}")
                .get()
                .build()
        )
        val data = requireSuccess(root)
        val result = findPreciseResult(data, fileName)
            ?: return MinerUTaskStatus(state = "pending")
        val progress = result.optJSONObject("extract_progress")
        return MinerUTaskStatus(
            state = knownTaskState(result.optString("state", "pending")),
            resultUrl = result.optNullableHttpsUrl("full_zip_url"),
            errorMessage = taskErrorMessage(result),
            extractedPages = progress?.optInt("extracted_pages", 0) ?: 0,
            totalPages = progress?.optInt("total_pages", 0) ?: 0
        )
    }

    fun download(url: String, destination: File, maxBytes: Long) {
        val safeUrl = requirePublicHttpsUrl(url, "MinerU 返回的结果地址")
        require(maxBytes > 0L) { "下载大小限制必须大于 0。" }
        val request = Request.Builder().url(safeUrl).get().build()
        var outputStarted = false
        var completed = false
        try {
            withSafeFailure {
                execute(request, responseClient).use { response ->
                    if (!response.isSuccessful) {
                        val message = "识别结果下载失败（HTTP ${response.code}）。"
                        // Expired/forbidden results stay deterministic failures.
                        if (response.code in 400..499) throw MinerUResultException(message)
                        throw MinerUException(message)
                    }
                    val body = response.body ?: throw MinerUException("识别结果为空。")
                    if (body.contentLength() > maxBytes) {
                        throw MinerUResultException("识别结果超过本地安全限制。")
                    }
                    destination.parentFile?.mkdirs()
                    FileOutputStream(destination).use { output ->
                        outputStarted = true
                        body.byteStream().use { input ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            var total = 0L
                            while (true) {
                                val count = input.read(buffer)
                                if (count <= 0) break
                                if (count.toLong() > maxBytes - total) {
                                    throw MinerUResultException("识别结果超过本地安全限制。")
                                }
                                total += count
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                }
            }
            completed = true
        } finally {
            // Streams are closed before deletion, including on Windows.
            if (outputStarted && !completed) destination.delete()
        }
    }

    private fun findPreciseResult(data: JSONObject, fileName: String): JSONObject? {
        val raw = data.opt("extract_result")
        return when (raw) {
            is JSONObject -> raw
            is JSONArray -> {
                (0 until raw.length())
                    .mapNotNull { raw.optJSONObject(it) }
                    .firstOrNull { it.optString("file_name") == fileName }
                    ?: raw.optJSONObject(0)
            }
            else -> null
        }
    }

    private fun executeJson(request: Request): JSONObject = withSafeFailure {
        execute(request).use { response ->
            if (!response.isSuccessful) throw MinerUException(httpErrorMessage(response.code))
            val raw = response.body?.source()?.let { source ->
                // request() and the limit both count bytes, before decoding UTF-8/JSON.
                if (source.request(MAX_JSON_BYTES + 1)) throw MinerUException("MinerU 返回的数据异常过大。")
                source.readUtf8()
            }.orEmpty()
            runCatching { JSONObject(raw) }
                .getOrElse { throw MinerUException("MinerU 返回了无法识别的数据。") }
        }
    }

    private fun execute(request: Request, transport: OkHttpClient = client) = transport.newCall(request).execute()

    private inline fun <T> withSafeFailure(block: () -> T): T = try {
        block()
    } catch (error: MinerUResultException) {
        // Rebuild safe errors so use/close cannot attach a raw suppressed transport error.
        throw MinerUResultException(error.message ?: "识别结果处理失败。")
    } catch (error: MinerUException) {
        throw MinerUException(error.message ?: "MinerU 请求失败，请稍后重试。")
    } catch (_: SocketTimeoutException) {
        throw MinerUException("连接 MinerU 超时，请稍后继续查询。")
    } catch (_: IOException) {
        throw MinerUException("MinerU 网络或文件传输失败，请检查网络与本地文件后重试。")
    }

    fun cancelActiveRequests() {
        client.dispatcher.cancelAll()
        responseClient.dispatcher.cancelAll()
    }

    private fun requireSuccess(root: JSONObject): JSONObject {
        val code = root.opt("code")?.toString().orEmpty()
        if (code != "0") {
            val safeCode = knownErrorCode(code)
            val label = safeCode?.let { "（$it）" }.orEmpty()
            throw MinerUException("MinerU 请求失败$label：${minerUErrorMessage(safeCode.orEmpty())}")
        }
        return root.optJSONObject("data") ?: throw MinerUException("MinerU 返回数据不完整。")
    }

    private fun JSONObject.requireText(key: String): String {
        return optString(key).takeIf { it.isNotBlank() }
            ?: throw MinerUException("MinerU 返回数据缺少 $key。")
    }

    private fun JSONObject.requireHttpsUrl(key: String): String {
        return requirePublicHttpsUrl(requireText(key), "MinerU 返回的 $key")
    }

    private fun JSONObject.optNullableHttpsUrl(key: String): String? {
        val value = optString(key)
        return runCatching { requirePublicHttpsUrl(value, "MinerU 返回的 $key") }.getOrNull()
    }

    private fun requirePublicHttpsUrl(url: String, subject: String): String =
        responsePolicy.requireUrl(url, subject)

    private fun encodePathSegment(value: String): String {
        require(value.matches(Regex("[A-Za-z0-9._-]+"))) { "任务 ID 格式无效。" }
        return value
    }

    private fun httpErrorMessage(code: Int): String {
        val prefix = when (code) {
            401, 403 -> "MinerU Token 无效或无权限"
            413 -> "上传文件超过服务限制"
            429 -> "免费接口请求过于频繁，请稍后再试"
            in 500..599 -> "MinerU 服务暂时不可用"
            else -> "MinerU 请求失败（HTTP $code）"
        }
        return "$prefix。"
    }

    private fun knownErrorCode(code: String): String? = when (code) {
        "-30001", "-30002", "-30003", "-30004", "A0202", "A0211", "-60005", "-60006", "-60009" -> code
        else -> null
    }

    private fun knownTaskState(value: String): String = when (value) {
        "done", "failed", "running", "converting", "waiting-file", "uploading", "pending" -> value
        else -> "unknown"
    }

    private fun taskErrorMessage(data: JSONObject): String? {
        if (data.optString("err_msg").isBlank() && data.optString("state") != "failed") return null
        val code = knownErrorCode(data.opt("err_code")?.toString().orEmpty())
        return if (code != null) minerUErrorMessage(code) else "MinerU 识别失败，请检查文件或稍后重试。"
    }

    private fun minerUErrorMessage(code: String): String = when (code) {
        "-30001" -> "文件超过免费模式 10MB 限制。"
        "-30002" -> "免费模式不支持该文件类型。"
        "-30003" -> "页数超过免费模式限制，请指定不超过 20 页的范围或使用精准模式。"
        "-30004" -> "识别参数无效。"
        "A0202", "A0211" -> "Token 无效或已过期。"
        "-60005" -> "文件超过精准模式 200MB 限制。"
        "-60006" -> "页数超过精准模式 200 页限制。"
        "-60009" -> "识别队列已满，请稍后重试。"
        else -> "请稍后重试。"
    }

    companion object {
        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.MINUTES)
            .callTimeout(15, TimeUnit.MINUTES)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        /** Explicit module-internal seam; cannot be enabled by remote URLs or user settings. */
        internal fun forLoopbackTests(client: OkHttpClient): MinerUClient =
            MinerUClient(client, MinerUResponseUrlPolicy { it.isLoopbackAddress })

        private const val FREE_UPLOAD_ENDPOINT = "https://mineru.net/api/v1/agent/parse/file"
        private const val FREE_QUERY_ENDPOINT = "https://mineru.net/api/v1/agent/parse"
        private const val PRECISE_UPLOAD_ENDPOINT = "https://mineru.net/api/v4/file-urls/batch"
        private const val PRECISE_QUERY_ENDPOINT = "https://mineru.net/api/v4/extract-results/batch"
        private const val MAX_JSON_BYTES = 2_000_000L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

open class MinerUException(message: String) : IOException(message)

/**
 * 结果本身有问题的确定性失败（超限、解不出正文等）。重复拉取同一个结果不会有不同结局，
 * 因此调用方应直接判定任务失败，而不是当作可恢复的瞬时中断。
 */
class MinerUResultException(message: String) : MinerUException(message)
