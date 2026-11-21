package com.shiti.quiz.compose.study

import com.shiti.quiz.core.study.AnswerEvaluator
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.importer.model.ClozeSupport
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.random.Random

public data class StudyLaunch(val refs: List<StudyQuestionRef>, val label: String, val source: String = "练习")

public enum class StudyMode(val label: String) {
    INSTANT("即时练习"), BATCH("批量练习"), RECITE("背题"), EXAM("考试")
}

public data class StudySelectionConfig(
    val allowedTypes: Set<QuestionType> = QuestionType.values().toSet(),
    val count: Int = Int.MAX_VALUE,
    val randomize: Boolean = false,
    val preferUnseen: Boolean = false,
    val startIndex: Int = 0,
    val exam: Boolean = false,
    val typeCounts: Map<QuestionType, Int>? = null
)

public data class StudySelection(
    val refs: List<StudyQuestionRef>,
    val sourceCount: Int,
    val startIndex: Int,
    val nextProgressIndex: Int
)

public fun studyQuestionKey(ref: StudyQuestionRef): String = "${ref.bankId}#${ref.question.id}"

public fun isReliableExamQuestion(question: Question): Boolean = when (question.type) {
    QuestionType.SHORT -> false
    QuestionType.CLOZE -> ClozeSupport.hasCompleteReference(question)
    QuestionType.BLANK -> {
        val complete = if (MultiBlankSupport.hasStructuredAnswers(question))
            question.blankAnswers.all { group -> group.any(String::isNotBlank) }
        else question.answer.any(String::isNotBlank)
        complete && AnswerEvaluator.evaluate(question, emptyList(), skipAutoScoreWhenReferenceMissing = true).autoScored
    }
    else -> AnswerEvaluator.evaluate(question, emptyList(), skipAutoScoreWhenReferenceMissing = true).autoScored
}

public fun selectStudyQuestions(
    sources: List<StudyQuestionRef>,
    config: StudySelectionConfig,
    slashedKeys: Set<String> = emptySet(),
    practicedKeys: Set<String> = emptySet(),
    random: Random = Random.Default
): StudySelection {
    val pool = sources.distinctBy(::studyQuestionKey).filter {
        it.question.type in config.allowedTypes && studyQuestionKey(it) !in slashedKeys &&
            (!config.exam || isReliableExamQuestion(it.question))
    }
    if (pool.isEmpty() || config.count <= 0) return StudySelection(emptyList(), pool.size, 0, 0)
    val typeCounts = config.typeCounts
    if (config.exam && typeCounts != null) {
        val picked = QuestionType.values().flatMap { type ->
            pool.filter { it.question.type == type }.shuffled(random).take((typeCounts[type] ?: 0).coerceAtLeast(0))
        }.shuffled(random)
        return StudySelection(picked, pool.size, 0, 0)
    }
    if (config.randomize) {
        val ordered = if (config.preferUnseen) {
            val (unseen, seen) = pool.partition { studyQuestionKey(it) !in practicedKeys }
            unseen.shuffled(random) + seen.shuffled(random)
        } else pool.shuffled(random)
        return StudySelection(ordered.take(config.count), pool.size, 0, 0)
    }
    val start = config.startIndex.coerceIn(0, pool.lastIndex)
    val picked = pool.drop(start).take(config.count)
    val next = (start + picked.size).let { if (it >= pool.size) 0 else it }
    return StudySelection(picked, pool.size, start, next)
}

public fun studyTypeLabel(type: QuestionType): String = when (type) {
    QuestionType.SINGLE -> "单选"
    QuestionType.MULTIPLE -> "多选"
    QuestionType.JUDGE -> "判断"
    QuestionType.CLOZE -> "完形填空"
    QuestionType.BLANK -> "填空"
    QuestionType.SHORT -> "简答"
}

public val defaultStudyTypeScores: Map<QuestionType, Double> = mapOf(
    QuestionType.SINGLE to 1.0, QuestionType.MULTIPLE to 2.0, QuestionType.JUDGE to 1.0,
    QuestionType.CLOZE to 1.0, QuestionType.BLANK to 2.0, QuestionType.SHORT to 5.0
)
