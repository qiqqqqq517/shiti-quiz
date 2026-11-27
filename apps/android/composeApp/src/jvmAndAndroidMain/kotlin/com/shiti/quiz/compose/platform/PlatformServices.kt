package com.shiti.quiz.compose.platform

import androidx.compose.ui.graphics.ImageBitmap
import com.shiti.quiz.importer.model.QuestionImage
import java.io.File

data class ImportDocument(val name: String, val bytes: ByteArray)

/** 平台文件、图片与设备凭据；凭据与普通偏好分别保存，均不进入内容备份。 */
interface PlatformServices {
    val assetRoot: File
    val appVersion: String get() = "unknown"
    fun chooseImportDocument(): ImportDocument?
    fun choosePdfDocument(): ImportDocument?
    fun saveDocument(suggestedName: String, bytes: ByteArray): Boolean
    fun decodeImage(path: String): ImageBitmap?
    fun saveImage(sourceName: String, order: Int, bytes: ByteArray): QuestionImage
    fun loadSecret(key: String): String?
    fun saveSecret(key: String, value: String?)
    fun loadSetting(key: String): String?
    fun saveSetting(key: String, value: String?)
    fun isUnmeteredNetwork(): Boolean = false
    fun isCharging(): Boolean = false
}
