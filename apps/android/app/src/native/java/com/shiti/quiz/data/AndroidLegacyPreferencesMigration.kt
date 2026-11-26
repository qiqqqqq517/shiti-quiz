package com.shiti.quiz.data

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import app.cash.sqldelight.db.SqlDriver
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.state.QuizBank
import com.shiti.quiz.state.QuizRepository
import org.json.JSONArray

/** Mirrors the retained Android preferences snapshot into SQLDelight without making SQLite authoritative. */
internal object AndroidLegacyPreferencesMigration {
    private const val PREFERENCES_NAME = "shiti_quiz_native"
    private const val SNAPSHOT_META_PREFERENCES_NAME = "shiti_quiz_sqlite_sync"
    private const val SNAPSHOT_GENERATION_KEY = "snapshot_generation"
    private const val MIGRATION_ID = "android_preferences_to_sqlite_v1"
    private const val BANKS_PREFERENCE_KEY = "banks"
    private const val SYNC_DELAY_MILLIS = 600L
    private const val MAX_SYNC_RETRIES = 3
    private val credentialKey = Regex("(?i)(api.?key|password|token|secret|credential)")
    private val workerThread = HandlerThread("shiti-legacy-migration").apply { start() }
    private val worker = Handler(workerThread.looper)
    private val snapshotLock = Any()
    private var pendingSnapshotSync: PendingSnapshotSync? = null
    private var pendingSettingsSync: Runnable? = null
    private var latestSettingsSnapshot: Map<String, String>? = null
    @Volatile
    internal var snapshotMirrorState: SnapshotMirrorState = SnapshotMirrorState.IDLE
        private set
    @Volatile
    internal var snapshotMirrorGeneration: Long = 0L
        private set

    internal enum class SnapshotMirrorState {
        IDLE,
        PENDING,
        SUCCEEDED,
        FAILED,
        SUPERSEDED
    }

    private data class Snapshot(
        val generation: Long,
        val banks: List<BankImportData>,
        val state: Map<String, String>,
        val retryAttempt: Int = 0
    )

    private data class PendingSnapshotSync(
        val generation: Long,
        val runnable: Runnable
    )

    fun enqueue(context: Context, banks: List<QuizBank>) {
        scheduleSnapshotSync(context, banks)
    }

    fun scheduleSnapshotSync(context: Context, banks: List<QuizBank>) {
        val appContext = context.applicationContext
        val snapshot = createSnapshot(appContext, copyBanks(banks)) ?: return
        scheduleSnapshotSyncIfCurrent(appContext, snapshot)
    }

    /** 设置镜像只更新白名单状态；不能使尚未完成的题库快照失效。 */
    fun scheduleSettingsSync(context: Context) {
        val appContext = context.applicationContext
        lateinit var sync: Runnable
        sync = Runnable {
            val stillPending = synchronized(snapshotLock) {
                if (pendingSettingsSync !== sync) false
                else {
                    pendingSettingsSync = null
                    true
                }
            }
            if (stillPending) syncSettings(appContext)
        }
        synchronized(snapshotLock) {
            latestSettingsSnapshot = AndroidSettingsStore.snapshot(
                appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            )
            pendingSettingsSync?.let(worker::removeCallbacks)
            pendingSettingsSync = sync
            worker.postDelayed(sync, SYNC_DELAY_MILLIS)
        }
    }

    internal fun migrateNow(context: Context, banks: List<BankImportData>): Boolean {
        val appContext = context.applicationContext
        val state = readLegacyState(appContext)
        val copiedBanks = banks.map { it.copy(questions = it.questions.map(::copyQuestion)) }
        if (!hasValidLegacyBankSnapshot(state, copiedBanks)) return false
        return migrateSnapshot(appContext, copiedBanks, state)
    }

    private fun migrateSnapshot(
        context: Context,
        banks: List<BankImportData>,
        state: Map<String, String>
    ): Boolean {
        var driver: SqlDriver? = null
        return try {
            driver = AndroidDatabaseDriverFactory(context).createDriver()
            QuestionBankStore(DatabaseFactory.create(driver)).migrateLegacySnapshotIfNeeded(
                migrationId = MIGRATION_ID,
                banks = banks,
                state = state,
                appliedAtEpochMillis = System.currentTimeMillis()
            )
        } catch (error: Throwable) {
            // Legacy preferences remain intact so the operation can be retried on the next launch.
            Log.w("ShitiMigration", "旧版本地数据暂未复制到共享数据库；保留原数据并在下次启动重试。", error)
            false
        } finally {
            runCatching { driver?.close() }
                .onFailure { error -> Log.w("ShitiMigration", "关闭共享数据库连接失败。", error) }
        }
    }

