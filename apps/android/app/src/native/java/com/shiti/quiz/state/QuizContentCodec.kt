package com.shiti.quiz.state

import com.shiti.quiz.importer.model.*
import com.shiti.quiz.core.study.AnswerTokenParser
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

/** Legacy-compatible content payloads, independent of repository and session state. */
internal class QuizContentCodec(
    private val sanitizeQuestion: (Question) -> Question,
    private val normalizeBankGroupName: (String?) -> String
) {
    fun banksToJson(banks: List<QuizBank>, assetMapping: MutableMap<String, BackupAsset>? = null): String {
        val bankArray = JSONArray()
        banks.forEach { bank ->
            val bankJson = JSONObject()
            bankJson.put("id", bank.id)
            bankJson.put("name", bank.name)
            bankJson.put("groupName", normalizeBankGroupName(bank.groupName))
            bankJson.put("questions", questionsToJsonArray(bank.questions, assetMapping))
            bankArray.put(bankJson)
        }
        return bankArray.toString()
    }

    fun wrongBookToJson(entries: List<WrongQuestionEntry>, assetMapping: MutableMap<String, BackupAsset>? = null): String {
        val array = JSONArray()
        entries.forEach { entry ->
            val item = JSONObject()
            item.put("bankId", entry.bankId)
            item.put("bankName", entry.bankName)
            item.put("source", entry.source)
            item.put("timestamp", entry.timestamp)
            item.put("lastAnswer", JSONArray(entry.lastAnswer))
            item.put("wrongCount", entry.wrongCount)
            item.put("rightCount", entry.rightCount)
            item.put("reviewRightCount", entry.reviewRightCount)
            item.put("streakCorrectCount", entry.streakCorrectCount)
            item.put("lastWrongAt", entry.lastWrongAt)
            if (entry.lastCorrectAt != null) item.put("lastCorrectAt", entry.lastCorrectAt)
            if (entry.lastReviewedAt != null) item.put("lastReviewedAt", entry.lastReviewedAt)
            if (entry.nextReviewAt != null) item.put("nextReviewAt", entry.nextReviewAt)
            item.put("reviewLevel", entry.reviewLevel)
            item.put("status", entry.status)
            item.put("question", questionToJson(entry.question, assetMapping))
            array.put(item)
        }
        return array.toString()
    }

    fun slashedQuestionsToJson(entries: List<SlashedQuestionEntry>): String {
        val array = JSONArray()
        entries.forEach { entry ->
            val item = JSONObject()
            item.put("bankId", entry.bankId)
            item.put("questionKey", entry.questionKey)
            item.put("slashedAt", entry.slashedAt)
            array.put(item)
        }
        return array.toString()
    }

    fun favoriteQuestionsToJson(entries: List<FavoriteQuestionEntry>, assetMapping: MutableMap<String, BackupAsset>? = null): String {
        val array = JSONArray()
        entries.forEach { entry ->
            val item = JSONObject()
            item.put("bankId", entry.bankId)
            item.put("bankName", entry.bankName)
            item.put("favoritedAt", entry.favoritedAt)
            item.put("question", questionToJson(entry.question, assetMapping))
            array.put(item)
        }
        return array.toString()
    }

    fun sequentialProgressToJson(progress: Map<String, Int>): String {
        val root = JSONObject()
        progress.forEach { (bankId, index) ->
            if (bankId.isNotBlank()) root.put(bankId, index.coerceAtLeast(0))
        }
        return root.toString()
    }

    fun studyRecordsToJson(records: List<StudyRecord>, assetMapping: MutableMap<String, BackupAsset>? = null): String {
        val array = JSONArray()
        records.forEach { record ->
            val item = JSONObject()
            item.put("id", record.id)
            item.put("bankId", record.bankId)
            item.put("bankName", record.bankName)
            item.put("source", record.source)
            item.put("title", record.title)
            item.put("total", record.total)
            item.put("correct", record.correct)
            item.put("timestamp", record.timestamp)
            item.put("durationSeconds", record.durationSeconds)
            item.put("autoSubmitted", record.autoSubmitted)
            item.put("startedAt", record.startedAt)
            item.put("earnedScore", record.earnedScore)
            item.put("totalScore", record.totalScore)
            item.put("scopeType", record.scopeType)
            item.put("scopeName", record.scopeName)
            item.put("questionResults", studyQuestionResultsToJson(record.questionResults, assetMapping))
            array.put(item)
        }
        return array.toString()
    }


    fun studyQuestionResultsToJson(results: List<StudyQuestionResult>, assetMapping: MutableMap<String, BackupAsset>? = null): JSONArray {
        val array = JSONArray()
        results.forEach { result ->
            val item = JSONObject()
            item.put("question", questionToJson(result.question, assetMapping))
            item.put("userAnswer", JSONArray(result.userAnswer))
            if (result.userBlankAnswers.isNotEmpty() || MultiBlankSupport.hasStructuredAnswers(result.question)) {
                item.put("userBlankAnswers", JSONArray(result.userBlankAnswers))
            }
            item.put("correct", result.correct)
            item.put("answerText", result.answerText)
            item.put("earnedScore", result.earnedScore)
            item.put("maxScore", result.maxScore)
            item.put("autoScored", result.autoScored)
            item.put("sourceBankId", result.sourceBankId)
            item.put("sourceBankName", result.sourceBankName)
            array.put(item)
        }
        return array
    }

    fun parseBanksJson(text: String?): List<QuizBank> {
        if (text.isNullOrBlank()) return emptyList()
        val bankArray = JSONArray(text)

        return buildList {
            for (i in 0 until bankArray.length()) {
                val bankJson = bankArray.optJSONObject(i) ?: continue
                add(
                    QuizBank(
                        id = bankJson.optString("id"),
                        name = bankJson.optString("name"),
                        questions = parseQuestionsArray(bankJson.optJSONArray("questions")),
                        groupName = normalizeBankGroupName(bankJson.optString("groupName", DEFAULT_BANK_GROUP_NAME))
                    )
                )
            }
        }
    }

    fun parseWrongBookJson(text: String?): List<WrongQuestionEntry> {
        if (text.isNullOrBlank()) return emptyList()
        val array = JSONArray(text)
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val questionJson = item.optJSONObject("question") ?: continue
                val answerArray = item.optJSONArray("lastAnswer") ?: JSONArray()
                val lastAnswer = buildList {
                    for (index in 0 until answerArray.length()) {
                        add(answerArray.optString(index))
                    }
                }
                val normalizedStatus = WrongStatus.normalize(item.optString("status", WrongStatus.NOT_MASTERED.label))
                val fallbackReviewRightCount = if (normalizedStatus == WrongStatus.MASTERED.label) 2 else 0
                val fallbackStreakCorrectCount = if (normalizedStatus == WrongStatus.MASTERED.label) 2 else 0
                add(
                    WrongQuestionEntry(
                        bankId = item.optString("bankId"),
                        bankName = item.optString("bankName"),
                        question = parseQuestion(questionJson),
                        lastAnswer = lastAnswer,
                        source = item.optString("source"),
                        timestamp = item.optLong("timestamp"),
                        wrongCount = item.optInt("wrongCount", 1),
                        rightCount = item.optInt("rightCount", 0),
                        reviewRightCount = item.optInt("reviewRightCount", fallbackReviewRightCount),
                        streakCorrectCount = item.optInt("streakCorrectCount", fallbackStreakCorrectCount),
                        lastWrongAt = item.optLong("lastWrongAt", item.optLong("timestamp")),
                        lastCorrectAt = if (item.has("lastCorrectAt") && !item.isNull("lastCorrectAt")) item.optLong("lastCorrectAt") else null,
                        status = normalizedStatus,
                        lastReviewedAt = if (item.has("lastReviewedAt") && !item.isNull("lastReviewedAt")) item.optLong("lastReviewedAt") else null,
                        nextReviewAt = if (item.has("nextReviewAt") && !item.isNull("nextReviewAt")) item.optLong("nextReviewAt") else null,
                        reviewLevel = item.optInt("reviewLevel", if (normalizedStatus == WrongStatus.MASTERED.label) 2 else 0)
                    )
                )
            }
        }
    }

    fun parseSlashedQuestionsJson(text: String?): List<SlashedQuestionEntry> {
        if (text.isNullOrBlank()) return emptyList()
        val array = JSONArray(text)
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val bankId = item.optString("bankId")
                val key = item.optString("questionKey")
                if (bankId.isBlank() || key.isBlank()) continue
                add(
                    SlashedQuestionEntry(
                        bankId = bankId,
                        questionKey = key,
                        slashedAt = item.optLong("slashedAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    fun parseFavoriteQuestionsJson(text: String?): List<FavoriteQuestionEntry> {
        if (text.isNullOrBlank()) return emptyList()
        val array = JSONArray(text)
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val questionJson = item.optJSONObject("question") ?: continue
                val bankId = item.optString("bankId")
                if (bankId.isBlank()) continue
                add(
                    FavoriteQuestionEntry(
                        bankId = bankId,
                        bankName = item.optString("bankName"),
                        question = parseQuestion(questionJson),
                        favoritedAt = item.optLong("favoritedAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    fun parseSequentialProgressJson(text: String?): Map<String, Int> {
        if (text.isNullOrBlank()) return emptyMap()
        val root = JSONObject(text)
        val result = mutableMapOf<String, Int>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            require(key.isNotBlank()) { "顺序进度范围不能为空。" }
            val raw = root.get(key)
            require(raw is Int || raw is Long) { "顺序进度必须是整数。" }
            val number = (raw as Number).toLong()
            require(number in 0L..Int.MAX_VALUE.toLong()) { "顺序进度超出范围。" }
            result[key] = number.toInt()
        }
        return result
    }

    fun parseStudyRecordsJson(text: String?): List<StudyRecord> {
        if (text.isNullOrBlank()) return emptyList()
        val array = JSONArray(text)
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                add(
                    StudyRecord(
                        id = item.optString("id"),
                        bankId = if (item.has("bankId") && !item.isNull("bankId")) {
                            item.optString("bankId").ifBlank { null }
                        } else {
                            null
                        },
                        bankName = item.optString("bankName"),
                        source = item.optString("source"),
                        title = item.optString("title"),
                        total = item.optInt("total"),
                        correct = item.optInt("correct"),
                        timestamp = item.optLong("timestamp"),
                        durationSeconds = if (item.has("durationSeconds") && !item.isNull("durationSeconds")) {
                            item.optInt("durationSeconds")
                        } else {
                            null
                        },
                        autoSubmitted = item.optBoolean("autoSubmitted"),
                        startedAt = if (item.has("startedAt") && !item.isNull("startedAt")) {
                            item.optLong("startedAt")
                        } else {
                            val durationSeconds = if (item.has("durationSeconds") && !item.isNull("durationSeconds")) item.optInt("durationSeconds") else 0
                            item.optLong("timestamp") - durationSeconds * 1000L
                        },
                        earnedScore = if (item.has("earnedScore") && !item.isNull("earnedScore")) item.optDouble("earnedScore") else null,
                        totalScore = if (item.has("totalScore") && !item.isNull("totalScore")) item.optDouble("totalScore") else null,
                        questionResults = parseStudyQuestionResults(item.optJSONArray("questionResults")),
                        scopeType = item.optString("scopeType").ifBlank { null },
                        scopeName = item.optString("scopeName").ifBlank { null }
                    )
                )
            }
        }
    }


    fun parseStudyQuestionResults(array: JSONArray?): List<StudyQuestionResult> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val questionJson = item.optJSONObject("question") ?: continue
                val userAnswerArray = item.optJSONArray("userAnswer") ?: JSONArray()
                val userAnswer = buildList {
                    for (index in 0 until userAnswerArray.length()) {
                        add(userAnswerArray.optString(index))
                    }
                }
                val question = parseQuestion(questionJson)
                val userBlankAnswers = parseOrderedStringArray(item.optJSONArray("userBlankAnswers")).ifEmpty {
                    if (MultiBlankSupport.hasStructuredAnswers(question)) userAnswer else emptyList()
                }
                add(
                    StudyQuestionResult(
                        question = question,
                        userAnswer = userAnswer,
                        userBlankAnswers = userBlankAnswers,
                        correct = item.optBoolean("correct"),
                        answerText = item.optString("answerText"),
                        earnedScore = if (item.has("earnedScore") && !item.isNull("earnedScore")) item.optDouble("earnedScore") else null,
                        maxScore = if (item.has("maxScore") && !item.isNull("maxScore")) item.optDouble("maxScore") else null,
                        autoScored = item.optBoolean("autoScored", true),
                        sourceBankId = item.optString("sourceBankId").ifBlank { null },
                        sourceBankName = item.optString("sourceBankName").ifBlank { null }
                    )
                )
            }
        }
    }

    fun parseQuestionsArray(array: JSONArray?): List<Question> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val questionJson = array.optJSONObject(i) ?: continue
                add(parseQuestion(questionJson))
            }
        }
    }

    fun optionKeyForIndex(index: Int): String {
        return ('A'.code + index).toChar().toString()
    }

    fun parseFlexibleAnswer(questionJson: JSONObject, questionType: QuestionType): List<String> {
        val answerArray = listOf(
            questionJson.optJSONArray("answer"),
            questionJson.optJSONArray("answers"),
            questionJson.optJSONArray("correctAnswer"),
            questionJson.optJSONArray("correctAnswers")
        ).firstOrNull { it != null }
        if (answerArray != null) {
            return buildList {
                for (k in 0 until answerArray.length()) {
                    val value = normalizeJsonAnswerText(answerArray.optString(k))
                    if (value.isNotBlank()) add(value)
                }
            }
        }
        val answerText = listOf(
            questionJson.optString("answer"),
            questionJson.optString("answers"),
            questionJson.optString("correctAnswer"),
            questionJson.optString("correctAnswers")
        ).firstOrNull { it.isNotBlank() }.orEmpty().let(::normalizeJsonAnswerText)
        if (answerText.isBlank()) return emptyList()
        if (questionType == QuestionType.SHORT) return listOf(answerText)
        if (questionType == QuestionType.ORDERING) {
            return AnswerTokenParser.parseOrderedSequence(answerText)
                .ifEmpty { answerText.split(Regex("[\\s,，;；→\\->/|]+")).map { it.trim().uppercase() }.filter { it.isNotBlank() } }
        }
        return answerText
            .split(Regex("[\\s,，;；/|]+"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
    }

    fun parseQuestion(questionJson: JSONObject): Question {
        val questionType = parseQuestionType(questionJson.optString("type"))
        val optionsArray = questionJson.optJSONArray("options")
        val optionsObject = questionJson.optJSONObject("options")

        val options = buildList {
            when {
                optionsArray != null -> {
                    for (k in 0 until optionsArray.length()) {
                        val optionJson = optionsArray.optJSONObject(k)
                        if (optionJson != null) {
                            val key = optionJson.optString("key").ifBlank { optionKeyForIndex(k) }
                            val text = listOf(
                                optionJson.optString("text"),
                                optionJson.optString("value"),
                                optionJson.optString("content"),
                                optionJson.optString("label")
                            ).firstOrNull { it.isNotBlank() }.orEmpty()
                            add(Option(key = key, text = text))
                        } else {
                            val text = optionsArray.optString(k).trim()
                            if (text.isNotBlank()) add(Option(key = optionKeyForIndex(k), text = text))
                        }
                    }
                }
                optionsObject != null -> {
                    val keys = optionsObject.keys()
                    while (keys.hasNext()) {
                        val key = keys.next().toString()
                        val value = optionsObject.opt(key)
                        val text = when (value) {
                            is JSONObject -> listOf(
                                value.optString("text"),
                                value.optString("value"),
                                value.optString("content"),
                                value.optString("label")
                            ).firstOrNull { it.isNotBlank() }.orEmpty()
                            else -> value?.toString().orEmpty()
                        }.trim()
                        if (key.isNotBlank() && text.isNotBlank()) add(Option(key = key, text = text))
                    }
                }
            }
        }

        val answers = parseFlexibleAnswer(questionJson, questionType)
        val clozeItems = buildList {
            val array = questionJson.optJSONArray("clozeItems") ?: JSONArray()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val optionArray = obj.optJSONArray("options") ?: JSONArray()
                val itemOptions = buildList {
                    for (j in 0 until optionArray.length()) {
                        val choice = optionArray.optJSONObject(j) ?: continue
                        val key = choice.optString("key").trim().uppercase()
                        if (key.isNotBlank()) add(Option(key, choice.optString("text")))
                    }
                }
                add(ClozeItem(
                    number = obj.optInt("number", i + 1),
                    options = itemOptions,
                    answer = obj.optString("answer").trim().uppercase(),
                    analysis = obj.optString("analysis")
                ))
            }
        }
        val subQuestions = buildList {
            val array = questionJson.optJSONArray("subQuestions") ?: JSONArray()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val subType = parseQuestionType(obj.optString("type").ifBlank { "SINGLE" })
                val subOptsArray = obj.optJSONArray("options") ?: JSONArray()
                val subOptions = buildList {
                    for (j in 0 until subOptsArray.length()) {
                        val choice = subOptsArray.optJSONObject(j)
                        if (choice != null) {
                            val key = choice.optString("key").ifBlank { optionKeyForIndex(j) }.trim().uppercase()
                            val text = listOf(choice.optString("text"), choice.optString("value"), choice.optString("content"), choice.optString("label"))
                                .firstOrNull { it.isNotBlank() }.orEmpty()
                            if (key.isNotBlank()) add(Option(key, text))
                        } else {
                            val text = subOptsArray.optString(j).trim()
                            if (text.isNotBlank()) add(Option(optionKeyForIndex(j), text))
                        }
                    }
                }
                val subBlankAnswers = parseNestedStringArray(obj.optJSONArray("blankAnswers"))
                val subAnswers = parseFlexibleAnswer(obj, subType).ifEmpty {
                    if (subType == QuestionType.BLANK) subBlankAnswers.mapNotNull { it.firstOrNull() } else emptyList()
                }
                add(
                    SubQuestion(
                        id = obj.optString("id"),
                        number = obj.optString("number").ifBlank { (i + 1).toString() },
                        type = subType,
                        question = normalizeJsonMultilineText(obj.optString("question")),
                        options = subOptions,
                        answer = subAnswers,
                        blankAnswers = subBlankAnswers,
                        analysis = normalizeJsonMultilineText(obj.optString("analysis"))
                    )
                )
            }
        }

        val imagesArray = questionJson.optJSONArray("images") ?: JSONArray()
        val images = buildList {
            for (k in 0 until imagesArray.length()) {
                val imageJson = imagesArray.optJSONObject(k) ?: continue
                val path = listOf(
                    imageJson.optString("localPath"),
                    imageJson.optString("dataUrl"),
                    imageJson.optString("dataUri"),
                    imageJson.optString("src"),
                    imageJson.optString("url")
                ).firstOrNull { it.isNotBlank() }.orEmpty()
                if (path.isBlank()) continue
                add(
                    QuestionImage(
                        id = imageJson.optString("id"),
                        localPath = path,
                        sourceName = listOf(
                            imageJson.optString("sourceName"),
                            imageJson.optString("name"),
                            imageJson.optString("alt")
                        ).firstOrNull { it.isNotBlank() }.orEmpty(),
                        order = imageJson.optInt("order", k + 1),
                        width = if (imageJson.has("width") && !imageJson.isNull("width")) imageJson.optInt("width") else null,
                        height = if (imageJson.has("height") && !imageJson.isNull("height")) imageJson.optInt("height") else null,
                        sizeBytes = imageJson.optLong("sizeBytes")
                    )
                )
            }
        }

        val rawInk = questionJson.optJSONArray("inkStrokes")
        val cleanInk = parseInkStrokes(rawInk)
        val inkWarning = if (questionJson.has("inkStrokes") &&
            (rawInk == null || cleanInk.size != rawInk.length())) {
            listOf("部分无效或超限手写批注已跳过，题目及答案已正常导入")
        } else emptyList()
        return sanitizeQuestion(
            Question(
                id = questionJson.optString("id"),
                number = questionJson.optString("number"),
                type = questionType,
                question = normalizeJsonMultilineText(questionJson.optString("question")),
                options = options,
                answer = when {
                    questionType == QuestionType.CLOZE -> clozeItems.map { it.answer }
                    questionType == QuestionType.READING && answers.isEmpty() && subQuestions.isNotEmpty() ->
                        subQuestions.map { ReadingSupport.encodeSubAnswer(it.answer) }
                    questionType == QuestionType.MATCHING && answers.isEmpty() && subQuestions.isNotEmpty() ->
                        subQuestions.map { it.answer.firstOrNull().orEmpty() }
                    else -> answers
                },
                clozeItems = clozeItems,
                subQuestions = subQuestions,
                blankAnswers = parseNestedStringArray(questionJson.optJSONArray("blankAnswers")),
                inkStrokes = cleanInk,
                analysis = normalizeJsonMultilineText(questionJson.optString("analysis")),
                category = listOf(
                    questionJson.optString("category"),
                    questionJson.optString("group"),
                    questionJson.optString("volume")
                ).firstOrNull { it.isNotBlank() }.orEmpty(),
                images = images,
                score = parseNullableFiniteDouble(questionJson, "score"),
                subject = questionJson.optString("subject"),
                grade = questionJson.optString("grade"),
                difficulty = questionJson.optString("difficulty"),
                knowledgePoints = parseStringArray(questionJson.optJSONArray("knowledgePoints")),
                tags = parseStringArray(questionJson.optJSONArray("tags")),
                source = questionJson.optString("source"),
                sourceFileId = questionJson.optString("sourceFileId"),
                version = questionJson.optInt("version", 1),
                reviewStatus = questionJson.optString("reviewStatus", "approved"),
                aiConfidence = parseNullableFiniteDouble(questionJson, "aiConfidence"),
                warnings = (parseStringArray(questionJson.optJSONArray("warnings")) + inkWarning).distinct()
            )
        )
    }

    fun normalizeJsonMultilineText(value: String): String {
        return value.replace("\r\n", "\n").replace('\r', '\n')
    }

    fun normalizeJsonAnswerText(value: String): String {
        val normalized = normalizeJsonMultilineText(value)
        if ('\n' !in normalized && '\t' !in normalized && "```" !in normalized) {
            return normalized.trim()
        }
        val rows = normalized.split('\n').toMutableList()
        while (rows.isNotEmpty() && rows.first().isBlank()) rows.removeAt(0)
        while (rows.isNotEmpty() && rows.last().isBlank()) rows.removeAt(rows.lastIndex)
        return rows.joinToString("\n")
    }

    fun parseNullableFiniteDouble(json: JSONObject, key: String): Double? {
        if (!json.has(key) || json.isNull(key)) return null
        return json.optDouble(key).takeIf { it.isFinite() }
    }

    fun parseQuestionType(rawType: String?): QuestionType {
        val value = rawType.orEmpty().trim()
        if (value.isBlank()) return QuestionType.SINGLE
        return QuestionTypeSupport.parseExternalType(value)
            ?: runCatching { QuestionType.valueOf(value.uppercase(Locale.ROOT)) }.getOrDefault(QuestionType.SINGLE)
    }

    fun parseStringArray(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val value = array.optString(i).trim()
                if (value.isNotBlank()) add(value)
            }
        }
    }

    fun parseOrderedStringArray(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                add(array.optString(i))
            }
        }
    }

    fun parseInkStrokes(array: JSONArray?): List<InkStroke> {
        if (array == null) return emptyList()
        var totalPoints = 0
        return buildList {
            for (index in 0 until minOf(array.length(), InkGeometry.MAX_STROKES)) {
                val item = array.optJSONObject(index) ?: continue
                val pointsJson = item.optJSONArray("points") ?: continue
                if (pointsJson.length() !in 1..InkGeometry.MAX_POINTS_PER_STROKE) continue
                if (totalPoints + pointsJson.length() > InkGeometry.MAX_TOTAL_POINTS) continue
                val points = buildList {
                    for (pointIndex in 0 until pointsJson.length()) {
                        val coords = pointsJson.optJSONArray(pointIndex) ?: continue
                        if (coords.length() != 2) continue
                        add(InkPoint(coords.optDouble(0).toFloat(), coords.optDouble(1).toFloat()))
                    }
                }
                val stroke = InkStroke(
                    tool = item.optString("tool", "pen"),
                    argb = item.optLong("argb", 0xFF2855B1L),
                    widthDp = item.optDouble("widthDp", 2.6).toFloat(),
                    points = points,
                    anchor = item.optString("anchor", ""),
                    referenceHeightDp = item.optDouble("referenceHeightDp", 0.0).toFloat()
                )
                if (InkGeometry.isValid(stroke)) {
                    add(stroke)
                    totalPoints += points.size
                }
            }
        }
    }

    fun parseNestedStringArray(array: JSONArray?): List<List<String>> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val inner = array.optJSONArray(i)
                if (inner != null) {
                    add(buildList {
                        for (j in 0 until inner.length()) {
                            add(inner.optString(j))
                        }
                    })
                } else {
                    val value = array.optString(i)
                    add(if (value.isBlank()) emptyList() else listOf(value))
                }
            }
        }
    }

    fun questionsToJsonArray(questions: List<Question>, assetMapping: MutableMap<String, BackupAsset>? = null): JSONArray {
        val questionsArray = JSONArray()
        questions.forEach { question ->
            questionsArray.put(questionToJson(question, assetMapping))
        }
        return questionsArray
    }

    fun questionToJson(question: Question, assetMapping: MutableMap<String, BackupAsset>? = null): JSONObject {
        val questionJson = JSONObject()
        questionJson.put("id", question.id)
        questionJson.put("number", question.number)
        questionJson.put("type", question.type.name)
        questionJson.put("question", question.question)
        questionJson.put("analysis", question.analysis)
        questionJson.put("category", question.category)
        question.score?.takeIf { it.isFinite() }?.let { questionJson.put("score", it) }

        val optionsArray = JSONArray()
        question.options.forEach { option ->
            val optionJson = JSONObject()
            optionJson.put("key", option.key)
            optionJson.put("text", option.text)
            optionsArray.put(optionJson)
        }
        questionJson.put("options", optionsArray)

        val answersArray = JSONArray()
        question.answer.forEach { answersArray.put(it) }
        questionJson.put("answer", answersArray)
        if (question.inkStrokes.isNotEmpty()) {
            val ink = JSONArray()
            question.inkStrokes.forEach { stroke ->
                val points = JSONArray()
                stroke.points.forEach { point ->
                    points.put(JSONArray()
                        .put(kotlin.math.round(point.x * 1000f) / 1000.0)
                        .put(kotlin.math.round(point.yDp * 4f) / 4.0))
                }
                ink.put(JSONObject()
                    .put("tool", stroke.tool)
                    .put("argb", stroke.argb)
                    .put("widthDp", stroke.widthDp.toDouble())
                    // Keep the anchor and the card height for both partitioned and
                    // whole-card strokes.  Whole-card strokes use an empty anchor,
                    // but still need their reference height when rendered on the
                    // other platform or after a resize.
                    .put("anchor", stroke.anchor)
                    .put("referenceHeightDp", stroke.referenceHeightDp.toDouble())
                    .put("points", points)
                )
            }
            questionJson.put("inkStrokes", ink)
        }
        if (question.clozeItems.isNotEmpty()) {
            questionJson.put("clozeItems", JSONArray().also { array ->
                question.clozeItems.forEach { item ->
                    array.put(JSONObject()
                        .put("number", item.number)
                        .put("answer", item.answer)
                        .put("analysis", item.analysis)
                        .put("options", JSONArray().also { opts ->
                            item.options.forEach { option ->
                                opts.put(JSONObject().put("key", option.key).put("text", option.text))
                            }
                        }))
                }
            })
        }
        if (question.subQuestions.isNotEmpty()) {
            questionJson.put("subQuestions", JSONArray().also { array ->
                question.subQuestions.forEach { sub ->
                    array.put(JSONObject()
                        .put("id", sub.id)
                        .put("number", sub.number)
                        .put("type", sub.type.name)
                        .put("question", sub.question)
                        .put("analysis", sub.analysis)
                        .put("options", JSONArray().also { opts ->
                            sub.options.forEach { opt ->
                                opts.put(JSONObject().put("key", opt.key).put("text", opt.text))
                            }
                        })
                        .put("answer", JSONArray(sub.answer))
                        .also { obj ->
                            if (sub.blankAnswers.isNotEmpty()) {
                                obj.put("blankAnswers", JSONArray().also { blanks ->
                                    sub.blankAnswers.forEach { blanks.put(JSONArray(it)) }
                                })
                            }
                        })
                }
            })
        }
        if (question.blankAnswers.isNotEmpty()) {
            val blankAnswersArray = JSONArray()
            question.blankAnswers.forEach { answers ->
                blankAnswersArray.put(JSONArray(answers))
            }
            questionJson.put("blankAnswers", blankAnswersArray)
        }

        val imagesArray = JSONArray()
        question.images.forEach { image ->
            val imageJson = JSONObject()
            imageJson.put("id", image.id)
            val exportPath = registerBackupAsset(image, assetMapping, question.id)
            imageJson.put("localPath", exportPath ?: image.localPath)
            imageJson.put("sourceName", image.sourceName)
            imageJson.put("order", image.order)
            imageJson.put("width", image.width)
            imageJson.put("height", image.height)
            imageJson.put("sizeBytes", image.sizeBytes)
            imagesArray.put(imageJson)
        }
        questionJson.put("images", imagesArray)
        if (question.subject.isNotBlank()) questionJson.put("subject", question.subject)
        if (question.grade.isNotBlank()) questionJson.put("grade", question.grade)
        if (question.difficulty.isNotBlank()) questionJson.put("difficulty", question.difficulty)
        if (question.knowledgePoints.isNotEmpty()) questionJson.put("knowledgePoints", JSONArray(question.knowledgePoints))
        if (question.tags.isNotEmpty()) questionJson.put("tags", JSONArray(question.tags))
        if (question.source.isNotBlank()) questionJson.put("source", question.source)
        if (question.sourceFileId.isNotBlank()) questionJson.put("sourceFileId", question.sourceFileId)
        questionJson.put("version", question.version)
        if (question.reviewStatus != "approved") questionJson.put("reviewStatus", question.reviewStatus)
        question.aiConfidence?.takeIf { it.isFinite() }?.let { questionJson.put("aiConfidence", it) }
        if (question.warnings.isNotEmpty()) questionJson.put("warnings", JSONArray(question.warnings))
        return questionJson
    }
    fun registerBackupAsset(image: QuestionImage, assetMapping: MutableMap<String, BackupAsset>?, questionId: String): String? {
        if (assetMapping == null || image.localPath.isBlank()) return null
        // Repeated snapshots may share a file but have different question/image IDs.
        // Every JSON reference must use the one path actually included in the ZIP.
        assetMapping[image.localPath]?.let { return it.backupPath }
        val file = File(image.localPath)
        if (!file.exists() || !file.isFile) return null
        val ext = file.extension.ifBlank { File(image.sourceName).extension.ifBlank { "bin" } }
        val safeQuestionId = questionId.ifBlank { "question" }
            .replace(Regex("[^A-Za-z0-9_.-]"), "_")
            .take(80)
            .ifBlank { "question" }
        val safeId = image.id.ifBlank { file.nameWithoutExtension }
            .replace(Regex("[^A-Za-z0-9_.-]"), "_")
            .take(80)
            .ifBlank { "asset" }
        val pathHash = java.lang.Integer.toUnsignedString(image.localPath.hashCode(), 36)
        val basePath = "assets/${safeQuestionId}_${image.order.coerceAtLeast(1)}_${safeId}_${pathHash}"
        var backupPath = "$basePath.$ext"
        if (assetMapping.values.any { it.backupPath == backupPath }) {
            backupPath = "${basePath}_${UUID.randomUUID()}.$ext"
        }
        assetMapping[image.localPath] = BackupAsset(backupPath = backupPath, file = file)
        return backupPath
    }
}

internal data class BackupAsset(
    val backupPath: String,
    val file: File
)
