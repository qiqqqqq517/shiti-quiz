package com.shiti.quiz.data

import android.content.Context
import android.util.Log
import app.cash.sqldelight.db.SqlDriver
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.IdentityHashMap
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Android lifecycle and migration adapter for the shared, authoritative SQLite store. */
internal class AndroidQuizStorage private constructor(private val context: Context) {
    private val driver: SqlDriver = AndroidDatabaseDriverFactory(context,
        File(context.filesDir.parentFile, "databases/shiti-quiz.db").apply {
            check(parentFile?.isDirectory == true || parentFile?.mkdirs() == true) { "无法创建本地数据库目录。" }
        }.absolutePath).createDriver()
    internal val databaseForTesting: QuizDatabase = DatabaseFactory.create(driver)
    // Identifies the writer without making facade caches retain any Context or driver.
    internal val contentCacheKey: Any = Any()
    private val store = CanonicalStateStore(databaseForTesting)
    private val worker = ScheduledThreadPoolExecutor(1) { task ->
        Thread(task, "shiti-data-writer").apply { isDaemon = true }
    }.apply { removeOnCancelPolicy = true }
    private val settingsLock = Any()
    private var pendingSettings: Map<String, String>? = null
    private var settingsTask: ScheduledFuture<*>? = null
    private val contentLock = Any()
    private var pendingContent: ((Long) -> PreparedContentWrite)? = null
    private var contentTask: ScheduledFuture<*>? = null
    // Accessed only by the writer. Direct restore/settlement writes invalidate facade snapshots.
    private var contentRevision = 0L
    @Volatile private var closed = false
    // Question payloads are immutable. Keep a successful catalog snapshot so study-only saves
    // can preserve the catalog without re-encoding every question.
    private var savedCatalog: List<BankImportData>? = null

    /** Called outside storage locks on the failing thread; UI owners must dispatch to Main. */
    @Volatile
    var onFailure: ((String) -> Unit)? = null

    internal var beforeCommitForTesting: ((Map<String, String?>) -> Unit)? = null
    internal var afterWriteForTesting: ((Map<String, String?>) -> Unit)? = null

    internal data class PreparedContentWrite(
        val values: Map<String, String?>,
        val banks: List<BankImportData>? = null,
        val onCommitted: (Long) -> Unit = {}
    )

    fun isPrimary(): Boolean = synchronized(this) { store.isPrimary() }

    fun values(): StoredStateValues {
        check(flush()) { "无法保存待处理的数据，请重试。" }
        return synchronized(this) {
            if (store.isPrimary()) {
                val snapshot = store.read()
                rememberCatalog(snapshot.banks)
                StoredStateValues(snapshot.values, snapshot.banks)
            } else StoredStateValues(legacyValues())
        }
    }

    /** Lightweight state access. Call values() when a normalized bank snapshot is also needed. */
    fun stateValues(): StoredStateValues {
        check(flush()) { "无法保存待处理的数据，请重试。" }
        return synchronized(this) {
            StoredStateValues(if (store.isPrimary()) store.readValues() else legacyValues())
        }
    }

    fun migrate(banks: List<BankImportData>, values: Map<String, String>): Boolean = runCatching {
        worker.submit<Boolean> {
            synchronized(this) {
                val applied = databaseForTesting.transactionWithResult {
                    beforeCommitForTesting?.invoke(values)
                    val applied = store.migrate(banks, values, System.currentTimeMillis())
                    afterWriteForTesting?.invoke(values)
                    applied
                }
                if (applied) {
                    rememberCatalog(banks)
                    contentRevision++
                }
                applied
            }
        }.get()
    }.onFailure { Log.w("ShitiStorage", "数据库迁移未完成；旧数据已保留。", it) }.getOrDefault(false)

    /** Synchronous completion is reserved for content, exam settlement and recovery transactions. */
    fun commit(values: Map<String, String?>, banks: List<BankImportData>? = null): Boolean {
        if (!flush()) return false
        val updates = values.toMap()
        return writeOnWorker {
            PreparedContentWrite(updates, banks)
        }
    }

    /** Capture immutable values on the caller, then compare and encode them on the writer. */
    fun commitContent(prepare: (Long) -> PreparedContentWrite): Boolean {
        if (!flush()) return false
        return writeOnWorker(prepare)
    }

