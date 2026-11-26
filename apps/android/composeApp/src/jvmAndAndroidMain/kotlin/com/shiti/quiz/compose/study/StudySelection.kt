package com.shiti.quiz.compose.study

import com.shiti.quiz.core.study.AnswerEvaluator
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.importer.model.ClozeSupport
import com.shiti.quiz.importer.model.MatchingSupport
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.OrderingSupport
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.QuestionTypeSupport
import com.shiti.quiz.importer.model.ReadingSupport
import com.shiti.quiz.importer.model.WordBankSupport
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
    QuestionType.WORD_BANK -> WordBankSupport.hasCompleteReference(question)
    QuestionType.MATCHING -> MatchingSupport.hasCompleteReference(question)
    QuestionType.READING -> ReadingSupport.hasCompleteAutoReference(question)
    QuestionType.ORDERING -> OrderingSupport.hasCompleteReference(question)
    QuestionType.BLANK -> {
        val complete = if (MultiBlankSupport.hasStructuredAnswers(question))
            question.blankAnswers.all { group -> group.any(String::isNotBlank) }
        else question.answer.any(String::isNotBlank)
        complete && AnswerEvaluator.evaluate(question, emptyList(), skipAutoScoreWhenReferenceMissing = true).autoScored
    }
    QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE, QuestionType.JUDGE ->
        AnswerEvaluator.evaluate(question, emptyList(), skipAutoScoreWhenReferenceMissing = true).autoScored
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

/** 计算当前顺序会话应保存的题库游标；回看已答题不会倒退，未全做完不会跳到整轮末尾。 */
internal fun resolveSequentialProgressIndex(
    session: StudySession,
    startIndex: Int,
    fullNextIndex: Int,
    completing: Boolean = false
): Int {
    if (session.refs.isEmpty()) return startIndex.coerceAtLeast(0)
    if (session.mode == StudyMode.RECITE) {
        return if (completing && session.index >= session.refs.lastIndex) fullNextIndex.coerceAtLeast(0)
        else (startIndex + session.index.coerceIn(0, session.refs.lastIndex)).coerceAtLeast(0)
    }
    val allSubmitted = session.refs.indices.all { it in session.results }
    if (completing || allSubmitted) return fullNextIndex.coerceAtLeast(0)
    if (session.mode == StudyMode.BATCH) {
        val firstUnsubmitted = session.refs.indices.firstOrNull { it !in session.results } ?: session.refs.size
        return if (firstUnsubmitted >= session.refs.size) fullNextIndex.coerceAtLeast(0)
        else (startIndex + firstUnsubmitted).coerceAtLeast(0)
    }
    val currentTarget = if (session.index in session.results) (session.index + 1).coerceAtMost(session.refs.size) else session.index
    val highestSubmittedNext = (session.refs.indices.lastOrNull { it in session.results }?.plus(1)) ?: 0
    val target = maxOf(currentTarget, highestSubmittedNext).coerceAtMost(session.refs.lastIndex)
    return (startIndex + target).coerceAtLeast(0)
}

public fun studyTypeLabel(type: QuestionType): String = when (type) {
    QuestionType.CLOZE -> "完形填空"
    QuestionType.WORD_BANK -> "选词填空"
    QuestionType.READING -> "阅读理解"
    QuestionType.MATCHING -> "匹配题"
    QuestionType.ORDERING -> "排序题"
    else -> QuestionTypeSupport.compactLabel(type)
}

public val defaultStudyTypeScores: Map<QuestionType, Double> =
    QuestionType.entries.associateWith(QuestionTypeSupport::defaultExamScore)
