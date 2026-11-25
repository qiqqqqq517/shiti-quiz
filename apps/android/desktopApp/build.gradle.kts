plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
}

dependencies {
    implementation(project(":shared:core"))
    implementation(project(":shared:data"))
    implementation(project(":shared:ai"))
    implementation(project(":composeApp"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    testImplementation(kotlin("test-junit"))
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
            packageVersion = "0.9.19"
        }
    }
}
