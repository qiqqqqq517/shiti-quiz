package com.shiti.quiz.data

import com.shiti.quiz.importer.model.Question

public data class StudyQuestionRef(
    val bankId: String,
    val bankName: String,
    val groupName: String = "未分组",
    val question: Question
)

public typealias StudyAnswerResult = com.shiti.quiz.core.study.StudyAnswerResult
public typealias StudyRecord = com.shiti.quiz.core.study.StudyRecord
public typealias StudyRecordSummary = com.shiti.quiz.core.study.StudyRecordSummary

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
