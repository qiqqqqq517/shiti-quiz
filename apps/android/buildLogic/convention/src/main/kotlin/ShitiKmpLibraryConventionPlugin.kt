import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinMultiplatformPluginWrapper
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

/**
 * 公共 KMP 库约定：androidTarget + jvm("desktop") + jvmAndAndroidMain 中间源集，
 * Android compileSdk 37 / minSdk 26 / JVM 17。模块只声明自己的依赖。
 *
 * 这里刻意使用显式 Gradle API（getByType / SAM 参数）而不是 .gradle.kts 的脚本糖，
 * 因为本文件编译在普通 Kotlin 源集里，没有 Kotlin DSL 的脚本接收者。
 */
class ShitiKmpLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply(KotlinMultiplatformPluginWrapper::class.java)
        pluginManager.apply("com.android.library")

        val kmp = extensions.getByType(KotlinMultiplatformExtension::class.java)
        kmp.androidTarget()
        kmp.jvm("desktop")
        val sourceSets = kmp.sourceSets
        sourceSets.create("jvmAndAndroidMain") { jvmAndAndroidMain ->
            jvmAndAndroidMain.dependsOn(sourceSets.getByName("commonMain"))
            sourceSets.getByName("androidMain").dependsOn(jvmAndAndroidMain)
            sourceSets.getByName("desktopMain").dependsOn(jvmAndAndroidMain)
        }

        tasks.withType(KotlinCompile::class.java).configureEach { task ->
            task.compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
        }

        val android = extensions.getByType(LibraryExtension::class.java)
        android.compileSdk = 37
        android.defaultConfig.minSdk = 26
        android.compileOptions.sourceCompatibility = JavaVersion.VERSION_17
        android.compileOptions.targetCompatibility = JavaVersion.VERSION_17
    }
}
