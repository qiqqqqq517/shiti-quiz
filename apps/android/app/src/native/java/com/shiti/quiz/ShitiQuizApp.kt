package com.shiti.quiz

import android.app.Application
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 记录未捕获异常，便于在无 adb 环境下排查闪退。
 * 日志写入 filesDir/crash/last_crash.txt，设置页可查看与复制。
 */
class ShitiQuizApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { writeCrashLog(thread, throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun writeCrashLog(thread: Thread, throwable: Throwable) {
        val stack = StringWriter().also { writer ->
            PrintWriter(writer).use { throwable.printStackTrace(it) }
        }.toString()
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val text = buildString {
            appendLine("时间: $time")
            appendLine("线程: ${thread.name}")
            appendLine("异常: ${throwable::class.java.name}")
            appendLine("信息: ${throwable.message}")
            appendLine()
            append(stack)
        }
        val dir = File(filesDir, "crash")
        if (!dir.exists()) dir.mkdirs()
        File(dir, "last_crash.txt").writeText(text)
    }
}
