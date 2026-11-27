plugins {
    id("shiti.kmp.library")
}

kotlin {
    sourceSets {
        val commonMain by getting
        val androidMain by getting
        val desktopMain by getting {
            dependencies {
                implementation(libs.org.json)
                api(libs.kxml2)
            }
        }
        val jvmAndAndroidMain by getting {
            dependencies {
                api(project(":shared:core"))
                api(project(":shared:importer"))
                api(libs.okhttp)
            }
        }
        val desktopTest by getting {
            dependencies { implementation(kotlin("test-junit")) }
        }
    }
}

android {
    namespace = "com.shiti.quiz.shared.cloud"
}
