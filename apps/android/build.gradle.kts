import org.gradle.api.tasks.testing.Test

plugins {
    id("com.android.application") version "8.5.2" apply false
    id("com.android.library") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "1.9.24" apply false
    id("org.jetbrains.kotlin.multiplatform") version "1.9.24" apply false
    id("org.jetbrains.kotlin.jvm") version "1.9.24" apply false
    id("org.jetbrains.compose") version "1.6.11" apply false
    id("app.cash.sqldelight") version "2.0.2" apply false
}

// Robolectric and SQLite tests create nested temporary files. Keep the test worker's
// temporary directory short on Windows, while allowing CI/users to provide an even
// shorter path through SHITI_TEST_TMP when the checkout itself is deeply nested.
allprojects {
    val shitiTestTmp = providers.environmentVariable("SHITI_TEST_TMP")
    tasks.withType<Test>().configureEach {
        val testTmp = shitiTestTmp.orNull
            ?: System.getenv("LOCALAPPDATA")?.let { "$it/Temp" }
            ?: System.getProperty("java.io.tmpdir")
            ?: error("No temporary directory is available for tests")
        systemProperty("java.io.tmpdir", testTmp)
        doFirst {
            val directory = file(testTmp)
            check(directory.isDirectory || directory.mkdirs()) {
                "Unable to create test temporary directory: $directory"
            }
        }
    }
}
