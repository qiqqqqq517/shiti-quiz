plugins {
    id("shiti.kmp.library")
    alias(libs.plugins.sqldelight)
}

kotlin {
    sourceSets {
        val commonMain by getting {
            dependencies {
                implementation(libs.sqldelight.runtime)
            }
        }
        val androidMain by getting {
            dependencies {
                implementation(libs.sqldelight.android.driver)
            }
        }
        val desktopMain by getting {
            dependencies {
                implementation(libs.sqldelight.sqlite.driver)
                implementation(libs.org.json)
            }
        }
        val jvmAndAndroidMain by getting {
            dependencies {
                api(project(":shared:core"))
                implementation(project(":shared:application"))
            }
        }
        val commonTest by getting {
            dependencies { implementation(kotlin("test")) }
        }
        val desktopTest by getting {
            kotlin.srcDir("src/desktopTestFixtures/kotlin")
            dependencies { implementation(kotlin("test-junit")) }
        }
    }
}

sqldelight {
    databases {
        create("QuizDatabase") {
            packageName.set("com.shiti.quiz.data")
            schemaOutputDirectory.set(file("src/commonMain/sqldelight/databases"))
            verifyMigrations.set(true)
        }
    }
}

android {
    namespace = "com.shiti.quiz.shared.data"
}
