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
        val commonTest by getting {
            dependencies { implementation(kotlin("test")) }
        }
        val desktopTest by getting {
            dependencies { implementation(kotlin("test-junit")) }
        }
    }
}

android {
    namespace = "com.shiti.quiz.shared.application"
}
