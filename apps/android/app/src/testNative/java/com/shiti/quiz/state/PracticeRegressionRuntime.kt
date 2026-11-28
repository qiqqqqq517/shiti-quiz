package com.shiti.quiz.state

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.shiti.quiz.data.AndroidQuizStorage
import java.io.File
import java.nio.file.Files
import java.util.UUID
import app.cash.sqldelight.db.SqlDriver

internal class DeferredCommitFailureFixture(
    val storage: AndroidQuizStorage,
    private val driver: SqlDriver,
    private val childTable: String,
    private val failOnKeys: Set<String> = setOf("study_records")
) {
    var enabled = true
    var failedCommits = 0
    var deferredInserts = 0

    fun install() {
        storage.afterWriteForTesting = { values ->
            if (enabled && values.keys.any { it in failOnKeys }) {
                failedCommits++
                driver.execute(null, "INSERT INTO $childTable VALUES (404)", 0)
                deferredInserts++
            }
        }
    }
}

internal fun installDeferredCommitFailure(
    context: Context,
    failOnKeys: Set<String> = setOf("study_records")
): DeferredCommitFailureFixture {
    val storage = AndroidQuizStorage.open(context)
    val driver = AndroidQuizStorage::class.java.getDeclaredField("driver").run {
        isAccessible = true
        get(storage) as SqlDriver
    }
    val suffix = UUID.randomUUID().toString().replace("-", "")
    driver.execute(null, "PRAGMA foreign_keys = ON", 0)
    driver.execute(null, "CREATE TABLE p1_parent_$suffix (id INTEGER PRIMARY KEY)", 0)
    driver.execute(null,
        "CREATE TABLE p1_child_$suffix (parent_id INTEGER REFERENCES p1_parent_$suffix(id) DEFERRABLE INITIALLY DEFERRED)",
        0
    )
    return DeferredCommitFailureFixture(storage, driver, "p1_child_$suffix", failOnKeys).also { it.install() }
}

internal class PracticeProbeContext(base: Context) : ContextWrapper(base) {
    private val namespace = "p1_${UUID.randomUUID()}"
    private val root = Files.createTempDirectory("p1-").toFile()

    override fun getApplicationContext(): Context = this
    override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
    override fun getNoBackupFilesDir(): File = File(root, "no_backup").apply { mkdirs() }
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
        baseContext.getSharedPreferences("${namespace}_$name", mode)

    fun dispose() {
        val resolved = root.canonicalFile
        val expectedParent = File(System.getProperty("java.io.tmpdir")!!).canonicalFile
        check(resolved.parentFile == expectedParent && resolved.name.startsWith("p1-"))
        resolved.deleteRecursively()
    }
}
