package com.shiti.quiz.compose.study

import com.shiti.quiz.core.study.PracticeBatchLimits
import com.shiti.quiz.core.study.AnswerEvaluator
import com.shiti.quiz.core.study.StudyAnswerResult
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.core.study.StudyRecord
import com.shiti.quiz.importer.model.ClozeSupport
import com.shiti.quiz.importer.model.MatchingSupport
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.OrderingSupport
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.ReadingSupport
import com.shiti.quiz.importer.model.WordBankSupport
import java.util.UUID

public fun evaluateStudyAnswer(ref: StudyQuestionRef, answers: List<String>): StudyAnswerResult {
    val evaluation = AnswerEvaluator.evaluate(ref.question, answers, skipAutoScoreWhenReferenceMissing = true)
    return StudyAnswerResult(
        question = ref.question, userAnswer = evaluation.normalizedAnswer,
        userBlankAnswers = if (MultiBlankSupport.hasStructuredAnswers(ref.question)) evaluation.normalizedAnswer else emptyList(),
        correct = evaluation.correct, answerText = evaluation.answerText, autoScored = evaluation.autoScored,
        sourceBankId = ref.bankId, sourceBankName = ref.bankName
    )
}

/** 自动跳题只由一次新的成功提交产生，回看已有结果不能重新创建请求。 */
internal data class StudyAutoAdvanceRequest(val sessionId: String, val index: Int) {
    fun isApplicableTo(session: StudySession?): Boolean {
        if (session == null || session.id != sessionId || session.index != index ||
            session.mode != StudyMode.INSTANT || session.locked || (!session.random && index >= session.refs.lastIndex)) return false
        val result = session.results[index]
        return result?.correct == true && result.autoScored
    }

    companion object {
        fun afterSubmission(
            previous: StudySession,
            submitted: StudySession,
            index: Int,
            enabled: Boolean
        ): StudyAutoAdvanceRequest? {
            if (!enabled || previous.id != submitted.id || previous.index != index || index in previous.results) return null
            return StudyAutoAdvanceRequest(submitted.id, index).takeIf { it.isApplicableTo(submitted) }
        }
    }
}

