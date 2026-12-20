package com.shiti.quiz.data

import com.shiti.quiz.core.study.StudyRecord

import com.shiti.quiz.core.util.SafeZipReader
import com.shiti.quiz.importer.model.InkGeometry
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.QuestionTypeSupport
import com.shiti.quiz.data.StudyStateCodec.objects
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Base64
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Android schemaVersion=3 归档；校验和资源准备完成后才在事务中改变现有数据。 */
public class BackupCodec(private val database: QuizDatabase, private val assetRoot: File) {
    private val catalog = QuestionBankStore(database)
    private val study = StudyStore(database)

    public fun exportJson(selectedBankIds: Set<String>? = null): String = exportRoot(selectedBankIds) { image, _ ->
        val path = image.localPath
        if (path.isBlank() || remote(path) || path.startsWith("data:")) image
        else {
            val file = File(path)
            require(file.isFile && file.length() in 1..ENTRY_LIMIT.toLong()) { "图片不可读取或超过 20 MiB，请检查题目图片。" }
            val suffix = file.extension.lowercase().let { if (it == "jpg") "jpeg" else it }.ifBlank { "png" }
            image.copy(localPath = "data:image/$suffix;base64,${Base64.getEncoder().encodeToString(file.readBytes())}")
        }
    }.toString(2).also { require(it.toByteArray(Charsets.UTF_8).size <= JSON_LIMIT) { "JSON 备份超过 150 MiB，请分批导出。" } }

