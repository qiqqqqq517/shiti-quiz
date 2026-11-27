package com.shiti.quiz.importer.parser

import com.shiti.quiz.core.study.AnswerTokenParser

import java.text.Normalizer
import com.shiti.quiz.importer.model.ImportWarning
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.WarningLevel
import com.shiti.quiz.importer.score.ImportStrategyScorer
import com.shiti.quiz.importer.validate.ImportValidator

data class MergeResult(
    val questions: List<Question>,
    val warnings: List<ImportWarning>,
    val name: String = "按题号合并"
)

object DualFileMerger {
    fun mergeAuto(
        questions: List<Question>,
        answers: List<ParsedAnswerEntry>,
        allowUnnumberedQuestionFallback: Boolean = false
    ): MergeResult {
        val numberCandidates = listOf(
            mergeByNumber(questions, answers),
            mergeByTypeAndNumber(questions, answers),
            mergeByChapterAndNumber(questions, answers)
        )
        val canMatchBySequence = (allowUnnumberedQuestionFallback || questions.all { it.number.isBlank() } ||
            answers.all { it.number.isBlank() }) &&
            !hasQuestionAnswerNumberOverlap(questions, answers) && !hasExplicitNumberScope(questions, answers)
        val candidates = if (canMatchBySequence) {
            numberCandidates + mergeBySequence(questions, answers)
        } else {
            numberCandidates
        }
        return candidates.maxByOrNull { candidate ->
            val validation = ImportValidator.validate(candidate.questions)
            ImportStrategyScorer.score(candidate.questions, validation + candidate.warnings)
        } ?: mergeByNumber(questions, answers)
    }

    private fun hasQuestionAnswerNumberOverlap(
        questions: List<Question>,
        answers: List<ParsedAnswerEntry>
    ): Boolean {
        val questionNumbers = questions
            .map { normalizeMergeNumber(it.number) }
            .filter { it.isNotEmpty() }
            .toSet()
        return answers.any { normalizeMergeNumber(it.number) in questionNumbers }
    }

    private fun hasExplicitNumberScope(questions: List<Question>, answers: List<ParsedAnswerEntry>): Boolean {
        return questions.any { hasCompoundNumber(it.number) } || answers.any { hasCompoundNumber(it.number) } ||
            (questions.any { ChapterScopeParser.hasChapter(it.category) } && answers.any { ChapterScopeParser.hasChapter(it.category) })
    }

    private fun normalizedMergeNumber(raw: String): String = Normalizer.normalize(raw.trim(), Normalizer.Form.NFKC)

    private fun hasCompoundNumber(raw: String): Boolean = normalizedMergeNumber(raw).any { !it.isDigit() }

    private fun normalizeMergeNumber(raw: String): String {
        val value = normalizedMergeNumber(raw)
        return if (value.isNotEmpty() && value.all { it in '0'..'9' }) value.trimStart('0').ifEmpty { "0" } else value
    }

    private fun compatibleChapters(question: Question, answer: ParsedAnswerEntry): Boolean {
        val questionChapter = ChapterScopeParser.normalizeChapter(question.category)
        val answerChapter = ChapterScopeParser.normalizeChapter(answer.category)
        return questionChapter.isEmpty() || answerChapter.isEmpty() || questionChapter == answerChapter
    }

    private fun <K> uniqueAnswerLookup(
        questions: List<Question>,
        answers: List<ParsedAnswerEntry>,
        questionKey: (Question) -> K,
        answerKey: (ParsedAnswerEntry) -> K
    ): (Question) -> ParsedAnswerEntry? {
        val questionCounts = questions.groupingBy(questionKey).eachCount()
        val answerGroups = answers.groupBy(answerKey)
        return { question ->
            val key = questionKey(question)
            if (question.number.isBlank() || questionCounts[key] != 1) null
            else answerGroups[key]?.singleOrNull { compatibleChapters(question, it) }
        }
    }

    fun mergeByNumber(
        questions: List<Question>,
        answers: List<ParsedAnswerEntry>
    ): MergeResult {
        val lookup = uniqueAnswerLookup(questions, answers, { normalizeMergeNumber(it.number) }, { normalizeMergeNumber(it.number) })
        val used = mutableSetOf<ParsedAnswerEntry>()
        val warnings = mutableListOf<ImportWarning>()

        val mergedQuestions = questions.map { question ->
            val matched = lookup(question)
            if (matched == null) {
                warnings += ImportWarning(WarningLevel.WARNING, question.number, "未匹配到对应答案")
                question
            } else {
                used += matched
                applyAnswer(question, matched, warnings)
            }
        }

        answers.filterNot { it in used }.forEach { entry ->
            warnings += ImportWarning(WarningLevel.WARNING, entry.number, "答案文件中存在未匹配题号")
        }

        return MergeResult(mergedQuestions, warnings, "按全局题号合并")
    }

