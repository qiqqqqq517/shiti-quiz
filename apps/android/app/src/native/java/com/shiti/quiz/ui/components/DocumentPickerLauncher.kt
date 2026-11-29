package com.shiti.quiz.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher

/** Keep missing or restricted system document apps from terminating the current screen. */
internal fun <I> ActivityResultLauncher<I>.launchDocumentPicker(context: Context, input: I): Boolean {
    return try {
        launch(input)
        true
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "无法打开系统文件选择器，请启用系统文件应用后重试。", Toast.LENGTH_LONG).show()
        false
    } catch (_: SecurityException) {
        Toast.makeText(context, "无法打开系统文件选择器，请检查系统文件应用的权限后重试。", Toast.LENGTH_LONG).show()
        false
    }
}
