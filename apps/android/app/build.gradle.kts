import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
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
            versionCode = 230
            buildConfigField("boolean", "MATH_RENDERING_ENABLED", (latexSource != "lite").toString())
            buildConfigField("boolean", "LATEX_COMPARISON_ENABLED", (latexComparison != null).toString())
            versionName = when {
                latexComparison != null -> "0.9.23-$latexComparison-test-builtin"
                noRatex -> "0.9.23-lite"
                else -> "0.9.23"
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
        kotlinCompilerExtensionVersion = libs.versions.composeCompiler.get()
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
    implementation(project(":shared:importer"))
    implementation(project(":shared:data"))
    implementation(project(":shared:application"))
    implementation(project(":shared:ai"))
    implementation(project(":composeApp"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.material3)
    implementation(libs.google.material)
    implementation(libs.okhttp)
    add("nativeImplementation", libs.androidx.work.runtime)
    add("nativeImplementation", project(":shared:cloud"))
    if (latexSource == "ratex") {
        add("nativeImplementation", libs.ratex.android)
    }
    testImplementation(libs.junit)
    add("testNativeImplementation", libs.kxml2)
    add("testNativeImplementation", libs.org.json)
    add("testNativeImplementation", libs.robolectric)
    add("testNativeImplementation", libs.coroutines.test)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
