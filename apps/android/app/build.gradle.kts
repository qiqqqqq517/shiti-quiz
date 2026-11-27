import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val latexComparison = providers.gradleProperty("latexComparison").orNull
val noRatex = providers.gradleProperty("noRatex").isPresent
require(latexComparison == null || latexComparison in setOf("ratex", "katex")) {
    "latexComparison must be ratex or katex"
}
require(latexComparison == null || !noRatex) { "Do not combine latexComparison and noRatex" }
val latexSource = latexComparison ?: if (noRatex) "lite" else "katex"

android {
    namespace = "com.shiti.quiz"
    compileSdk = 34

    defaultConfig {
        minSdk = 26
        targetSdk = 34
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "variant"

    productFlavors {
        create("native") {
            dimension = "variant"
            testInstrumentationRunner = "com.shiti.quiz.state.QuizRepositoryCloudRestoreSafetyInstrumentation"
            applicationId = "com.shiti.quiz"
            versionCode = 229
            buildConfigField("boolean", "MATH_RENDERING_ENABLED", (latexSource != "lite").toString())
            buildConfigField("boolean", "LATEX_COMPARISON_ENABLED", (latexComparison != null).toString())
            versionName = when {
                latexComparison != null -> "0.9.22-$latexComparison-test-builtin"
                noRatex -> "0.9.22-lite"
                else -> "0.9.22"
            }
            if (latexComparison != null) {
                applicationIdSuffix = ".$latexComparison.test"
            }
        }
    }

    signingConfigs {
        create("release") {
            val props = Properties()
            val propsFile = rootProject.file(
                providers.gradleProperty("releaseSigningProperties").getOrElse("keystore.properties")
            )
            if (propsFile.exists()) {
                props.load(propsFile.inputStream())
                storeFile = propsFile.parentFile.resolve(props["storeFile"] as String)
                storePassword = props["storePassword"] as String
                keyAlias = props["keyAlias"] as String
                keyPassword = props["keyPassword"] as String
            }
        }
    }

    buildTypes {
        release {
            signingConfig = if (latexComparison != null) signingConfigs.getByName("debug")
                else signingConfigs.getByName("release").takeIf { it.storeFile != null }
            isMinifyEnabled = true
            isShrinkResources = true
            // Only the RaTeX comparison package contains an Android native library.
            if (latexSource == "ratex") {
                ndk {
                    abiFilters += listOf("arm64-v8a")
                }
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += "-XXLanguage:+BreakContinueInInlineLambdas"
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    sourceSets.getByName("native").apply {
        java.srcDir("src/$latexSource/java")
        if (latexSource == "katex") assets.srcDir("src/katex/assets")
        if (latexComparison != null) {
            res.srcDir("src/$latexSource/res")
            assets.srcDir("src/latexComparison/assets")
        }
    }
    sourceSets.getByName("testNative").apply {
        java.srcDir("src/androidTestNative/java")
        if (latexSource == "katex") java.srcDir("src/testKatex/java")
    }
    // 原生文档和模板由 native 源集提供；旧 Web 文件仅保留为历史源码。
    sourceSets.getByName("main").assets.setSrcDirs(emptyList<String>())
    testOptions.unitTests.isIncludeAndroidResources = true

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

val exportNativeReleaseApk by tasks.registering(Copy::class) {
    val nativeVersionName = android.productFlavors.getByName("native").versionName
    from(layout.buildDirectory.file("outputs/apk/native/release/app-native-release.apk"))
    into(layout.buildDirectory.dir("outputs/shiti-quiz"))
    rename { "Shiti-Quiz-v$nativeVersionName-native-release.apk" }
}

afterEvaluate {
    tasks.named("assembleNativeRelease") {
        finalizedBy(exportNativeReleaseApk)
    }
}

dependencies {
    implementation(project(":shared:core"))
    implementation(project(":shared:data"))
    implementation(project(":shared:ai"))
    implementation(project(":composeApp"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.material3:material3")
    implementation("com.google.android.material:material:1.12.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    add("nativeImplementation", "androidx.work:work-runtime-ktx:2.9.1")
    add("nativeImplementation", project(":shared:cloud"))
    if (latexSource == "ratex") {
        add("nativeImplementation", "io.github.erweixin:ratex-android:0.1.15")
    }
    testImplementation("junit:junit:4.13.2")
    add("testNativeImplementation", "net.sf.kxml:kxml2:2.3.0")
    add("testNativeImplementation", "org.json:json:20240303")
    add("testNativeImplementation", "org.robolectric:robolectric:4.12.2")
    add("testNativeImplementation", "org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.1")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
