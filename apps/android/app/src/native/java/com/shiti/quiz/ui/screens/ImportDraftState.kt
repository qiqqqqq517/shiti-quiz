package com.shiti.quiz.ui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.shiti.quiz.ai.AiReviewSuggestion
import com.shiti.quiz.importer.assets.ExtractedImportImage
import com.shiti.quiz.importer.model.ImportResult
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.state.DEFAULT_BANK_GROUP_NAME

/** 由 Activity 的 ViewModelStore 持有，导航去配置或 Activity 重建不会重建导入草稿。 */
class ImportDraftState : ViewModel() {
    val rawText = mutableStateOf("")
    val answerText = mutableStateOf("")
    val importedImages = mutableStateOf<List<ExtractedImportImage>>(emptyList())
    val importedImageAssignments = mutableStateOf<Map<String, Int>>(emptyMap())
    val ocrImportActive = mutableStateOf(false)
    val selectedFileName = mutableStateOf("未选择文件")
    val selectedAnswerFileName = mutableStateOf("未选择答案文件")
    val importResult = mutableStateOf<ImportResult?>(null)
    val editableQuestions = mutableStateOf<List<Question>>(emptyList())
    val reviewMode = mutableStateOf(false)
    val reviewIndex = mutableStateOf(0)
    val reviewEditingIndex = mutableStateOf<Int?>(null)
    val reviewEditFromFilterList = mutableStateOf(false)
    val reviewFilterListFocusTick = mutableStateOf(0)
    val reviewFilterName = mutableStateOf("ALL")
    val statusText = mutableStateOf("")
    val isStatusWarn = mutableStateOf(false)
    val useDualImport = mutableStateOf(false)
    val rawTextEditorExpanded = mutableStateOf(true)
    val answerTextEditorExpanded = mutableStateOf(true)
    val previewOnlyAnomaly = mutableStateOf(false)
    val aiReviewedQuestionIds = mutableStateOf<List<String>>(emptyList())
    val aiAnalyzedQuestionIds = mutableStateOf<List<String>>(emptyList())
    val aiAnalysisAppliedQuestionIds = mutableStateOf<List<String>>(emptyList())
    val aiReviewSuggestions = mutableStateOf<List<AiReviewSuggestion>>(emptyList())
    val saveMode = mutableStateOf("NEW_BANK")
    val newBankGroupName = mutableStateOf(DEFAULT_BANK_GROUP_NAME)
    val newBankName = mutableStateOf("导入题库")
    val appendTargetBankId = mutableStateOf<String?>(null)

    /** 只有成功入库或用户明确重置才丢弃草稿；进入设置不调用。 */
    fun clear() {
        rawText.value = ""
        answerText.value = ""
        importedImages.value = emptyList()
        importedImageAssignments.value = emptyMap()
        ocrImportActive.value = false
        selectedFileName.value = "未选择文件"
        selectedAnswerFileName.value = "未选择答案文件"
        importResult.value = null
        editableQuestions.value = emptyList()
        reviewMode.value = false
        reviewIndex.value = 0
        reviewEditingIndex.value = null
        reviewEditFromFilterList.value = false
        reviewFilterListFocusTick.value = 0
        reviewFilterName.value = "ALL"
        statusText.value = ""
        isStatusWarn.value = false
        useDualImport.value = false
        rawTextEditorExpanded.value = true
        answerTextEditorExpanded.value = true
        previewOnlyAnomaly.value = false
        aiReviewedQuestionIds.value = emptyList()
        aiAnalyzedQuestionIds.value = emptyList()
        aiAnalysisAppliedQuestionIds.value = emptyList()
        aiReviewSuggestions.value = emptyList()
        saveMode.value = "NEW_BANK"
        newBankGroupName.value = DEFAULT_BANK_GROUP_NAME
        newBankName.value = "导入题库"
        appendTargetBankId.value = null
    }
}
