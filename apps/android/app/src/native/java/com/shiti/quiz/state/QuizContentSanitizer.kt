package com.shiti.quiz.state

import com.shiti.quiz.importer.model.*
import com.shiti.quiz.core.study.WrongBookReview
import java.text.Normalizer
import java.util.Locale
import java.util.UUID

/** Pure integrity rules shared by catalog loading, backup validation and study snapshots. */
internal object QuizContentSanitizer {
    private const val SEQUENTIAL_FILTER_KEY_PREFIX = "FILTER:"
    data class QuestionIdRepair(
        val original: Question,
        val repaired: Question
    )

    data class BankQuestionIdRepair(
        val bank: QuizBank,
        val repairs: List<QuestionIdRepair>,
        val affectedLegacyIds: Set<String>,
        val idChanged: Boolean
    )

    fun sanitizeBank(bank: QuizBank): QuizBank {
        return sanitizeBankWithQuestionIdRepair(bank).bank
    }

    fun sanitizeBankWithoutQuestionIdRepair(bank: QuizBank): QuizBank {
        return bank.copy(
            name = bank.name.ifBlank { "未命名题库" },
            groupName = normalizeBankGroupName(bank.groupName),
            questions = bank.questions.map(::sanitizeQuestion)
        )
    }

    fun sanitizeBankWithQuestionIdRepair(bank: QuizBank): BankQuestionIdRepair {
        val cleanQuestions = bank.questions.map(::sanitizeQuestion)
        val idCounts = cleanQuestions.groupingBy { it.id }.eachCount()
        val affectedLegacyIds = idCounts
            .filter { (id, count) -> id.isBlank() || count > 1 }
            .keys
        val usedIds = mutableSetOf<String>()
        val repairs = bank.questions.zip(cleanQuestions).map { (originalQuestion, cleanQuestion) ->
            val repairedId = if (cleanQuestion.id.isNotBlank() && usedIds.add(cleanQuestion.id)) {
                cleanQuestion.id
            } else {
                generateUniqueQuestionId(usedIds)
            }
            val repairedQuestion = if (repairedId == cleanQuestion.id) cleanQuestion else cleanQuestion.copy(id = repairedId)
            QuestionIdRepair(
                original = originalQuestion,
                repaired = repairedQuestion
            )
        }
        val repairedBank = bank.copy(
            name = bank.name.ifBlank { "未命名题库" },
            groupName = normalizeBankGroupName(bank.groupName),
            questions = repairs.map { it.repaired }
        )
        return BankQuestionIdRepair(
            bank = repairedBank,
            repairs = repairs,
            affectedLegacyIds = affectedLegacyIds,
            idChanged = affectedLegacyIds.isNotEmpty()
        )
    }

    fun generateUniqueQuestionId(usedIds: MutableSet<String>): String {
        while (true) {
            val candidate = UUID.randomUUID().toString()
            if (usedIds.add(candidate)) return candidate
        }
    }

    fun questionMigrationFingerprint(question: Question): String {
        fun normalize(value: String): String {
            return Normalizer.normalize(value, Normalizer.Form.NFKC)
                .replace(Regex("""\s+"""), " ")
                .trim()
                .lowercase(Locale.ROOT)
        }
        return listOf(
            normalize(question.number),
            question.type.name,
            normalize(question.question),
            question.options.joinToString("|") { option -> "${normalize(option.key)}:${normalize(option.text)}" },
            question.answer.joinToString("|") { normalize(it) },
            question.blankAnswers.joinToString("||") { answers -> answers.joinToString("|") { normalize(it) } },
            question.subQuestions.joinToString("||") { sub ->
                listOf(normalize(sub.number), sub.type.name, normalize(sub.question), sub.answer.joinToString("|") { normalize(it) }).joinToString(":")
            },
            normalize(question.category),
            question.images.sortedBy { it.order }.joinToString("|") { image ->
                listOf(image.order.toString(), normalize(image.sourceName), image.width.orEmptyText(), image.height.orEmptyText())
                    .joinToString(":")
            }
        ).joinToString("#")
    }

    fun Int?.orEmptyText(): String = this?.toString().orEmpty()

