package com.shiti.quiz.data

import com.shiti.quiz.importer.model.Question
import java.util.UUID

public data class StudyQuestionRef(
    val bankId: String,
    val bankName: String,
    val groupName: String = "未分组",
    val question: Question
)

public data class StudyAnswerResult(
    val question: Question,
    val userAnswer: List<String>,
    val userBlankAnswers: List<String> = emptyList(),
    val correct: Boolean,
    val answerText: String,
    val earnedScore: Double? = null,
    val maxScore: Double? = null,
    val autoScored: Boolean = true,
    val sourceBankId: String? = null,
    val sourceBankName: String? = null
)

public data class StudyRecord(
    val id: String = UUID.randomUUID().toString(),
    val bankId: String? = null,
    val bankName: String = "全部题库",
    val source: String = "练习",
    val title: String = "学习记录",
    val total: Int = 0,
    val correct: Int = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val durationSeconds: Int? = null,
    val autoSubmitted: Boolean = false,
    val startedAt: Long? = null,
    val earnedScore: Double? = null,
    val totalScore: Double? = null,
    val questionResults: List<StudyAnswerResult> = emptyList(),
    val scopeType: String? = null,
    val scopeName: String? = null
)

/** 首页所需的记录摘要，省去历史逐题答案与题目快照的解码。 */
public data class StudyRecordSummary(
    val id: String,
    val bankId: String?,
    val title: String,
    val source: String,
    val total: Int,
    val correct: Int,
    val timestamp: Long
)

public typealias WrongEntry = com.shiti.quiz.core.study.WrongEntry

public data class FavoriteEntry(
    val bankId: String,
    val bankName: String,
    val question: Question,
    val favoritedAt: Long = System.currentTimeMillis()
)

public data class SlashedEntry(
    val bankId: String,
    val questionKey: String,
    val slashedAt: Long = System.currentTimeMillis()
)

public data class BackupPreview(
    val bankCount: Int,
    val questionCount: Int,
    val wrongCount: Int,
    val favoriteCount: Int,
    val recordCount: Int,
    val slashedCount: Int,
    val assetCount: Int
)