    fun mergeByTypeAndNumber(
        questions: List<Question>,
        answers: List<ParsedAnswerEntry>
    ): MergeResult {
        val typedAnswers = answers.filter { it.type != null }
        if (typedAnswers.isEmpty()) return mergeByNumber(questions, answers).copy(name = "按题型分组题号合并")

        val lookup = uniqueAnswerLookup(
            questions,
            typedAnswers,
            { it.type to normalizeMergeNumber(it.number) },
            { it.type to normalizeMergeNumber(it.number) }
        )
        val used = mutableSetOf<ParsedAnswerEntry>()
        val warnings = mutableListOf<ImportWarning>()

        val mergedQuestions = questions.map { question ->
            val matched = lookup(question)
            if (matched == null) {
                warnings += ImportWarning(WarningLevel.WARNING, question.number, "未在对应题型分组中匹配到答案")
                question
            } else {
                used += matched
                applyAnswer(question, matched, warnings)
            }
        }

        typedAnswers.filterNot { it in used }.forEach { entry ->
            warnings += ImportWarning(WarningLevel.WARNING, entry.number, "分组答案中存在未匹配题号")
        }
        return MergeResult(mergedQuestions, warnings, "按题型分组题号合并")
    }


    fun mergeByChapterAndNumber(
        questions: List<Question>,
        answers: List<ParsedAnswerEntry>
    ): MergeResult {
        val answerGroups = answers
            .filter { it.category.isNotBlank() }
            .groupByPreservingOrder { ChapterScopeParser.normalizeChapter(it.category) }
            .filterKeys { it.isNotBlank() }
        if (answerGroups.isEmpty()) {
            return mergeByNumber(questions, answers).copy(name = "按章节顺序题号合并")
        }

        val namedQuestionGroups = questions.groupBy { ChapterScopeParser.normalizeChapter(it.category) }
        val groupPairs = if (namedQuestionGroups.keys.any { it.isNotBlank() }) {
            namedQuestionGroups.map { (chapter, questionGroup) -> questionGroup to answerGroups[chapter].orEmpty() }
        } else {
            val questionGroups = splitQuestionsByNumberRestart(questions)
            if (questionGroups.size < 2 || answerGroups.size < 2) {
                return mergeByNumber(questions, answers).copy(name = "按章节顺序题号合并")
            }
            val orderedAnswers = answerGroups.values.toList()
            questionGroups.mapIndexed { index, questionGroup -> questionGroup to orderedAnswers.getOrNull(index).orEmpty() }
        }

        val matchedAnswers = mutableMapOf<Question, ParsedAnswerEntry>()
        groupPairs.forEach { (questionGroup, answerGroup) ->
            val typedLookup = uniqueAnswerLookup(
                questionGroup,
                answerGroup.filter { it.type != null },
                { it.type to normalizeMergeNumber(it.number) },
                { it.type to normalizeMergeNumber(it.number) }
            )
            val lookup = uniqueAnswerLookup(
                questionGroup,
                answerGroup,
                { normalizeMergeNumber(it.number) },
                { normalizeMergeNumber(it.number) }
            )
            questionGroup.forEach { question ->
                (typedLookup(question) ?: lookup(question))?.let { matchedAnswers[question] = it }
            }
        }

        val used = mutableSetOf<ParsedAnswerEntry>()
        val warnings = mutableListOf<ImportWarning>()
        var matchedCount = 0
        val mergedQuestions = questions.map { question ->
            val matched = matchedAnswers[question]
            if (matched == null) {
                warnings += ImportWarning(WarningLevel.WARNING, question.number, "未在对应章节中匹配到答案")
                question
            } else {
                matchedCount += 1
                used += matched
                applyAnswer(question, matched, warnings)
            }
        }
        answers.filterNot { it in used }.filter { it.category.isNotBlank() }.forEach { entry ->
            warnings += ImportWarning(WarningLevel.WARNING, entry.number, "章节答案中存在未匹配题号")
        }
        if (matchedCount < 5) {
            warnings += ImportWarning(WarningLevel.WARNING, null, "章节答案匹配数量不足，建议改用标准答案表或检查章节标题")
        }
        return MergeResult(mergedQuestions, warnings, "按章节顺序题号合并")
    }