    /**
     * 与 commitContent 同语义：先排空待写快照，再在写入线程上以单事务执行 [body]。
     * [values] 是该事务覆盖的字段形状，供故障注入探针观测（与内容写入的钩子同形）。
     * 返回 null 表示连排队都失败（flush 未过）；Result.failure 表示事务内抛异常并已回滚。
     */
    internal fun <T> transact(values: Map<String, String?> = emptyMap(), body: (QuizDatabase) -> T): Result<T>? {
        if (!flush()) return null
        val outcome = runCatching {
            worker.submit<Result<T>> {
                synchronized(this) {
                    runCatching {
                        databaseForTesting.transactionWithResult {
                            beforeCommitForTesting?.invoke(values)
                            val value = body(databaseForTesting)
                            afterWriteForTesting?.invoke(values)
                            value
                        }
                    }
                }
            }.get()
        }.getOrElse { error ->
            Log.w("ShitiStorage", "本地数据事务未提交。", error)
            Result.failure(error)
        }
        if (outcome.isFailure) {
            Log.w("ShitiStorage", "本地数据事务未提交。", outcome.exceptionOrNull())
            notifyFailure("本地保存失败，当前修改尚未落盘，请重试保存。")
        }
        return outcome
    }

    /** Ordinary learning edits coalesce; flush/read/transaction boundaries drain this queue. */
    fun saveContent(prepare: (Long) -> PreparedContentWrite) {
        synchronized(contentLock) {
            check(!closed) { "数据存储已关闭。" }
            pendingContent = prepare
            contentTask?.cancel(false)
            contentTask = worker.schedule({ persistPendingContent() }, 150L, TimeUnit.MILLISECONDS)
        }
    }

    private fun writeOnWorker(prepare: (Long) -> PreparedContentWrite): Boolean = runCatching {
        worker.submit<Boolean> {
            val prepared = prepare(contentRevision)
            applyContentWrite(prepared)
            true
        }.get()
    }.onFailure {
        Log.w("ShitiStorage", "本地数据事务未提交。", it)
        notifyFailure("本地保存失败，当前修改尚未落盘，请重试保存。")
    }.getOrDefault(false)

    private fun applyContentWrite(prepared: PreparedContentWrite) {
        val updates = prepared.values
        val banks = prepared.banks
        if (updates.isEmpty() && banks == null) {
            prepared.onCommitted(contentRevision)
            return
        }
        synchronized(this) {
            val catalog = banks ?: if ("banks" in updates) decodeBanks(updates["banks"]) else null
            val state = updates - "banks"
            var committedCatalog: List<BankImportData>? = null
            databaseForTesting.transaction {
                beforeCommitForTesting?.invoke(updates)
                if (!store.isPrimary()) {
                    val legacy = legacyValues()
                    AndroidLegacyStateValidator.validate(legacy)
                    val migratedCatalog = catalog ?: decodeBanks(legacy["banks"])
                    store.migrate(migratedCatalog,
                        (legacy - "banks") + state.filterValues { it != null }.mapValues { it.value!! },
                        System.currentTimeMillis())
                    store.save(null, state.filterValues { it == null })
                    committedCatalog = migratedCatalog
                } else {
                    val changedCatalog = catalog?.takeUnless { it == savedCatalog }
                    store.save(changedCatalog, state)
                    committedCatalog = changedCatalog
                }
                afterWriteForTesting?.invoke(updates)
            }
            committedCatalog?.let(::rememberCatalog)
            contentRevision++
            prepared.onCommitted(contentRevision)
        }
    }

    private fun persistPendingContent(): Boolean {
        val snapshot = synchronized(contentLock) { pendingContent } ?: return true
        return runCatching {
            applyContentWrite(snapshot(contentRevision))
            synchronized(contentLock) { if (pendingContent === snapshot) pendingContent = null }
            true
        }.onFailure {
            Log.w("ShitiStorage", "学习内容保存失败，保留待保存快照以便重试。", it)
            notifyFailure("学习内容尚未保存，请重试保存。")
        }.getOrDefault(false)
    }

    fun saveSettings(values: Map<String, String>) {
        val snapshot = values.toMap()
        synchronized(settingsLock) {
            check(!closed) { "数据存储已关闭。" }
            pendingSettings = snapshot
            settingsTask?.cancel(false)
            settingsTask = worker.schedule({ persistPendingSettings() }, 150L, TimeUnit.MILLISECONDS)
        }
    }

    /** A barrier before backups, content writes, lifecycle suspension and process-restart tests. */
    fun flush(): Boolean {
        synchronized(settingsLock) { settingsTask?.cancel(false); settingsTask = null }
        synchronized(contentLock) { contentTask?.cancel(false); contentTask = null }
        return runCatching { worker.submit<Boolean> {
            val contentSaved = persistPendingContent()
            val settingsSaved = persistPendingSettings()
            contentSaved && settingsSaved
        }.get() }
            .onFailure {
                Log.w("ShitiStorage", "待处理数据尚未保存。", it)
                notifyFailure("数据尚未保存，请重试保存。")
            }.getOrDefault(false)
    }

