plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.compose)
}

val desktopPackageVersion = "0.9.26"
val generatedBuildInfo = layout.buildDirectory.dir("generated/source/buildInfo/kotlin")
val generateDesktopBuildInfo by tasks.registering {
    inputs.property("desktopPackageVersion", desktopPackageVersion)
    outputs.dir(generatedBuildInfo)
    doLast {
        val target = generatedBuildInfo.get().file("com/shiti/quiz/desktop/DesktopBuildInfo.kt").asFile
        target.parentFile.mkdirs()
        target.writeText("package com.shiti.quiz.desktop\ninternal object DesktopBuildInfo { const val VERSION = \"$desktopPackageVersion\" }\n")
    }
}
kotlin.sourceSets.getByName("main").kotlin.srcDir(generatedBuildInfo)
kotlin.sourceSets.getByName("test").kotlin.srcDir("../shared/data/src/desktopTestFixtures/kotlin")
tasks.named("compileKotlin") { dependsOn(generateDesktopBuildInfo) }

dependencies {
    implementation(project(":shared:core"))
    implementation(project(":shared:importer"))
    implementation(project(":shared:application"))
    implementation(project(":shared:data"))
    implementation(project(":shared:ai"))
    implementation(project(":composeApp"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.sqldelight.sqlite.driver)
}

compose.desktop {
    application {
        mainClass = "com.shiti.quiz.desktop.MainKt"
        nativeDistributions {
            targetFormats(
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi,
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Exe,
            )
            modules("java.sql", "java.desktop", "java.xml")
            packageName = "ShitiQuiz"
            packageVersion = desktopPackageVersion
            windows {
                upgradeUuid = "4F3229D3-5582-3D05-820E-A3B0CCA84A56"
            }
        }
    }
}
