import org.gradle.api.tasks.testing.Test

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.jetbrains.compose) apply false
    alias(libs.plugins.sqldelight) apply false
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
        // Robolectric resolves SDK jars separately from Gradle; avoid repo1 rate limits.
        systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
        doFirst {
            val directory = file(testTmp)
            check(directory.isDirectory || directory.mkdirs()) {
                "Unable to create test temporary directory: $directory"
            }
        }
    }
}
