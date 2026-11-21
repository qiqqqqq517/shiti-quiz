import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.library")
}

tasks.withType<KotlinCompile>().configureEach { kotlinOptions.jvmTarget = "17" }

kotlin {
    androidTarget()
    jvm("desktop")
    sourceSets {
        val commonMain by getting
        val androidMain by getting
        val desktopMain by getting {
            dependencies {
                implementation("org.json:json:20240303")
                api("net.sf.kxml:kxml2:2.3.0")
            }
        }
        val jvmAndAndroidMain by creating {
            dependsOn(commonMain)
            androidMain.dependsOn(this)
            desktopMain.dependsOn(this)
            dependencies {
                api(project(":shared:core"))
                api("com.squareup.okhttp3:okhttp:4.12.0")
            }
        }
        val desktopTest by getting {
            dependencies { implementation(kotlin("test-junit")) }
        }
    }
}

android {
    namespace = "com.shiti.quiz.shared.cloud"
    compileSdk = 34
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