/** 会话只持有当前作答状态，持久化通过显式回调完成；索引不会混淆跨题库的同名题目。 */
public data class StudySession private constructor(
    val id: String,
    val refs: List<StudyQuestionRef>,
    val mode: StudyMode,
    val scopeLabel: String,
    val scopeType: String,
    val source: String,
    val index: Int,
    val answers: Map<Int, List<String>>,
    val results: Map<Int, StudyAnswerResult>,
    val batchSize: Int,
    val batchStart: Int,
    val startedAt: Long,
    val startedNanos: Long,
    val durationSeconds: Int,
    val typeScores: Map<QuestionType, Double>,
    val questionScores: List<Double>,
    val pendingRecord: StudyRecord?,
    val finished: Boolean,
    val random: Boolean = false,
    val unlimitedRandom: Boolean = false
) {
    /** A data-class snapshot never consumes a random queue; the Compose owner appends refs. */
    fun extend(): StudySession = this

    public fun appendRandomRefs(additional: List<StudyQuestionRef>): StudySession {
        if (!unlimitedRandom || locked || additional.isEmpty()) return this
        val appended = additional.toList()
        return copy(
            refs = refs + appended,
            questionScores = questionScores + appended.map { ref ->
                typeScores[ref.question.type] ?: defaultStudyTypeScores.getValue(ref.question.type)
            }
        )
    }

    val locked: Boolean get() = pendingRecord != null || finished
    val current: StudyQuestionRef get() = refs[index]
    val currentBatchIndexes: List<Int> get() =
        (batchStart..(batchStart + batchSize - 1).coerceAtMost(refs.lastIndex)).toList()
    val batchSubmitted: Boolean get() = currentBatchIndexes.all { it in results }
    val answeredCount: Int get() = refs.indices.count { isAnswered(it) }

    fun answerAt(index: Int): List<String> = answers[index].orEmpty()

    fun isAnswered(index: Int): Boolean {
        val question = refs.getOrNull(index)?.question ?: return false
        return when (question.type) {
            QuestionType.CLOZE -> ClozeSupport.allAnswered(question, answerAt(index))
            QuestionType.WORD_BANK -> WordBankSupport.allAnswered(question, answerAt(index))
            QuestionType.MATCHING -> MatchingSupport.allAnswered(question, answerAt(index))
            QuestionType.READING -> ReadingSupport.allAnswered(question, answerAt(index))
            QuestionType.ORDERING -> OrderingSupport.allAnswered(question, answerAt(index))
            else -> MultiBlankSupport.isUserAnswerComplete(question, answerAt(index))
        }
    }

    /** 文字输入和多选仍可继续作答；只有一次选择即可确认的题型自动切换。 */
    fun shouldAdvanceOnAnswer(enabled: Boolean): Boolean {
        if (!enabled || locked || mode !in setOf(StudyMode.EXAM, StudyMode.BATCH) ||
            current.question.type !in setOf(QuestionType.SINGLE, QuestionType.JUDGE) || !isAnswered(index)) return false
        val last = if (mode == StudyMode.BATCH) currentBatchIndexes.last() else refs.lastIndex
        return index < last
    }

    fun remainingSeconds(nowNanos: Long = System.nanoTime()): Int {
        val elapsed = (nowNanos - startedNanos).coerceAtLeast(0L) / 1_000_000L
        return ((durationSeconds * 1_000L - elapsed).coerceAtLeast(0L) + 999L).div(1_000L).toInt()
    }

    fun withAnswer(index: Int, answer: List<String>, nowNanos: Long = System.nanoTime()): StudySession {
        if (locked || index !in refs.indices || mode == StudyMode.RECITE ||
            (mode == StudyMode.EXAM && remainingSeconds(nowNanos) <= 0) ||
            (mode != StudyMode.EXAM && index in results)) return this
        return copy(answers = answers + (index to answer.toList()))
    }

    fun jump(target: Int): StudySession {
        val range = if (mode == StudyMode.BATCH && !finished) currentBatchIndexes else refs.indices.toList()
        return copy(index = target.coerceIn(range.first(), range.last()))
    }

    fun feedbackAt(index: Int): StudyAnswerResult? {
        if (mode == StudyMode.EXAM && !finished) return null
        return if (mode == StudyMode.RECITE) evaluateStudyAnswer(refs[index], emptyList()).copy(autoScored = false)
        else results[index]
    }

    fun submitAt(
        target: Int,
        submit: (StudyQuestionRef, List<String>) -> StudyAnswerResult = ::evaluateStudyAnswer
    ): StudySession {
        if (locked || mode == StudyMode.EXAM || mode == StudyMode.RECITE || target !in refs.indices || target in results) return this
        return copy(results = results + (target to submit(refs[target], answerAt(target))))
    }

    fun submitCurrent(submit: (StudyQuestionRef, List<String>) -> StudyAnswerResult = ::evaluateStudyAnswer): StudySession =
        if (mode == StudyMode.BATCH) this else submitAt(index, submit)

    fun submitBatch(submit: (StudyQuestionRef, List<String>) -> StudyAnswerResult = ::evaluateStudyAnswer): StudySession =
        if (mode != StudyMode.BATCH || locked) this
        else currentBatchIndexes.fold(this) { session, target -> session.submitAt(target, submit) }

    fun nextBatch(): StudySession = if (mode != StudyMode.BATCH || !batchSubmitted || locked || currentBatchIndexes.last() == refs.lastIndex) this
    else copy(batchStart = currentBatchIndexes.last() + 1, index = currentBatchIndexes.last() + 1)

    fun replaceQuestion(bankId: String, question: Question): StudySession = copy(refs = refs.map { ref ->
        if (ref.bankId == bankId && ref.question.id == question.id) ref.copy(question = question) else ref
    })

    fun prepareFinish(
        autoSubmitted: Boolean = false,
        atMillis: Long = System.currentTimeMillis(),
        atNanos: Long = System.nanoTime(),
        submit: (StudyQuestionRef, List<String>) -> StudyAnswerResult = ::evaluateStudyAnswer
    ): StudySession {
        if (locked) return this
        val finalResults = when (mode) {
            StudyMode.EXAM -> refs.indices.associateWith { target ->
                val ref = refs[target]
                val userAnswer = answerAt(target)
                val evaluation = AnswerEvaluator.evaluate(ref.question, userAnswer, skipAutoScoreWhenReferenceMissing = true)
                val result = evaluateStudyAnswer(ref, userAnswer)
                val max = questionScores[target]
                val earned = if (!evaluation.autoScored) null else max * evaluation.scoreFraction
                result.copy(maxScore = if (result.autoScored) max else null, earnedScore = earned)
            }
            StudyMode.RECITE -> refs.indices.associateWith { evaluateStudyAnswer(refs[it], emptyList()).copy(autoScored = false) }
            else -> refs.indices.fold(results) { collected, target ->
                if (target in collected) collected else collected + (target to submit(refs[target], answerAt(target)))
            }
        }
        val elapsedSeconds = ((atNanos - startedNanos).coerceAtLeast(0L) / 1_000_000_000L)
            .coerceAtMost(if (mode == StudyMode.EXAM) durationSeconds.toLong() else Int.MAX_VALUE.toLong()).toInt()
        val records = refs.indices.map { finalResults.getValue(it) }
        val uniqueBanks = refs.map { it.bankId }.distinct()
        val record = StudyRecord(
            id = id, bankId = if (scopeType == "GROUP") null else uniqueBanks.singleOrNull(), bankName = scopeLabel,
            source = if (mode == StudyMode.EXAM) "考试" else if (mode == StudyMode.RECITE) "背题" else source,
            title = "$scopeLabel · ${mode.label}", total = refs.size,
            correct = records.count { it.autoScored && it.correct }, timestamp = atMillis,
            durationSeconds = elapsedSeconds, autoSubmitted = mode == StudyMode.EXAM && (autoSubmitted || remainingSeconds(atNanos) <= 0),
            startedAt = startedAt, earnedScore = if (mode == StudyMode.EXAM) records.sumOf { it.earnedScore ?: 0.0 } else null,
            totalScore = if (mode == StudyMode.EXAM) records.sumOf { it.maxScore ?: 0.0 } else null,
            questionResults = records, scopeType = scopeType, scopeName = scopeLabel
        )
        return copy(results = finalResults, pendingRecord = record)
    }

    fun settle(persist: (StudyRecord) -> Boolean): StudySession {
        if (finished) return this
        val record = pendingRecord ?: return this
        return if (persist(record)) copy(finished = true) else this
    }

    /** 仅结算当前已提交的题目，供做题中途退出保存记录且不将未做题判错。 */
    fun buildPartialPracticeRecord(
        atMillis: Long = System.currentTimeMillis(),
        atNanos: Long = System.nanoTime()
    ): StudyRecord? {
        if (mode == StudyMode.EXAM || mode == StudyMode.RECITE || results.isEmpty()) return null
        val orderedResults = refs.indices.mapNotNull { results[it] }
        if (orderedResults.isEmpty()) return null
        val elapsedSeconds = ((atNanos - startedNanos).coerceAtLeast(0L) / 1_000_000_000L)
            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val uniqueBanks = refs.map { it.bankId }.distinct()
        return StudyRecord(
            id = "${id}_partial_${atMillis}",
            bankId = if (scopeType == "GROUP") null else uniqueBanks.singleOrNull(),
            bankName = scopeLabel,
            source = source,
            title = "$scopeLabel · ${mode.label}",
            total = orderedResults.size,
            correct = orderedResults.count { it.autoScored && it.correct },
            timestamp = atMillis,
            durationSeconds = elapsedSeconds,
            autoSubmitted = false,
            startedAt = startedAt,
            earnedScore = null,
            totalScore = null,
            questionResults = orderedResults,
            scopeType = scopeType,
            scopeName = scopeLabel
        )
    }

    companion object {
        fun createUnlimitedRandom(
            initialRefs: List<StudyQuestionRef>,
            mode: StudyMode,
            scopeLabel: String,
            batchSize: Int,
            typeScores: Map<QuestionType, Double> = defaultStudyTypeScores
        ): StudySession {
            require(initialRefs.isNotEmpty()) { "没有可用于本次学习的题目。" }
            require(mode != StudyMode.EXAM) { "无限随机练习不支持考试模式。" }
            require(batchSize > 0) { "每组题数必须大于 0。" }
            return create(initialRefs.toList(), mode, scopeLabel, batchSize = batchSize, typeScores = typeScores)
                .copy(random = true, unlimitedRandom = true, batchSize = PracticeBatchLimits.normalize(batchSize))
        }

        fun create(
            refs: List<StudyQuestionRef>, mode: StudyMode, scopeLabel: String = refs.firstOrNull()?.bankName.orEmpty(),
            batchSize: Int = 10, durationMinutes: Int = 30,
            typeScores: Map<QuestionType, Double> = defaultStudyTypeScores,
            equalTotalScore: Double? = null, startedAt: Long = System.currentTimeMillis(), nowNanos: Long = System.nanoTime(),
            scopeType: String? = null, source: String = "练习"
        ): StudySession {
            require(refs.isNotEmpty()) { "没有可用于本次学习的题目。" }
            require(mode != StudyMode.EXAM || refs.all { isReliableExamQuestion(it.question) }) { "考试包含无法可靠自动评分的题目。" }
            require(typeScores.values.all { it.isFinite() && it >= 0.0 }) { "分值必须是有限非负数。" }
            require(equalTotalScore == null || equalTotalScore.isFinite() && equalTotalScore >= 0.0)
            val stableRefs = refs.toList()
            val stableTypeScores = typeScores.toMap()
            val scores = stableRefs.map { ref ->
                equalTotalScore?.div(stableRefs.size) ?: (stableTypeScores[ref.question.type] ?: defaultStudyTypeScores.getValue(ref.question.type))
            }
            return StudySession(
                id = "${if (mode == StudyMode.EXAM) "exam" else "practice"}_${UUID.randomUUID()}", refs = stableRefs,
                mode = mode, scopeLabel = scopeLabel,
                scopeType = scopeType ?: if (stableRefs.map { it.bankId }.distinct().size == 1) "BANK" else "GROUP",
                source = source.ifBlank { "练习" },
                index = 0, answers = emptyMap(), results = emptyMap(),
                batchSize = PracticeBatchLimits.normalize(batchSize).coerceAtMost(stableRefs.size), batchStart = 0,
                startedAt = startedAt, startedNanos = nowNanos, durationSeconds = durationMinutes.coerceIn(1, 999) * 60,
                typeScores = stableTypeScores, questionScores = scores, pendingRecord = null, finished = false
            )
        }
    }
}