    fun resolveRepairedQuestion(
        reference: Question,
        repair: BankQuestionIdRepair?
    ): Question? {
        if (repair == null) return null
        if (reference.id.isNotBlank() && reference.id !in repair.affectedLegacyIds) return null
        val sameLegacyId = repair.repairs.filter { item -> item.original.id == reference.id }
        val candidates = sameLegacyId.ifEmpty { repair.repairs }
        val fingerprint = questionMigrationFingerprint(reference)
        val exactMatches = candidates.filter { item -> questionMigrationFingerprint(item.original) == fingerprint }
        if (exactMatches.isNotEmpty()) return exactMatches.first().repaired

        val normalizedStem = Normalizer.normalize(reference.question, Normalizer.Form.NFKC).trim()
        if (normalizedStem.isNotBlank()) {
            val stemMatches = candidates.filter { item ->
                item.original.type == reference.type &&
                    Normalizer.normalize(item.original.question, Normalizer.Form.NFKC).trim() == normalizedStem
            }
            if (stemMatches.size == 1) return stemMatches.single().repaired
        }

        if (reference.number.isNotBlank()) {
            val numberMatches = candidates.filter { item ->
                item.original.type == reference.type && item.original.number.trim() == reference.number.trim()
            }
            if (numberMatches.size == 1) return numberMatches.single().repaired
        }

        if (reference.id.isNotBlank()) {
            repair.repairs.firstOrNull { item -> item.repaired.id == reference.id }?.let { return it.repaired }
            if (sameLegacyId.isNotEmpty()) return sameLegacyId.first().repaired
        }
        return null
    }

    fun resolveRepairedQuestionByLegacyId(
        legacyId: String,
        repair: BankQuestionIdRepair?
    ): Question? {
        if (repair == null || legacyId !in repair.affectedLegacyIds) return null
        return repair.repairs.firstOrNull { item -> item.original.id == legacyId }?.repaired
    }

    fun migrateWrongEntriesForQuestionIdRepair(
        entries: List<WrongQuestionEntry>,
        repairsByBankId: Map<String, BankQuestionIdRepair>
    ): List<WrongQuestionEntry> {
        return entries.map { entry ->
            val repair = repairsByBankId[entry.bankId] ?: return@map entry
            val repairedQuestion = resolveRepairedQuestion(entry.question, repair) ?: return@map entry
            entry.copy(
                bankName = repair.bank.name,
                question = repairedQuestion
            )
        }
    }

    fun migrateFavoriteEntriesForQuestionIdRepair(
        entries: List<FavoriteQuestionEntry>,
        repairsByBankId: Map<String, BankQuestionIdRepair>
    ): List<FavoriteQuestionEntry> {
        return entries.map { entry ->
            val repair = repairsByBankId[entry.bankId] ?: return@map entry
            val repairedQuestion = resolveRepairedQuestion(entry.question, repair) ?: return@map entry
            entry.copy(
                bankName = repair.bank.name,
                question = repairedQuestion
            )
        }
    }

    fun migrateStudyRecordsForQuestionIdRepair(
        records: List<StudyRecord>,
        repairsByBankId: Map<String, BankQuestionIdRepair>
    ): List<StudyRecord> {
        return records.map recordLoop@ { record ->
            val migratedResults = record.questionResults.map resultLoop@ { result ->
                val sourceBankId = result.sourceBankId ?: record.bankId
                val repair = sourceBankId?.let { repairsByBankId[it] } ?: return@resultLoop result
                val repairedQuestion = resolveRepairedQuestion(result.question, repair) ?: return@resultLoop result
                result.copy(
                    question = repairedQuestion,
                    sourceBankId = result.sourceBankId ?: repair.bank.id,
                    sourceBankName = result.sourceBankName?.takeIf { it.isNotBlank() } ?: repair.bank.name
                )
            }
            if (migratedResults == record.questionResults) record else record.copy(questionResults = migratedResults)
        }
    }

    fun migrateSlashedEntriesForQuestionIdRepair(
        entries: List<SlashedQuestionEntry>,
        repairsByBankId: Map<String, BankQuestionIdRepair>
    ): List<SlashedQuestionEntry> {
        return entries.map { entry ->
            val repair = repairsByBankId[entry.bankId] ?: return@map entry
            val candidates = repair.repairs.filter { item ->
                item.original.id in repair.affectedLegacyIds && questionKey(item.original) == entry.questionKey
            }
            val repairedQuestion = when {
                candidates.size == 1 -> candidates.single().repaired
                candidates.isNotEmpty() && candidates.first().repaired.id == entry.questionKey -> candidates.first().repaired
                else -> null
            } ?: return@map entry
            entry.copy(questionKey = repairedQuestion.id)
        }
    }