    private fun createSnapshot(context: Context, banks: List<BankImportData>): Snapshot? = synchronized(snapshotLock) {
        val state = readLegacyState(context)
        val generation = reserveSnapshotGeneration(context) ?: return@synchronized null
        // 只接受明确排队时捕获的设置，不能把后来尚未排队的 preferences 混入旧快照。
        latestSettingsSnapshot = state.filterKeys { it in AndroidSettingsStore.keys }
        Snapshot(generation, banks, state)
    }

    private fun hasValidLegacyBankSnapshot(state: Map<String, String>, banks: List<BankImportData>): Boolean {
        val rawBanks = state[BANKS_PREFERENCE_KEY]
            ?: run {
                Log.w("ShitiMigration", "旧题库快照不存在；跳过数据库镜像以保护已有题库。")
                return false
            }
        val bankArray = runCatching { JSONArray(rawBanks) }.getOrElse { error ->
            Log.w("ShitiMigration", "旧题库 JSON 无法解析；跳过数据库镜像以保护已有题库。", error)
            return false
        }
        if (bankArray.length() != banks.size) {
            Log.w(
                "ShitiMigration",
                "旧题库条目数与当前解析结果不一致；跳过数据库镜像以保护已有题库。"
            )
            return false
        }
        if (banks.indices.any { index ->
                bankArray.optJSONObject(index)?.optString("id") != banks[index].id
            }
        ) {
            Log.w("ShitiMigration", "旧题库 ID 与当前解析结果不一致；跳过数据库镜像以保护已有题库。")
            return false
        }
        return true
    }