    private fun persistPendingSettings(): Boolean {
        val snapshot = synchronized(settingsLock) { pendingSettings } ?: return true
        return runCatching {
            synchronized(this) {
                var migratedCatalog: List<BankImportData>? = null
                databaseForTesting.transaction {
                    beforeCommitForTesting?.invoke(snapshot)
                    if (!store.isPrimary()) {
                        val legacy = legacyValues()
                        AndroidLegacyStateValidator.validate(legacy)
                        val catalog = decodeBanks(legacy["banks"])
                        store.migrate(catalog, (legacy - "banks") + snapshot,
                            System.currentTimeMillis())
                        migratedCatalog = catalog
                    } else SettingsStore(databaseForTesting).replace(AndroidSettingsStore.keys, snapshot)
                    afterWriteForTesting?.invoke(snapshot)
                }
                migratedCatalog?.let(::rememberCatalog)
            }
            synchronized(settingsLock) { if (pendingSettings === snapshot) pendingSettings = null }
            true
        }.onFailure {
            Log.w("ShitiStorage", "设置保存失败，保留待保存状态以便重试。", it)
            notifyFailure("设置保存失败，当前设置已保留，请重试保存。")
        }.getOrDefault(false)
    }

    private fun rememberCatalog(banks: List<BankImportData>) {
        savedCatalog = banks.map { it.copy(questions = it.questions.toList()) }
    }

    private fun notifyFailure(message: String) {
        runCatching { onFailure?.invoke(message) }
            .onFailure { Log.w("ShitiStorage", "保存失败通知未能送达。", it) }
    }

    private fun legacyValues(): Map<String, String> = context
        .getSharedPreferences("shiti_quiz_native", Context.MODE_PRIVATE).all
        .filterKeys { !credentialKey.containsMatchIn(it) && !it.startsWith("__") }
        .mapValues { (_, value) -> when (value) {
            is Set<*> -> JSONArray(value.filterIsInstance<String>()).toString()
            else -> value.toString()
        } }

    private fun close() {
        synchronized(settingsLock) {
            if (closed) return
            closed = true
        }
        onFailure = null
        if (!flush()) Log.w("ShitiStorage", "关闭测试存储前，仍有未保存的设置。")
        // Closing on the writer keeps the driver alive until all previously submitted work ends,
        // even if the caller's bounded shutdown wait times out.
        worker.submit { synchronized(this) { driver.close() } }
        worker.shutdown()
        if (!worker.awaitTermination(5, TimeUnit.SECONDS)) {
            Log.w("ShitiStorage", "数据写入仍在结束，数据库将在排队任务完成后关闭。")
        }
    }

    companion object {
        private val instances = IdentityHashMap<Context, AndroidQuizStorage>()
        private val credentialKey = Regex("(?i)(api.?key|password|token|secret|credential)")

        fun open(context: Context): AndroidQuizStorage = synchronized(instances) {
            val appContext = context.applicationContext
            instances.getOrPut(appContext) { AndroidQuizStorage(appContext) }
        }

        fun flushAll(): Boolean {
            val current = synchronized(instances) { instances.values.toList() }
            var saved = true
            current.forEach { if (!it.flush()) saved = false }
            return saved
        }

        internal fun resetForTesting() {
            val current = synchronized(instances) { instances.values.toList().also { instances.clear() } }
            current.forEach { it.close() }
        }

        private fun decodeBanks(raw: String?): List<BankImportData> {
            if (raw.isNullOrBlank()) return emptyList()
            val array = JSONArray(raw)
            return List(array.length()) { index ->
                val bank = array.getJSONObject(index)
                val questions = bank.optJSONArray("questions") ?: JSONArray()
                BankImportData(bank.getString("id"), bank.optString("name", "未命名题库"),
                    bank.optString("groupName", "未分组"),
                    List(questions.length()) { QuestionPayloadCodec.decodeJson(questions.getJSONObject(it)) })
            }
        }
    }
}

/** Immutable canonical values, plus a normalized catalog snapshot when SQLite is primary. */
internal class StoredStateValues(
    private val values: Map<String, String>,
    val banks: List<BankImportData>? = null
) {
    private val bankJson: String? by lazy {
        banks?.let { catalog -> JSONArray().apply { catalog.forEach { bank ->
            put(JSONObject().put("id", bank.id).put("name", bank.name).put("groupName", bank.groupName)
                .put("questions", JSONArray().apply { bank.questions.forEach { put(QuestionPayloadCodec.encodeBackup(it)) } }))
        } }.toString() }
    }

    fun getString(key: String, default: String? = null): String? =
        if (key == "banks" && banks != null) bankJson else values[key] ?: default
    fun getBoolean(key: String, default: Boolean): Boolean = values[key]?.toBooleanStrictOrNull() ?: default
    fun getInt(key: String, default: Int): Int = values[key]?.toIntOrNull() ?: default
    fun asMap(): Map<String, String> = if (banks == null) values.toMap() else values + ("banks" to bankJson!!)
}
