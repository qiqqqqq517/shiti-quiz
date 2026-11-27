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
        val androidMain by getting
        val desktopMain by getting
        val jvmAndAndroidMain by getting
    }
}

android {
    namespace = "com.shiti.quiz.shared.core"
}