    private fun readLegacyState(context: Context): Map<String, String> {
        return context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE).all
            .filterKeys { !credentialKey.containsMatchIn(it) }
            .mapValues { (_, value) -> encodePreferenceValue(value) }
    }

    private fun reserveSnapshotGeneration(context: Context): Long? = synchronized(snapshotLock) {
        val preferences = context.getSharedPreferences(SNAPSHOT_META_PREFERENCES_NAME, Context.MODE_PRIVATE)
        val current = preferences.getLong(SNAPSHOT_GENERATION_KEY, 0L)
        if (current == Long.MAX_VALUE) {
            Log.e("ShitiMigration", "SQLite 快照版本已达到上限；本次镜像未排队。")
            return@synchronized null
        }
        val next = current + 1L
        if (!preferences.edit().putLong(SNAPSHOT_GENERATION_KEY, next).commit()) {
            Log.w("ShitiMigration", "无法保存 SQLite 快照版本；本次镜像未排队。")
            null
        } else {
            snapshotMirrorGeneration = next
            snapshotMirrorState = SnapshotMirrorState.PENDING
            next
        }
    }

    private fun scheduleSnapshotSyncIfCurrent(context: Context, snapshot: Snapshot) {
        val sync = Runnable {
            val stillCurrent = synchronized(snapshotLock) {
                val current = context.getSharedPreferences(SNAPSHOT_META_PREFERENCES_NAME, Context.MODE_PRIVATE)
                    .getLong(SNAPSHOT_GENERATION_KEY, 0L) == snapshot.generation
                if (pendingSnapshotSync?.generation == snapshot.generation) pendingSnapshotSync = null
                current
            }
            if (!stillCurrent) return@Runnable
            syncSnapshot(context, snapshot)
        }

        synchronized(snapshotLock) {
            val latest = context.getSharedPreferences(SNAPSHOT_META_PREFERENCES_NAME, Context.MODE_PRIVATE)
                .getLong(SNAPSHOT_GENERATION_KEY, 0L)
            if (latest != snapshot.generation) return
            pendingSnapshotSync?.let { worker.removeCallbacks(it.runnable) }
            pendingSnapshotSync = PendingSnapshotSync(snapshot.generation, sync)
            worker.postDelayed(sync, SYNC_DELAY_MILLIS)
        }
    }

    private fun syncSnapshot(context: Context, snapshot: Snapshot) {
        if (!isLatestSnapshot(context, snapshot)) {
            recordSnapshotState(snapshot, SnapshotMirrorState.SUPERSEDED)
            return
        }
        if (!hasValidLegacyBankSnapshot(snapshot.state, snapshot.banks)) {
            recordSnapshotState(snapshot, SnapshotMirrorState.FAILED)
            return
        }
        var driver: SqlDriver? = null
        var applied: Boolean? = null
        var failure: Throwable? = null
        try {
            driver = AndroidDatabaseDriverFactory(context).createDriver()
            val state = synchronized(snapshotLock) {
                latestSettingsSnapshot?.let { settings ->
                    (snapshot.state - AndroidSettingsStore.keys) + settings
                } ?: snapshot.state
            }
            applied = QuestionBankStore(DatabaseFactory.create(driver)).replaceSnapshot(
                banks = snapshot.banks,
                state = state +
                    (ANDROID_SNAPSHOT_GENERATION_STATE_KEY to snapshot.generation.toString()),
                appliedAtEpochMillis = System.currentTimeMillis()
            )
        } catch (error: Throwable) {
            failure = error
        } finally {
            runCatching { driver?.close() }
                .onFailure { error ->
                    if (failure == null) failure = error
                    else failure?.addSuppressed(error)
                }
        }

        when {
            failure != null -> {
                if (snapshot.retryAttempt < MAX_SYNC_RETRIES && isLatestSnapshot(context, snapshot)) {
                    Log.w("ShitiMigration", "SQLite 镜像同步失败，将自动重试。", failure)
                    val retry = snapshot.copy(retryAttempt = snapshot.retryAttempt + 1)
                    worker.postDelayed({ syncSnapshot(context, retry) }, 500L * (1L shl snapshot.retryAttempt))
                } else {
                    Log.w("ShitiMigration", "SQLite 镜像同步失败；SharedPreferences 保持为当前数据源，下次启动会重试。", failure)
                    recordSnapshotState(snapshot, SnapshotMirrorState.FAILED)
                }
            }
            applied == true -> recordSnapshotState(snapshot, SnapshotMirrorState.SUCCEEDED)
            else -> {
                Log.d("ShitiMigration", "忽略较旧的 SQLite 题库快照。")
                recordSnapshotState(snapshot, SnapshotMirrorState.SUPERSEDED)
            }
        }
    }

    private fun syncSettings(context: Context, retryAttempt: Int = 0) {
        // 旧任务和重试都使用最新的已排队设置，避免在题库恢复后反写旧值。
        val settings = synchronized(snapshotLock) { latestSettingsSnapshot } ?: return
        var driver: SqlDriver? = null
        var failure: Throwable? = null
        try {
            driver = AndroidDatabaseDriverFactory(context).createDriver()
            val database = DatabaseFactory.create(driver)
            database.transaction {
                if (!CanonicalStateStore(database).isPrimary()) {
                    SettingsStore(database).replace(AndroidSettingsStore.keys, settings)
                }
            }
        } catch (error: Throwable) {
            failure = error
        } finally {
            runCatching { driver?.close() }
                .onFailure { error ->
                    if (failure == null) failure = error
                    else failure?.addSuppressed(error)
                }
        }
        if (failure != null) {
            if (retryAttempt < MAX_SYNC_RETRIES) {
                Log.w("ShitiMigration", "SQLite 设置镜像同步失败，将自动重试。", failure)
                worker.postDelayed({ syncSettings(context, retryAttempt + 1) }, 500L * (1L shl retryAttempt))
            } else {
                Log.w("ShitiMigration", "SQLite 设置镜像同步失败；SharedPreferences 保留当前设置，下次启动会重试。", failure)
            }
        }
    }

    internal fun stopForPrimaryStorage() {
        synchronized(snapshotLock) {
            worker.removeCallbacksAndMessages(null)
            pendingSnapshotSync = null
            pendingSettingsSync = null
            latestSettingsSnapshot = null
            snapshotMirrorState = SnapshotMirrorState.IDLE
            snapshotMirrorGeneration = 0L
        }
    }

    internal fun resetForTesting() = stopForPrimaryStorage()

    private fun isLatestSnapshot(context: Context, snapshot: Snapshot): Boolean = synchronized(snapshotLock) {
        context.getSharedPreferences(SNAPSHOT_META_PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getLong(SNAPSHOT_GENERATION_KEY, 0L) == snapshot.generation
    }

    private fun recordSnapshotState(snapshot: Snapshot, state: SnapshotMirrorState) {
        synchronized(snapshotLock) {
            val latest = snapshot.generation == snapshotMirrorGeneration
            if (latest) snapshotMirrorState = state
        }
    }

    private fun copyBanks(banks: List<QuizBank>): List<BankImportData> = banks.map { bank ->
        BankImportData(bank.id, bank.name, bank.groupName, bank.questions.map(::copyQuestion))
    }

    private fun copyQuestion(question: Question): Question = question.copy(
        options = question.options.toList(),
        answer = question.answer.toList(),
        blankAnswers = question.blankAnswers.map { it.toList() },
        clozeItems = question.clozeItems.map { it.copy(options = it.options.toList()) },
        subQuestions = question.subQuestions.map { sub ->
            sub.copy(
                options = sub.options.toList(),
                answer = sub.answer.toList(),
                blankAnswers = sub.blankAnswers.map { it.toList() }
            )
        },
        images = question.images.toList(),
        knowledgePoints = question.knowledgePoints.toList(),
        tags = question.tags.toList(),
        warnings = question.warnings.toList(),
        inkStrokes = question.inkStrokes.map { it.copy(points = it.points.toList()) }
    )

    private fun encodePreferenceValue(value: Any?): String = when (value) {
        null -> "null"
        is String -> value
        is Set<*> -> JSONArray(value.filterIsInstance<String>()).toString()
        is Boolean, is Number -> value.toString()
        else -> value.toString()
    }
}