    fun sanitizeWrongEntry(entry: WrongQuestionEntry): WrongQuestionEntry {
        val normalizedStatus = WrongStatus.normalize(entry.status)
        val normalizedReviewRightCount = entry.reviewRightCount.coerceAtLeast(0)
        val normalizedStreakCorrectCount = entry.streakCorrectCount.coerceAtLeast(0)
        val sanitizedStatus = when {
            normalizedStatus == WrongStatus.MASTERED.label -> WrongStatus.MASTERED.label
            WrongBookReview.hasMastered(normalizedStreakCorrectCount) -> WrongStatus.MASTERED.label
            else -> normalizedStatus
        }
        return entry.copy(
            question = sanitizeQuestion(entry.question),
            wrongCount = entry.wrongCount.coerceAtLeast(0),
            rightCount = entry.rightCount.coerceAtLeast(0),
            reviewRightCount = if (sanitizedStatus == WrongStatus.MASTERED.label && normalizedReviewRightCount == 0 && normalizedStreakCorrectCount == 0) 2 else normalizedReviewRightCount,
            streakCorrectCount = if (sanitizedStatus == WrongStatus.MASTERED.label && normalizedReviewRightCount == 0 && normalizedStreakCorrectCount == 0) 2 else normalizedStreakCorrectCount,
            lastWrongAt = if (entry.lastWrongAt > 0L) entry.lastWrongAt else entry.timestamp,
            status = sanitizedStatus,
            lastReviewedAt = entry.lastReviewedAt?.takeIf { it > 0L },
            nextReviewAt = entry.nextReviewAt?.takeIf { it > 0L },
            reviewLevel = entry.reviewLevel.coerceIn(0, 5)
        )
    }

    fun sanitizeSlashedEntries(entries: List<SlashedQuestionEntry>, banks: List<QuizBank>): List<SlashedQuestionEntry> {
        val validKeysByBank = banks.associate { bank -> bank.id to bank.questions.map(::questionKey).toSet() }
        return entries
            .filter { entry -> entry.questionKey.isNotBlank() && validKeysByBank[entry.bankId]?.contains(entry.questionKey) == true }
            .distinctBy { it.bankId + "#" + it.questionKey }
    }

    fun sanitizeFavoriteEntry(entry: FavoriteQuestionEntry): FavoriteQuestionEntry {
        return entry.copy(
            question = sanitizeQuestion(entry.question),
            favoritedAt = entry.favoritedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
        )
    }

    fun sanitizeFavoriteEntries(entries: List<FavoriteQuestionEntry>): List<FavoriteQuestionEntry> {
        // An embedded favorite snapshot remains usable after its source bank was removed.
        return entries
            .filter { entry -> entry.bankId.isNotBlank() && entry.question.id.isNotBlank() }
            .map(::sanitizeFavoriteEntry)
            .distinctBy { it.bankId + "#" + it.question.id }
    }

    fun sanitizeSequentialProgress(progress: Map<String, Int>, banks: List<QuizBank>): Map<String, Int> {
        val bankById = banks.associateBy { it.id }
        val groups = banks.groupBy { normalizeBankGroupName(it.groupName) }
        return progress.mapNotNull { (rawKey, index) ->
            val decoded = decodeSequentialProgressKey(rawKey)
            val (rawScope, types) = decoded ?: (rawKey.takeIf(bankById::containsKey)?.let { it to null }
                ?: return@mapNotNull null)
            val (scope, scopeBanks) = if (rawScope.startsWith("GROUP:")) {
                val name = normalizeBankGroupName(rawScope.removePrefix("GROUP:"))
                "GROUP:$name" to groups[name].orEmpty()
            } else {
                val id = rawScope.removePrefix("BANK:")
                "BANK:$id" to listOfNotNull(bankById[id])
            }
            val count = scopeBanks.sumOf { bank -> bank.questions.count { types == null || it.type in types } }
            if (count == 0) return@mapNotNull null
            encodeSequentialProgressKey(scope, types) to index.coerceIn(0, count - 1)
        }.toMap()
    }

