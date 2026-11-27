plugins {
    id("org.jetbrains.kotlin.jvm") version "1.9.24"
    `java-gradle-plugin`
}

group = "com.shiti.quiz.buildlogic"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    kotlinOptions.jvmTarget = "17"
}

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("shitiKmpLibrary") {
            id = "shiti.kmp.library"
            implementationClass = "ShitiKmpLibraryConventionPlugin"
        }
    }
}
