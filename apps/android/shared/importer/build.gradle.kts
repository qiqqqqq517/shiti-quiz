plugins {
    id("shiti.kmp.library")
}

kotlin {
    sourceSets {
        val jvmAndAndroidMain by getting {
            dependencies {
                api(project(":shared:core"))
            }
        }
        val androidMain by getting {
            dependencies { implementation(libs.pdfbox.android) }
        }
        val desktopMain by getting {
            dependencies {
                implementation(libs.kxml2)
                implementation(libs.pdfbox)
            }
        }
        val desktopTest by getting {
            dependencies { implementation(kotlin("test-junit")) }
        }
    }
}

android {
    namespace = "com.shiti.quiz.shared.importer"
}