    private fun splitQuestionsByNumberRestart(questions: List<Question>): List<List<Question>> {
        if (questions.isEmpty()) return emptyList()
        val groups = mutableListOf<MutableList<Question>>()
        var current = mutableListOf<Question>()
        questions.forEach { question ->
            val number = question.number.trim().toIntOrNull()
            if (current.isNotEmpty() && number == 1) {
                groups += current
                current = mutableListOf()
            }
            current += question
        }
        if (current.isNotEmpty()) groups += current
        return groups
    }

    private fun <T, K> Iterable<T>.groupByPreservingOrder(keySelector: (T) -> K): LinkedHashMap<K, List<T>> {
        val result = linkedMapOf<K, MutableList<T>>()
        for (item in this) {
            val key = keySelector(item)
            result.getOrPut(key) { mutableListOf() }.add(item)
        }
        return LinkedHashMap<K, List<T>>().apply {
            result.forEach { (key, value) -> put(key, value) }
        }
    }

    fun mergeBySequence(
        questions: List<Question>,
        answers: List<ParsedAnswerEntry>
    ): MergeResult {
        val warnings = mutableListOf<ImportWarning>()
        val mergedQuestions = questions.mapIndexed { index, question ->
            val matched = answers.getOrNull(index)
            if (matched == null) {
                warnings += ImportWarning(WarningLevel.WARNING, question.number, "按顺序未匹配到答案")
                question
            } else {
                applyAnswer(question, matched, warnings)
            }
        }
        if (answers.size > questions.size) {
            warnings += ImportWarning(WarningLevel.WARNING, null, "答案数量多于题目数量，已忽略多余答案")
        }
        return MergeResult(mergedQuestions, warnings, "按顺序合并")
    }

    private fun applyAnswer(
        question: Question,
        entry: ParsedAnswerEntry,
        warnings: MutableList<ImportWarning>
    ): Question {
        if (question.type == QuestionType.BLANK) {
            val blankCount = question.blankAnswers.size.takeIf { it > 1 }
                ?: MultiBlankSupport.countExplicitBlanks(question.question).takeIf { it > 1 }
            if (blankCount != null && question.answer.isEmpty()) {
                val rawAnswer = entry.answer.joinToString("；")
                val parts = MultiBlankSupport.splitReliableParts(rawAnswer, blankCount)
                if (parts != null) {
                    val groups = parts.map { listOf(it) }
                    return MultiBlankSupport.withBlankAnswers(question, groups).copy(
                        analysis = if (question.analysis.isNotBlank()) question.analysis else entry.analysis
                    )
                }
                warnings += ImportWarning(
                    WarningLevel.WARNING,
                    question.number,
                    "检测到${blankCount}个题空，答案数量无法对应，请人工核对"
                )
            }
        }

        val mergedAnswer = if (question.answer.isNotEmpty()) question.answer else normalizeAnswerForQuestion(question, entry.answer)
        val mergedType = normalizeTypeAfterMerge(question, mergedAnswer)
        if (mergedType != question.type) {
            warnings += ImportWarning(WarningLevel.WARNING, question.number, "题型根据多答案由单选修正为多选")
        }
        return question.copy(
            type = mergedType,
            answer = mergedAnswer,
            analysis = if (question.analysis.isNotBlank()) question.analysis else entry.analysis
        )
    }

    private fun normalizeTypeAfterMerge(question: Question, answer: List<String>): QuestionType {
        return if (question.type == QuestionType.SINGLE && answer.size > 1) QuestionType.MULTIPLE else question.type
    }

    private fun normalizeAnswerForQuestion(question: Question, answer: List<String>): List<String> {
        if (answer.isEmpty()) return emptyList()
        if (question.type == QuestionType.JUDGE) {
            return AnswerTokenParser.parseJudgeAnswer(answer.joinToString(",")).ifEmpty { answer }
        }
        if (question.type == QuestionType.ORDERING) {
            val optionKeys = question.options.map { it.key.uppercase() }
            val normalized = AnswerTokenParser.parseOrderedSequence(answer.joinToString(","), optionKeys)
            if (normalized.isNotEmpty()) return normalized
        }
        if (question.type in setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE, QuestionType.WORD_BANK, QuestionType.MATCHING)) {
            val optionKeys = question.options.map { it.key.uppercase() }
            val normalized = AnswerTokenParser.parseObjectiveAnswers(answer.joinToString(","), optionKeys)
            if (normalized.isNotEmpty()) return normalized
        }
        return answer
    }
}