    fun questionKey(question: Question): String {
        return question.id.ifBlank {
            listOf(
                question.type.name,
                question.question.trim(),
                question.options.joinToString("|") { option -> "${option.key}:${option.text}" },
                question.answer.joinToString("|"),
                question.blankAnswers.joinToString("||") { it.joinToString("|") }
            ).joinToString("#").lowercase(Locale.ROOT)
        }
    }

    fun sanitizeQuestion(question: Question): Question {
        val blankSanitized = MultiBlankSupport.sanitizeQuestion(question)
        if (blankSanitized.type !in setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE, QuestionType.JUDGE)) return blankSanitized
        val cleanQuestion = stripEmbeddedAnswerBracket(blankSanitized.question, blankSanitized.answer)
        return if (cleanQuestion == blankSanitized.question) blankSanitized else blankSanitized.copy(question = cleanQuestion)
    }

    fun stripEmbeddedAnswerBracket(stem: String, answer: List<String>): String {
        if (stem.isBlank() || answer.isEmpty()) return stem
        val expected = answer.flatMap(::answerToObjectiveKeys).filter { it.isNotBlank() }.sorted()
        if (expected.isEmpty()) return stem

        val match = Regex(
            """(?:[（(]\s*(?:正确答案|参考答案|答案)\s*[:：]?\s*|(?:正确答案|参考答案|答案)\s*[:：]\s*[（(]\s*)([A-Ha-h]{1,8}|正确|错误|对|错|是|否|√|×|True|False)\s*[）)]\s*[。.!！?？]?\s*$""",
            RegexOption.IGNORE_CASE
        ).findAll(stem).toList().asReversed().firstOrNull { hit ->
            embeddedAnswerToKeys(hit.groupValues[1]) == expected
        } ?: return stem

        return stem.removeRange(match.range).trimEnd()
    }

    fun embeddedAnswerToKeys(raw: String): List<String> {
        return answerToObjectiveKeys(raw)
    }

    fun answerToObjectiveKeys(raw: String): List<String> {
        val value = raw.trim().uppercase()
        return when {
            value.matches(Regex("""^[A-H]{1,8}$""")) -> value.map { it.toString() }.distinct().sorted()
            value in listOf("正确", "对", "是", "√", "TRUE", "T") -> listOf("A")
            value in listOf("错误", "错", "否", "×", "X", "FALSE", "F") -> listOf("B")
            else -> emptyList()
        }
    }

    fun ensureUniqueStudyRecordIds(
        records: List<StudyRecord>,
        existingIds: List<String> = emptyList()
    ): List<StudyRecord> {
        val used = existingIds.toMutableSet()
        val reserved = records.mapTo(mutableSetOf()) { it.id }
        return records.map { record ->
            if (record.id.isNotBlank() && used.add(record.id)) {
                record
            } else {
                var id: String
                do {
                    id = "record_${UUID.randomUUID()}"
                } while (id in reserved || !used.add(id))
                record.copy(id = id)
            }
        }
    }

    fun encodeSequentialProgressKey(scope: String, types: Set<QuestionType>?): String {
        if (types == null) return scope
        return SEQUENTIAL_FILTER_KEY_PREFIX + types.map { it.name }.sorted().joinToString(",") + ":" + scope
    }

    fun decodeSequentialProgressKey(key: String): Pair<String, Set<QuestionType>?>? {
        if (!key.startsWith(SEQUENTIAL_FILTER_KEY_PREFIX)) return key to null
        val parts = key.removePrefix(SEQUENTIAL_FILTER_KEY_PREFIX).split(':', limit = 2)
        val scope = parts.getOrNull(1) ?: return null
        if (!scope.startsWith("BANK:") && !scope.startsWith("GROUP:")) return null
        val types = parts.first().split(',').map { name ->
            QuestionType.entries.firstOrNull { it.name == name } ?: return null
        }.toSet()
        return scope to types
    }

    fun normalizeBankGroupName(rawName: String?): String {
        return rawName?.trim()?.takeIf { it.isNotBlank() } ?: DEFAULT_BANK_GROUP_NAME
    }

}