    public fun exportZip(selectedBankIds: Set<String>? = null): ByteArray {
        val assets = linkedMapOf<String, ByteArray>()
        val byPath = mutableMapOf<String, String>()
        val root = exportRoot(selectedBankIds) { image, _ ->
            if (image.localPath.isBlank() || remote(image.localPath)) image
            else {
                val backupPath = byPath.getOrPut(image.localPath) {
                    val data = imageBytes(image.localPath, allowExternalLocal = true)
                    require(assets.size < ASSET_COUNT_LIMIT) { "图片数量超过 1000 张，请分批导出。" }
                    val path = "assets/${UUID.randomUUID()}.${imageExtension(image)}"
                    assets[path] = data
                    require(assets.values.sumOf { it.size.toLong() } <= TOTAL_LIMIT) { "备份图片超过 100 MiB，请分批导出。" }
                    path
                }
                image.copy(localPath = backupPath)
            }
        }
        val jsonBytes = root.toString(2).toByteArray(Charsets.UTF_8)
        require(jsonBytes.size <= JSON_LIMIT && jsonBytes.size + assets.values.sumOf { it.size.toLong() } <= TOTAL_LIMIT) { "备份超过 100 MiB，请分批导出。" }
        return ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use { zip ->
                (mapOf("backup.json" to jsonBytes) + assets).forEach { (name, bytes) ->
                    zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
                }
            }
        }.toByteArray()
    }

    public fun preview(bytes: ByteArray): BackupPreview = read(bytes).let { data -> BackupPreview(
        data.banks.size, data.banks.sumOf { it.questions.size }, data.wrong.size, data.favorites.size,
        data.records.size, data.slashed.size, data.assets.size)
    }

    /** replace=false 总是作为副本导入，重新分配题库和学习记录 ID。 */
    public fun restore(
        bytes: ByteArray,
        replace: Boolean,
        checkCancelled: () -> Unit = {},
        beforeCommit: () -> Unit = {}
    ): String {
        checkCancelled()
        val parsed = read(bytes)
        checkCancelled()
        val incoming = if (replace) parsed else importedCopy(parsed)
        val root = assetRoot.canonicalFile
        require(root.isDirectory || root.mkdirs()) { "无法创建图片目录。" }
        val preparedDirectory = File(root, "restore_${UUID.randomUUID()}").canonicalFile
        require(preparedDirectory.parentFile == root) { "图片路径越界。" }
        val copiedPaths = mutableMapOf<String, String>()
        try {
            fun prepare(question: Question): Question {
                checkCancelled()
                return question.copy(images = question.images.map { image ->
                    checkCancelled()
                    val path = image.localPath
                    if (path.isBlank() || remote(path)) image
                    else image.copy(localPath = copiedPaths.getOrPut(path) {
                        val data = incoming.assets[path] ?: imageBytes(path, allowExternalLocal = false)
                        require(preparedDirectory.isDirectory || preparedDirectory.mkdir()) { "无法准备备份图片。" }
                        val target = File(preparedDirectory, "${UUID.randomUUID()}.${imageExtension(image)}").canonicalFile
                        require(target.parentFile == preparedDirectory) { "图片路径越界。" }
                        target.writeBytes(data)
                        target.absolutePath
                    })
                })
            }
            val banks = incoming.banks.map { it.copy(questions = it.questions.map(::prepare)) }
            val wrong = incoming.wrong.map { it.copy(question = prepare(it.question)) }
            val favorites = incoming.favorites.map { it.copy(question = prepare(it.question)) }
            val records = incoming.records.map { record -> record.copy(questionResults = record.questionResults.map { it.copy(question = prepare(it.question)) }) }
            database.transaction {
                checkCancelled()
                beforeCommit()
                if (replace) catalog.banks().forEach { catalog.deleteBank(it.id) }
                banks.forEach { catalog.replaceBank(it.id, it.name, it.groupName, it.questions) }
                study.replaceContent(
                    wrong = if (replace) wrong else study.wrongEntries() + wrong,
                    favorites = if (replace) favorites else study.favorites() + favorites,
                    slashed = if (replace) incoming.slashed else study.slashed() + incoming.slashed,
                    records = if (replace) records else study.records() + records,
                    progress = if (replace) incoming.progress else study.progressMap() + incoming.progress,
                    reciteProgress = if (replace) incoming.reciteProgress else study.progressMap(true) + incoming.reciteProgress)
                if (replace) {
                    if (incoming.settingsIncluded) {
                        study.safeSettings().keys.forEach { database.quizDatabaseQueries.deleteLegacyState(it) }
                        incoming.settings.forEach { (key, value) ->
                            if (!StudyStateCodec.isContinuationMetadataKey(key) ||
                                StudyStateCodec.continuationMetadataMatchesProgress(key, value, incoming.progress, incoming.reciteProgress)
                            ) {
                                study.setSetting(key, value)
                            }
                        }
                    } else {
                        study.safeSettings().keys
                            .filter(StudyStateCodec::isContinuationMetadataKey)
                            .forEach { database.quizDatabaseQueries.deleteLegacyState(it) }
                    }
                    database.quizDatabaseQueries.deleteLegacyState("banks")
                    database.quizDatabaseQueries.deleteLegacyState(ANDROID_SNAPSHOT_GENERATION_STATE_KEY)
                }
                val active = if (replace) incoming.activeBankId ?: banks.firstOrNull()?.id else study.setting("active_bank_id").ifBlank { banks.firstOrNull()?.id.orEmpty() }
                if (!active.isNullOrBlank()) database.quizDatabaseQueries.insertLegacyState("active_bank_id", active)
            }
            return "已${if (replace) "恢复" else "导入副本"} ${banks.size} 个题库、${banks.sumOf { it.questions.size }} 道题、${records.size} 条学习记录。"
        } catch (failure: Throwable) {
            // 只清理本次在应用资源目录下创建的独立目录。
            if (preparedDirectory.parentFile == root && preparedDirectory.name.startsWith("restore_")) preparedDirectory.deleteRecursively()
            throw failure
        }
    }

    private fun exportRoot(selected: Set<String>?, transformImage: (QuestionImage, Question) -> QuestionImage): JSONObject {
        // 所有数据库读取属于同一快照；图片文件和 JSON 序列化在事务结束后处理。
        val content = database.transactionWithResult {
            val banks = catalog.banks().filter { selected == null || it.id in selected }.map { bank ->
                BankImportData(bank.id, bank.name, bank.groupName, catalog.bankQuestions(bank.id))
            }
            Content(
                banks = banks,
                wrong = if (selected == null) study.wrongEntries() else emptyList(),
                favorites = if (selected == null) study.favorites() else emptyList(),
                slashed = if (selected == null) study.slashed() else emptyList(),
                records = if (selected == null) study.records() else emptyList(),
                progress = if (selected == null) study.progressMap() else emptyMap(),
                reciteProgress = if (selected == null) study.progressMap(true) else emptyMap(),
                activeBankId = study.setting("active_bank_id").ifBlank { banks.firstOrNull()?.id.orEmpty() },
                settings = if (selected == null) study.safeSettings() else emptyMap(),
                assets = emptyMap(),
                settingsIncluded = selected == null
            )
        }
        fun questionJson(question: Question): JSONObject = QuestionPayloadCodec.encodeBackup(question.copy(images = question.images.map { transformImage(it, question) }))
        val root = JSONObject().put("app", "拾题").put("kind", if (selected == null) "shiti_quiz_full_backup" else "shiti_quiz_selected_banks")
            .put("version", 3).put("schemaVersion", 3).put("crossPlatformSchemaVersion", 1).put("exportedBy", "windows")
            .put("exportedAt", System.currentTimeMillis()).put("activeBankId", content.activeBankId)
            .put("banks", JSONArray().apply { content.banks.forEach { bank -> put(JSONObject().put("id", bank.id).put("name", bank.name)
                .put("groupName", bank.groupName).put("questions", JSONArray().apply { bank.questions.forEach { put(questionJson(it)) } })) } })
        if (selected == null) {
            root.put("wrongBook", StudyStateCodec.wrongToJson(content.wrong, ::questionJson))
            root.put("favoriteQuestions", StudyStateCodec.favoritesToJson(content.favorites, ::questionJson))
            root.put("slashedQuestions", StudyStateCodec.slashedToJson(content.slashed))
            root.put("studyRecords", StudyStateCodec.recordsToJson(content.records, ::questionJson))
            root.put("practiceSequentialProgress", JSONObject(content.progress))
            root.put("practiceReciteSequentialProgress", JSONObject(content.reciteProgress))
            root.put("settings", JSONObject(content.settings))
        }
        return root
    }

    private data class Content(
        val banks: List<BankImportData>, val wrong: List<WrongEntry>, val favorites: List<FavoriteEntry>,
        val slashed: List<SlashedEntry>, val records: List<StudyRecord>, val progress: Map<String, Int>,
        val reciteProgress: Map<String, Int>, val activeBankId: String?, val settings: Map<String, String>, val assets: Map<String, ByteArray>, val settingsIncluded: Boolean
    )

    private fun read(bytes: ByteArray): Content {
        require(bytes.isNotEmpty() && bytes.size <= JSON_LIMIT) { "备份为空或超过大小限制。" }
        val entries = if (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4b.toByte()) readZip(bytes) else emptyMap()
        val rawJson = if (entries.isEmpty()) bytes else entries["backup.json"] ?: entries.filterKeys { it.endsWith(".json", true) }.values.singleOrNull()
            ?: throw IllegalArgumentException("ZIP 中缺少唯一的备份 JSON。")
        val text = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(rawJson)).toString().removePrefix("\uFEFF")
        StrictBackupJson.validate(text)
        val parsed = JSONTokener(text).nextValue()
        val root = when (parsed) {
            is JSONObject -> if (parsed.has("questions")) JSONObject(parsed.toString()).apply { remove("questions"); put("banks", JSONArray().put(parsed)) } else parsed
            is JSONArray -> if (parsed.length() > 0 && parsed.getJSONObject(0).has("questions")) JSONObject().put("banks", parsed)
                else JSONObject().put("banks", JSONArray().put(JSONObject().put("name", "导入题库").put("questions", parsed)))
            else -> throw IllegalArgumentException("备份必须是 JSON 对象或数组。")
        }
        listOf("version", "schemaVersion").forEach { if (root.has(it)) require(root.getInt(it) in 1..3) { "不支持此备份版本。" } }
        if (root.has("crossPlatformSchemaVersion")) require(root.getInt("crossPlatformSchemaVersion") == 1) { "不支持此跨端备份版本。" }
        require(!root.has("crossPlatform") || root.optJSONObject("crossPlatform") != null) { "跨端学习状态必须是对象。" }
        require(root.has("banks") || root.has("crossPlatform") || listOf("wrongBook", "favoriteQuestions", "studyRecords", "slashedQuestions").any(root::has)) { "备份中没有可识别的数据。" }
        val bankIds = mutableSetOf<String>()
        val banks = array(root, "banks").objects().map { bank ->
            val id = bank.optString("id").ifBlank { UUID.randomUUID().toString() }
            require(bankIds.add(id)) { "备份包含重复的题库 ID。" }
            val questionIds = mutableSetOf<String>()
            val questions = bank.getJSONArray("questions").objects().map { value ->
                val normalized = normalizeImportedQuestion(value)
                validateQuestion(normalized)
                QuestionPayloadCodec.decodeJson(normalized).also { require(questionIds.add(it.id)) { "同一题库包含重复的题目 ID。" } }
            }
            BankImportData(id, bank.optString("name", bank.optString("bankName", "导入题库")).ifBlank { "导入题库" },
                bank.optString("groupName", bank.optString("group", "未分组")).ifBlank { "未分组" }, questions)
        }
        val canonical = root.optJSONObject("crossPlatform") ?: root
        require(!canonical.has("favorites") && !canonical.has("records") && canonical.optJSONObject("wrongBook") == null) { "请先在手机端将旧 Web 备份转换为当前格式后导入。" }
        val wrongJson = array(canonical, "wrongBook"); val favoritesJson = array(canonical, "favoriteQuestions")
        val recordsJson = array(canonical, "studyRecords"); val slashedJson = array(canonical, "slashedQuestions")
        validateLearningState(wrongJson, favoritesJson, recordsJson, slashedJson)
        (wrongJson.objects() + favoritesJson.objects()).forEach { validateQuestion(it.getJSONObject("question")) }
        recordsJson.objects().forEach { record -> array(record, "questionResults").objects().forEach { validateQuestion(it.getJSONObject("question")) } }
        val wrong = StudyStateCodec.wrongFromJson(wrongJson)
        val favorites = StudyStateCodec.favoritesFromJson(favoritesJson)
        require(wrong.map { "${it.bankId}#${it.question.id}" }.distinct().size == wrong.size) { "备份中存在重复错题。" }
        require(favorites.map { "${it.bankId}#${it.question.id}" }.distinct().size == favorites.size) { "备份中存在重复收藏。" }
        val usedIds = mutableSetOf<String>()
        val records = StudyStateCodec.recordsFromJson(recordsJson).map { record ->
            if (usedIds.add(record.id)) record else record.copy(id = UUID.randomUUID().toString().also(usedIds::add))
        }
        val slashed = StudyStateCodec.slashedFromJson(slashedJson)
        require(slashed.all { entry -> banks.any { it.id == entry.bankId && it.questions.any { q -> q.id == entry.questionKey } } }) { "斩题记录缺少来源题目。" }
        val assets = entries.filterKeys { it.startsWith("assets/") }
        val settings = root.optJSONObject("settings")?.let { obj -> obj.keys().asSequence().associateWith { obj.get(it).toString() } }.orEmpty()
            .filterKeys { it !in StudyStateCodec.contentKeys && !it.startsWith("__") && !StudyStateCodec.credentialKey.containsMatchIn(it) }
        val content = Content(banks, wrong, favorites, slashed, records, progress(canonical, "practiceSequentialProgress"),
            progress(canonical, "practiceReciteSequentialProgress"), root.optString("activeBankId").takeIf { it in bankIds }, settings, assets, root.has("settings"))
        allQuestions(content).forEach { question -> question.images.forEach { image ->
            if (image.localPath.startsWith("assets/")) require(assets[image.localPath]?.isNotEmpty() == true) { "备份图片缺失：${image.sourceName.ifBlank { image.id }}。" }
            else if (image.localPath.isNotBlank() && !remote(image.localPath)) imageBytes(image.localPath, allowExternalLocal = false)
        } }
        return content
    }

    private fun importedCopy(content: Content): Content {
        val referencedIds = content.banks.map { it.id } + content.wrong.map { it.bankId } + content.favorites.map { it.bankId } + content.records.flatMap { r -> listOfNotNull(r.bankId) + r.questionResults.mapNotNull { it.sourceBankId } }
        val remap = referencedIds.distinct().associateWith { UUID.randomUUID().toString() }
        fun scope(key: String): String {
            remap[key]?.let { return it }
            val oldScope = StudyStateCodec.progressScope(key) ?: return key
            val oldBankId = oldScope.removePrefix("BANK:")
            val newBankId = remap[oldBankId] ?: return key
            val newScope = if (oldScope.startsWith("BANK:")) "BANK:$newBankId" else newBankId
            return when {
                key == oldScope -> newScope
                key.startsWith("FILTER:$oldScope|") -> key.replaceFirst("FILTER:$oldScope|", "FILTER:$newScope|")
                else -> key.dropLast(oldScope.length) + newScope
            }
        }
        val usedNames = catalog.banks().map { it.groupName to it.name }.toMutableSet()
        val existingGroups = catalog.banks().map { it.groupName }.toSet()
        fun preservesGroup(key: String): Boolean {
            val scope = StudyStateCodec.progressScope(key) ?: return false
            return !scope.startsWith("GROUP:") || scope.removePrefix("GROUP:") !in existingGroups
        }
        val names = mutableMapOf<String, String>()
        val banks = content.banks.map { bank ->
            var name = bank.name; var suffix = 2
            while (!usedNames.add(bank.groupName to name)) { name = "${bank.name}（副本 $suffix）"; suffix++ }
            names[bank.id] = name
            bank.copy(id = remap.getValue(bank.id), name = name)
        }
        return content.copy(banks = banks,
            wrong = content.wrong.map { it.copy(bankId = remap.getValue(it.bankId), bankName = names[it.bankId] ?: it.bankName) },
            favorites = content.favorites.map { it.copy(bankId = remap.getValue(it.bankId), bankName = names[it.bankId] ?: it.bankName) },
            slashed = content.slashed.map { it.copy(bankId = remap.getValue(it.bankId)) },
            records = content.records.map { record -> record.copy(id = UUID.randomUUID().toString(), bankId = record.bankId?.let(remap::get),
                bankName = names[record.bankId] ?: record.bankName, questionResults = record.questionResults.map { result ->
                    result.copy(sourceBankId = result.sourceBankId?.let(remap::get), sourceBankName = names[result.sourceBankId] ?: result.sourceBankName)
                }) },
            progress = content.progress.filterKeys(::preservesGroup).mapKeys { scope(it.key) },
            reciteProgress = content.reciteProgress.filterKeys(::preservesGroup).mapKeys { scope(it.key) },
            activeBankId = content.activeBankId?.let(remap::get))
    }

    private fun allQuestions(content: Content): List<Question> = content.banks.flatMap { it.questions } + content.wrong.map { it.question } +
        content.favorites.map { it.question } + content.records.flatMap { it.questionResults.map { result -> result.question } }

    private fun normalizeImportedQuestion(json: JSONObject): JSONObject {
        val normalized = JSONObject(json.toString())
        val rawType = json.optString("type", "SINGLE")
        val type = com.shiti.quiz.importer.model.QuestionTypeSupport.parseExternalType(rawType)
            ?: throw IllegalArgumentException("题型不受支持。")
        normalized.put("type", type.name)
        fun option(value: Any?, key: String): JSONObject {
            val text = if (value is JSONObject) listOf("text", "value", "content", "label").firstNotNullOfOrNull {
                value.optString(it).takeIf(String::isNotBlank)
            }.orEmpty() else value?.takeUnless { it == JSONObject.NULL }?.toString().orEmpty()
            return JSONObject().put("key", if (value is JSONObject) value.optString("key").ifBlank { key } else key).put("text", text)
        }
        fun normalizeOptionsOn(target: JSONObject, source: JSONObject) {
            when (val options = source.opt("options")) {
                is JSONObject -> target.put("options", JSONArray().apply { options.keys().asSequence().forEach { put(option(options.get(it), it)) } })
                is JSONArray -> target.put("options", JSONArray().apply { repeat(options.length()) { put(option(options.get(it), ('A'.code + it).toChar().toString())) } })
            }
        }
        fun normalizeAnswerOn(target: JSONObject, source: JSONObject, targetType: QuestionType) {
            val answer = listOf("answer", "answers", "correctAnswer", "correctAnswers").firstNotNullOfOrNull { key ->
                source.opt(key)?.takeUnless { it == JSONObject.NULL || it is String && it.isBlank() }
            }
            when (answer) {
                is JSONArray -> target.put("answer", answer)
                is String -> target.put("answer", JSONArray(if (answer.isBlank()) emptyList() else if (targetType in setOf(QuestionType.SHORT, QuestionType.BLANK, QuestionType.READING)) listOf(answer)
                    else answer.split(Regex("[\\s,，;；/|→\\->]+")).filter(String::isNotBlank)))
                is Number, is Boolean -> target.put("answer", JSONArray().put(answer.toString()))
                null -> target.put("answer", JSONArray())
            }
        }
        normalizeOptionsOn(normalized, json)
        normalizeAnswerOn(normalized, json, type)
        if (json.has("subQuestions") && json.optJSONArray("subQuestions") != null) {
            val subs = json.getJSONArray("subQuestions")
            val normalizedSubs = JSONArray()
            for (i in 0 until subs.length()) {
                val sub = subs.optJSONObject(i) ?: throw IllegalArgumentException(
                    "题目“${json.optString("question").take(36)}”的第 ${i + 1} 个子题必须是对象。"
                )
                val subCopy = JSONObject(sub.toString())
                val subType = supportedSubQuestionType(json, sub, i)
                subCopy.put("type", subType.name)
                normalizeOptionsOn(subCopy, sub)
                normalizeAnswerOn(subCopy, sub, subType)
                normalizedSubs.put(subCopy)
            }
            normalized.put("subQuestions", normalizedSubs)
        }
        return normalized
    }

    /**
     * Missing/null type keeps the legacy single-choice convention. An explicit but unknown
     * type must fail instead of being silently downgraded, because the restored question
     * would otherwise be rendered and scored as a different type.
     */
    private fun supportedSubQuestionType(parent: JSONObject, sub: JSONObject, index: Int): QuestionType {
        val raw = if (!sub.has("type") || sub.isNull("type")) "" else sub.optString("type").trim()
        if (raw.isBlank()) return QuestionType.SINGLE
        return QuestionTypeSupport.parseExternalType(raw) ?: throw IllegalArgumentException(
            BackupQuestionTypeError.unsupportedSubQuestion(parent, sub, index, raw)
        )
    }

    private fun validateLearningState(wrong: JSONArray, favorites: JSONArray, records: JSONArray, slashed: JSONArray) {
        fun fields(value: JSONObject, strings: List<String> = emptyList(), integers: List<String> = emptyList(),
            numbers: List<String> = emptyList(), booleans: List<String> = emptyList(), arrays: List<String> = emptyList()) {
            fun present(key: String): Boolean = value.has(key) && !value.isNull(key)
            strings.filter(::present).forEach { require(value.get(it) is String) { "$it 必须是文本。" } }
            integers.filter(::present).forEach { key ->
                val number = value.get(key)
                require(number is Number && number.toDouble().isFinite() && number.toDouble() == number.toLong().toDouble()) { "$key 必须是整数。" }
            }
            numbers.filter(::present).forEach { require(value.get(it) is Number && value.getDouble(it).isFinite()) { "$it 必须是有限数值。" } }
            booleans.filter(::present).forEach { require(value.get(it) is Boolean) { "$it 必须是布尔值。" } }
            arrays.filter(::present).forEach { key -> require(value.optJSONArray(key) != null) { "$key 必须是数组。" }; value.getJSONArray(key).let { array ->
                repeat(array.length()) { require(array.get(it) is String) { "$key 只能包含文本。" } }
            } }
        }
        wrong.objects().forEach { value ->
            fields(value, strings = listOf("bankId", "bankName", "source", "status"), integers = listOf("timestamp", "wrongCount", "rightCount", "reviewRightCount", "streakCorrectCount", "lastWrongAt", "lastCorrectAt", "lastReviewedAt", "nextReviewAt", "reviewLevel"), arrays = listOf("lastAnswer"))
            require(value.optString("bankId").isNotBlank()) { "错题来源题库不能为空。" }
            listOf("wrongCount", "rightCount", "reviewRightCount", "streakCorrectCount").forEach { require(!value.has(it) || value.getInt(it) >= 0) { "错题计数不能为负数。" } }
            require(!value.has("reviewLevel") || value.getInt("reviewLevel") in 0..5) { "复习级别无效。" }
            require(!value.has("status") || value.getString("status") in listOf("未掌握", "复习中", "已掌握")) { "错题状态无效。" }
        }
        favorites.objects().forEach { value -> fields(value, strings = listOf("bankId", "bankName"), integers = listOf("favoritedAt")); require(value.optString("bankId").isNotBlank()) { "收藏来源题库不能为空。" } }
        slashed.objects().forEach { value -> fields(value, strings = listOf("bankId", "questionKey"), integers = listOf("slashedAt")); require(value.optString("bankId").isNotBlank() && value.optString("questionKey").isNotBlank()) { "斩题来源无效。" } }
        records.objects().forEach { value ->
            fields(value, strings = listOf("id", "bankId", "bankName", "source", "title", "scopeType", "scopeName"), integers = listOf("total", "correct", "timestamp", "durationSeconds", "startedAt"), numbers = listOf("earnedScore", "totalScore"), booleans = listOf("autoSubmitted"))
            require(value.optInt("total") >= 0 && value.optInt("correct") in 0..value.optInt("total")) { "学习记录题数无效。" }
            array(value, "questionResults").objects().forEach { result -> fields(result, strings = listOf("answerText", "sourceBankId", "sourceBankName"), numbers = listOf("earnedScore", "maxScore"), booleans = listOf("correct", "autoScored"), arrays = listOf("userAnswer", "userBlankAnswers")) }
        }
    }

    private fun validateQuestion(json: JSONObject) {
        require(json.opt("question") is String) { "题目正文缺失或格式错误。" }
        val rawType = json.optString("type", "SINGLE").trim()
        require(rawType.isBlank() || QuestionTypeSupport.parseExternalType(rawType) != null) { "题型不受支持。" }
        listOf("options", "answer", "images", "blankAnswers", "clozeItems", "subQuestions", "inkStrokes").forEach { key ->
            require(!json.has(key) || json.optJSONArray(key) != null) { "题目 $key 格式错误。" }
        }
        json.optJSONArray("subQuestions")?.let { subs ->
            for (i in 0 until subs.length()) {
                val sub = subs.optJSONObject(i) ?: throw IllegalArgumentException(
                    "题目“${json.optString("question").take(36)}”的第 ${i + 1} 个子题必须是对象。"
                )
                supportedSubQuestionType(json, sub, i)
            }
        }
        val question = QuestionPayloadCodec.decodeJson(json)
        require(InkGeometry.withinLimits(question.inkStrokes)) { "题目笔迹数据损坏或超过限制。" }
        question.score?.let { require(it.isFinite() && it >= 0) { "题目分值无效。" } }
    }

    private fun array(root: JSONObject, key: String): JSONArray = if (!root.has(key)) JSONArray() else root.optJSONArray(key)
        ?: throw IllegalArgumentException("$key 必须是数组。")

    private fun progress(root: JSONObject, key: String): Map<String, Int> = if (!root.has(key)) emptyMap() else root.getJSONObject(key).let { value ->
        value.keys().asSequence().associateWith { scope ->
            require(scope.isNotBlank()) { "顺序进度范围不能为空。" }
            val raw = value.get(scope)
            require(raw is Int || raw is Long) { "顺序进度必须是整数。" }
            val number = (raw as Number).toLong()
            require(number in 0L..Int.MAX_VALUE.toLong()) { "顺序进度超出范围。" }
            number.toInt()
        }
    }

    private fun imageBytes(path: String, allowExternalLocal: Boolean): ByteArray {
        if (path.startsWith("data:")) {
            val matched = Regex("^data:image/(?:png|jpe?g|webp|gif|bmp);base64,([A-Za-z0-9+/=\\s]+)$", RegexOption.IGNORE_CASE).matchEntire(path)
                ?: throw IllegalArgumentException("不支持的图片 data URI。")
            val data = Base64.getDecoder().decode(matched.groupValues[1].replace(Regex("\\s"), ""))
            require(data.size in 1..ENTRY_LIMIT) { "图片数据为空或超过 20 MiB。" }
            return data
        }
        val file = File(path).canonicalFile
        val root = assetRoot.canonicalFile.toPath()
        require((allowExternalLocal || file.toPath().startsWith(root)) && file.isFile && file.length() in 1..ENTRY_LIMIT.toLong()) {
            "备份引用了不可读取的本地图片，请在原设备导出包含图片的 ZIP 备份。"
        }
        return file.readBytes()
    }

    private fun imageExtension(image: QuestionImage): String = File(image.sourceName.ifBlank { image.localPath.substringBefore('?') }).extension.lowercase()
        .takeIf { it in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp") } ?: "png"
    private fun remote(path: String): Boolean = path.startsWith("https://", true) || path.startsWith("http://", true)

    private fun readZip(bytes: ByteArray): Map<String, ByteArray> {
        require(bytes.size <= TOTAL_LIMIT) { "ZIP 备份超过 100 MiB。" }
        fun u16(offset: Int): Int { require(offset >= 0 && offset + 2 <= bytes.size) { "ZIP 已截断。" }; return (bytes[offset].toInt() and 255) or ((bytes[offset + 1].toInt() and 255) shl 8) }
        fun u32(offset: Int): Long = u16(offset).toLong() or (u16(offset + 2).toLong() shl 16)
        val end = (bytes.size - 22 downTo maxOf(0, bytes.size - 65557)).firstOrNull { u32(it) == 0x06054b50L && it + 22 + u16(it + 20) == bytes.size }
            ?: throw IllegalArgumentException("ZIP 中央目录缺失或已截断。")
        require(u16(end + 4) == 0 && u16(end + 6) == 0 && u16(end + 8) == u16(end + 10)) { "不支持分卷 ZIP。" }
        val count = u16(end + 10)
        require(count in 1..ASSET_COUNT_LIMIT + 1) { "ZIP 文件数量超限。" }
        val central = u32(end + 16).toInt()
        require(central.toLong() + u32(end + 12) == end.toLong()) { "ZIP 中央目录边界无效。" }
        var cursor = central
        val names = mutableSetOf<String>()
        val expected = mutableListOf<Triple<String, Long, Long>>()
        repeat(count) {
            require(cursor >= 0 && cursor + 46 <= end && u32(cursor) == 0x02014b50L) { "ZIP 中央目录损坏。" }
            val nameLength = u16(cursor + 28)
            val next = cursor.toLong() + 46 + nameLength + u16(cursor + 30) + u16(cursor + 32)
            require(next <= end && nameLength > 0 && (u16(cursor + 8) and 65) == 0 && u16(cursor + 10) in listOf(0, 8)) { "ZIP 条目不受支持。" }
            val name = String(bytes, cursor + 46, nameLength, Charsets.UTF_8)
            require(name == name.trim() && SafeZipReader.isSafeEntryName(name.removeSuffix("/")) && names.add(name)) { "ZIP 路径不安全或重复。" }
            require(u32(cursor + 24) <= if (name.endsWith(".json", true)) JSON_LIMIT else ENTRY_LIMIT) { "ZIP 条目过大。" }
            val local = u32(cursor + 42).toInt()
            require(local >= 0 && local + 30 <= central && u32(local) == 0x04034b50L && u16(local + 6) == u16(cursor + 8) && u16(local + 8) == u16(cursor + 10)) { "ZIP 本地目录无效。" }
            val dataStart = local.toLong() + 30 + u16(local + 26) + u16(local + 28)
            require(dataStart + u32(cursor + 20) <= central && String(bytes, local + 30, u16(local + 26), Charsets.UTF_8) == name) { "ZIP 本地数据损坏。" }
            expected += Triple(name, u32(cursor + 24), u32(cursor + 16))
            cursor = next.toInt()
        }
        require(cursor == end && expected.sumOf { it.second } <= TOTAL_LIMIT) { "ZIP 总大小或目录损坏。" }
        val entries = linkedMapOf<String, ByteArray>()
        var total = 0L
        ZipInputStream(bytes.inputStream()).use { zip -> expected.forEach { value ->
            val entry = zip.nextEntry ?: throw IllegalArgumentException("ZIP 条目缺失。")
            require(entry.name == value.first) { "ZIP 目录顺序不一致。" }
            val data = SafeZipReader.readEntryBytes(zip, entry, if (entry.name.endsWith(".json", true)) JSON_LIMIT.toLong() else ENTRY_LIMIT.toLong(), TOTAL_LIMIT - total)
            total += data.size; zip.closeEntry()
            require(data.size.toLong() == value.second && entry.crc == value.third) { "ZIP 校验失败。" }
            if (!entry.isDirectory) entries[entry.name] = data
        }; require(zip.nextEntry == null) { "ZIP 存在未索引的数据。" } }
        return entries
    }

    private companion object {
        const val ENTRY_LIMIT = 20 * 1024 * 1024
        const val TOTAL_LIMIT = 100 * 1024 * 1024L
        const val JSON_LIMIT = 150 * 1024 * 1024
        const val ASSET_COUNT_LIMIT = 1000
    }
}
