plugins {
    id("shiti.kmp.library")
}

kotlin {
    sourceSets {
        val commonMain by getting
        val commonTest by getting {
            dependencies {
                implementation(kotlin("test"))
            }
        }
        val desktopTest by getting {
            dependencies { implementation(kotlin("test-junit")) }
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
        val jvmAndAndroidMain by getting
    }
}

android {
    namespace = "com.shiti.quiz.shared.core"
}
