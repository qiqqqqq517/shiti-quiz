plugins {
    id("shiti.kmp.library")
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    sourceSets {
        val commonMain by getting {
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                // Icons are no longer pulled in transitively by Material 3.
                implementation(libs.compose.material.icons.extended)
            }
        }
        val commonTest by getting {
            dependencies { implementation(kotlin("test")) }
        }
        val androidMain by getting
        val desktopMain by getting
        desktopMain.dependencies {
            implementation(libs.org.json)
            implementation(libs.jlatexmath)
        }
        @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
        val desktopTest by getting {
            kotlin.srcDir("../shared/data/src/desktopTestFixtures/kotlin")
            dependencies {
                implementation(libs.sqldelight.sqlite.driver)
                implementation(compose.desktop.uiTestJUnit4)
                implementation(compose.desktop.currentOs)
                // The offscreen test host supplies the desktop Escape/back input bridge.
                implementation(libs.androidx.navigationevent)
                implementation(libs.androidx.navigationevent.compose)
            }
        }
        val jvmAndAndroidMain by getting {
            dependencies {
                implementation(project(":shared:core"))
                implementation(project(":shared:importer"))
                implementation(project(":shared:data"))
                implementation(project(":shared:application"))
                api(project(":shared:ai"))
                api(project(":shared:cloud"))
            }
        }
    }
}

android {
    namespace = "com.shiti.quiz.compose"
}
