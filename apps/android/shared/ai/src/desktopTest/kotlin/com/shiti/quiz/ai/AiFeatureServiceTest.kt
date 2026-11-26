package com.shiti.quiz.ai

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.InkPoint
import com.shiti.quiz.importer.model.InkStroke
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.SubQuestion
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

class AiFeatureServiceTest {
    private val service: AiFeatureService = DefaultAiFeatureService()
    private val question = Question(
        id = "q1", number = "1", type = QuestionType.SINGLE, question = "水的化学式是？",
        options = listOf(Option("A", "H2O"), Option("B", "CO2")), answer = listOf("A"),
        analysis = "旧解析", category = "第一章", score = 2.0, source = "原始题库", version = 4,
        tags = listOf("原标签")
    )

    @Test
    fun metadataChangesOnlyPermittedFieldsAndIncludesModelNotice() = runBlocking {
        FakeAiServer("""{"items":[{"questionId":"q1","difficulty":"基础","knowledgePoints":["化学式"],"tags":["化学"],"question":"恶意改题","answer":["B"]}]}""").use { fake ->
            val suggestion = service.suggest(fake.profile, listOf(question), AiEnhancementTask.METADATA).single()
            assertEquals(question, suggestion.original)
            assertEquals(question.copy(difficulty = "基础", knowledgePoints = listOf("化学式"), tags = listOf("化学")), suggestion.proposed)
            assertTrue(suggestion.canApply)
            assertTrue(suggestion.needsReview)
            assertTrue(suggestion.note.contains("fixture-model"))
            assertFalse(fake.requestText.contains("apiKey"))
        }
    }

    @Test
    fun analysisCannotChangeAnswerOrOtherQuestionFields() = runBlocking {
        FakeAiServer("""{"items":[{"questionId":"q1","analysis":"新解析","answer":["B"],"confidence":0.99}]}""").use { fake ->
            val suggestion = service.suggest(fake.profile, listOf(question), AiEnhancementTask.ANALYSIS).single()
            assertEquals(question.copy(analysis = "新解析"), suggestion.proposed)
        }
    }

    @Test
    fun pendingRequestRetainsAnIndependentOriginalSnapshot() = runBlocking {
        val tags = mutableListOf("请求时标签")
        val points = mutableListOf(InkPoint(0.2f, 10f))
        val source = question.copy(tags = tags, inkStrokes = listOf(InkStroke(points = points)))
        FakeAiServer("""{"items":[{"questionId":"q1","analysis":"新解析"}]}""", beforeRespond = {
            tags += "等待期间编辑"
            points += InkPoint(0.8f, 20f)
        }).use { fake ->
            val suggestion = service.suggest(fake.profile, listOf(source), AiEnhancementTask.ANALYSIS).single()
            assertEquals(listOf("请求时标签"), suggestion.original.tags)
            assertEquals(1, suggestion.original.inkStrokes.single().points.size)
            assertNotEquals(source, suggestion.original)
        }
    }

    @Test
    fun unknownAndDuplicateResponseIdsAreRejected() = runBlocking {
        for (items in listOf(
            """[{"questionId":"unknown","analysis":"错题"}]""",
            """[{"questionId":"q1","analysis":"一次"},{"questionId":"q1","analysis":"重复"}]"""
        )) {
            FakeAiServer("""{"items":$items}""").use { fake ->
                assertFailsWith<IllegalStateException> { service.suggest(fake.profile, listOf(question), AiEnhancementTask.ANALYSIS) }
            }
        }
    }

    @Test
    fun hardErrorReviewRemainsVisibleButCannotBeApplied() = runBlocking {
        FakeAiServer("""{"items":[{"questionId":"q1","status":"error","reason":"题干不完整","riskLevel":"hard_error","canApply":true,"suggestedAnswer":["B"]}]}""").use { fake ->
            val suggestion = service.suggest(fake.profile, listOf(question), AiEnhancementTask.REVIEW).single()
            assertFalse(suggestion.canApply)
            assertEquals(question, suggestion.proposed)
            assertTrue(suggestion.note.contains("题干不完整"))
        }
    }

    @Test
    fun reviewRejectsAnAnswerOutsideActualOptions() = runBlocking {
        FakeAiServer("""{"items":[{"questionId":"q1","riskLevel":"needs_confirm","canApply":true,"suggestedAnswer":["Z"]}]}""").use { fake ->
            val suggestion = service.suggest(fake.profile, listOf(question), AiEnhancementTask.REVIEW).single()
            assertFalse(suggestion.canApply)
            assertEquals(question, suggestion.proposed)
            assertTrue(suggestion.note.contains("选项"))
        }
    }

    @Test
    fun reviewPreservesCaseSensitiveSubjectiveAnswer() = runBlocking {
        val subjective = question.copy(type = QuestionType.SHORT, options = emptyList(), answer = emptyList())
        FakeAiServer("""{"items":[{"questionId":"q1","riskLevel":"needs_confirm","canApply":true,"suggestedAnswer":["camelCaseValue"]}]}""").use { fake ->
            val suggestion = service.suggest(fake.profile, listOf(subjective), AiEnhancementTask.REVIEW).single()
            assertTrue(suggestion.canApply)
            assertEquals(listOf("camelCaseValue"), suggestion.proposed.answer)
        }
    }

    @Test
    fun reviewAcceptsJudgeLetterSuggestionAndExistingLetterAnswer() = runBlocking {
        val judge = question.copy(type = QuestionType.JUDGE, options = listOf(Option("A", "正确"), Option("B", "错误")), answer = listOf("A"))
        for ((fields, expected) in listOf(
            JSONObject().put("suggestedAnswer", JSONArray().put("B")) to listOf("错误"),
            JSONObject().put("suggestedAnalysis", "补充判断依据") to listOf("A")
        )) {
            val item = fields.put("questionId", "q1").put("riskLevel", "needs_confirm").put("canApply", true)
            val content = JSONObject().put("items", JSONArray().put(item)).toString()
            FakeAiServer(content).use { fake ->
                val suggestion = service.suggest(fake.profile, listOf(judge), AiEnhancementTask.REVIEW).single()
                assertTrue(suggestion.canApply)
                assertEquals(expected, suggestion.proposed.answer)
            }
        }
    }

    @Test
    fun unsubmittedCoachingDoesNotExposePostAnswerDiagnosis() = runBlocking {
        FakeAiServer("""{"questionId":"q1","hints":["知识点","思路","步骤"],"errorCause":"不能展示的猜测","reviewAdvice":"不能展示的复盘"}""").use { fake ->
            val result = service.coach(fake.profile, question)
            assertEquals("", result.errorCause)
            assertEquals("", result.reviewAdvice)
            val payload = JSONObject(fake.requestText).getJSONArray("messages").getJSONObject(1).getString("content")
            assertFalse(JSONObject(payload).getBoolean("hasSubmittedAnswer"))
        }
    }

    @Test
    fun coachingRequiresThreeHintsAndMarksPossibleErrorCause(): Unit = runBlocking {
        FakeAiServer("""{"questionId":"q1","hints":["先看元素组成","回忆氢氧比例","比对选项中的下标"],"errorCause":"可能混淆二氧化碳与水","reviewAdvice":"复习常见化学式","needsReview":false,"warning":""}""").use { fake ->
            val result = service.coach(fake.profile, question, listOf("B"))
            assertEquals(3, result.hints.size)
            assertTrue(result.errorCause.contains("可能"))
            assertTrue(result.warning.contains("fixture-model"))
            assertTrue(result.needsReview)
        }
        FakeAiServer("""{"questionId":"q1","hints":["缺少层级"],"errorCause":"","reviewAdvice":"复习"}""").use { fake ->
            assertFailsWith<IllegalStateException> { service.coach(fake.profile, question) }
        }
    }

    @Test
    fun variantsHaveNewIdsAndDraftStatusWithoutMutatingOriginal() = runBlocking {
        FakeAiServer("""{"questions":[{"id":"q1","type":"single","question":"二氧化碳的化学式是？","options":[{"key":"A","text":"CO2"},{"key":"B","text":"H2O"}],"answer":["A"],"analysis":"由碳氧组成"}]}""").use { fake ->
            val variant = service.variants(fake.profile, question, 1).single()
            assertNotEquals(question.id, variant.id)
            assertEquals("draft", variant.reviewStatus)
            assertTrue(variant.warnings.any { it.contains("AI") })
            assertEquals(1, variant.version)
            assertEquals(4, question.version)
        }
    }

    @Test
    fun invalidVariantAnswerIsRejectedInsteadOfQuietlyDropped(): Unit = runBlocking {
        FakeAiServer("""{"questions":[{"type":"single","question":"变式题","options":[{"key":"A","text":"甲"},{"key":"B","text":"乙"}],"answer":["H"],"analysis":"解析"}]}""").use { fake ->
            assertFailsWith<IllegalStateException> { service.variants(fake.profile, question, 1) }
        }
    }

    @Test
    fun variantOptionsAfterHRemainValid() = runBlocking {
        FakeAiServer("""{"questions":[{"type":"single","question":"选择扩展选项","options":[{"key":"A","text":"甲"},{"key":"I","text":"乙"}],"answer":["I"],"analysis":"应选择乙"}]}""").use { fake ->
            assertEquals(listOf("I"), service.variants(fake.profile, question, 1).single().answer)
        }
    }

    @Test
    fun missingPerBlankAnswersAreRejected(): Unit = runBlocking {
        FakeAiServer("""{"questions":[{"type":"blank","question":"水由___和___组成","answer":["氢；氧"],"analysis":"水由氢氧组成"}]}""").use { fake ->
            assertFailsWith<IllegalStateException> { service.variants(fake.profile, question, 1) }
        }
    }

    @Test
    fun incompleteImageAndClozeContextAreRejectedBeforeSending() = runBlocking {
        val profile = AiProfile("http://127.0.0.1:1", "", "fixture-model")
        for (unsupported in listOf(question.copy(images = listOf(QuestionImage(localPath = "/not-read.png"))), question.copy(type = QuestionType.CLOZE))) {
            val error = assertFailsWith<IllegalStateException> { service.coach(profile, unsupported) }
            assertTrue(error.message.orEmpty().contains("图片") || error.message.orEmpty().contains("完形"))
        }
    }

    @Test
    fun mixedSupportedAndImageQuestionsProduceIndependentResults() = runBlocking {
        val imageQuestion = question.copy(id = "with-image", images = listOf(QuestionImage(localPath = "/diagram.png")))
        FakeAiServer("""{"items":[{"questionId":"q1","analysis":"仅针对文字题的新解析"}]}""").use { fake ->
            val results = service.suggest(fake.profile, listOf(imageQuestion, question), AiEnhancementTask.ANALYSIS)
            assertEquals(listOf("with-image", "q1"), results.map { it.original.id })
            assertFalse(results.first().canApply)
            assertEquals(imageQuestion, results.first().proposed)
            assertTrue(results.first().note.contains("图片"))
            assertTrue(results.last().canApply)
            assertEquals("仅针对文字题的新解析", results.last().proposed.analysis)
            val payload = JSONObject(JSONObject(fake.requestText).getJSONArray("messages").getJSONObject(1).getString("content"))
            assertEquals(1, payload.getJSONArray("questions").length())
            assertEquals("q1", payload.getJSONArray("questions").getJSONObject(0).getString("questionId"))
        }
    }

    @Test
    fun truncatedCompletionIsRejectedEvenWhenItsJsonLooksComplete() = runBlocking {
        FakeAiServer("""{"items":[{"questionId":"q1","analysis":"看似完整"}]}""", finishReason = "length").use { fake ->
            val error = assertFailsWith<IllegalStateException> { service.suggest(fake.profile, listOf(question), AiEnhancementTask.ANALYSIS) }
            assertTrue(error.message.orEmpty().contains("截断"))
        }
    }

    @Test
    fun plainTextFollowUpPreservesDraftAndDoesNotRetry() = runBlocking {
        FakeAiServer("因为水由氢和氧组成，CO2 是二氧化碳。").use { fake ->
            val initial = AiSingleQuestionAnalysis("q1", "A", true, "当前草稿", "MEDIUM", false, "")
            val result = service.followUp(fake.profile, question, listOf("B"), initial, "当前草稿", emptyList(), "为什么 B 错？")
            assertTrue(result.reply.contains("二氧化碳"))
            assertEquals("当前草稿", result.revisedAnalysis)
            assertTrue(result.needsReview)
            assertEquals(1, fake.requestCount)
        }
    }

    @Test
    fun httpFailureShowsStatusWithoutRepeatedRequests() = runBlocking {
        FakeAiServer("限流", status = 429).use { fake ->
            val error = assertFailsWith<IllegalStateException> { service.testConnection(fake.profile) }
            assertTrue(error.message.orEmpty().contains("429"))
            assertEquals(1, fake.requestCount)
        }
    }

    @Test
    fun singleQuestionRejectsAnotherQuestionId() = runBlocking {
        FakeAiServer("""{"questionId":"other","suggestedAnswer":"B","analysis":"其他题目的解析"}""").use { fake ->
            val error = assertFailsWith<IllegalStateException> { service.analyze(fake.profile, question) }
            assertTrue(error.message.orEmpty().contains("其他题目"))
        }
    }

    @Test
    fun cancellationClosesActualHttpCall() = runBlocking {
        val accepted = CountDownLatch(1)
        val disconnected = CountDownLatch(1)
        val socketServer = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val executor = Executors.newSingleThreadExecutor()
        executor.submit {
            runCatching {
                socketServer.accept().use { socket ->
                    socket.soTimeout = 5000
                    val input = socket.getInputStream()
                    val header = StringBuilder()
                    while (!header.endsWith("\r\n\r\n")) header.append(input.read().toChar())
                    val size = Regex("Content-Length: (\\d+)", RegexOption.IGNORE_CASE).find(header)?.groupValues?.get(1)?.toInt() ?: 0
                    var remaining = size
                    while (remaining > 0) { val amount = input.read(ByteArray(remaining)); if (amount < 0) break; remaining -= amount }
                    accepted.countDown()
                    if (input.read() == -1) disconnected.countDown()
                }
            }
        }
        try {
            val job = launch { service.analyze(AiProfile("http://127.0.0.1:${socketServer.localPort}", "", "fixture-model"), question) }
            assertTrue(withContext(Dispatchers.IO) { accepted.await(4, TimeUnit.SECONDS) })
            withTimeout(2000) { job.cancelAndJoin() }
            assertTrue(withContext(Dispatchers.IO) { disconnected.await(2, TimeUnit.SECONDS) }, "取消必须关闭真实连接")
        } finally {
            socketServer.close()
            executor.shutdownNow()
        }
    }

    @Test
    fun recognizeQuestionsParsesClozeAndExtendedQuestionTypes() = runBlocking {
        val aiPayload = JSONObject().put(
            "questions",
            JSONArray()
                .put(
                    JSONObject()
                        .put("type", "cloze")
                        .put("question", "Cloze (1) ___ text")
                        .put(
                            "clozeItems",
                            JSONArray().put(
                                JSONObject()
                                    .put("number", 1)
                                    .put("answer", "B")
                                    .put(
                                        "options",
                                        JSONArray()
                                            .put(JSONObject().put("key", "A").put("text", "go"))
                                            .put(JSONObject().put("key", "B").put("text", "goes"))
                                    )
                            )
                        )
                )
                .put(
                    JSONObject()
                        .put("type", "ordering")
                        .put("question", "排序")
                        .put(
                            "options",
                            JSONArray()
                                .put(JSONObject().put("key", "A").put("text", "甲"))
                                .put(JSONObject().put("key", "B").put("text", "乙"))
                                .put(JSONObject().put("key", "C").put("text", "丙"))
                        )
                        .put("answer", JSONArray().put("C").put("A").put("B"))
                )
                .put(
                    JSONObject()
                        .put("type", "reading")
                        .put("question", "短文材料")
                        .put(
                            "subQuestions",
                            JSONArray().put(
                                JSONObject()
                                    .put("number", "1")
                                    .put("type", "indefinite")
                                    .put("question", "不定项小题")
                                    .put(
                                        "options",
                                        JSONArray()
                                            .put(JSONObject().put("key", "A").put("text", "一"))
                                            .put(JSONObject().put("key", "B").put("text", "二"))
                                            .put(JSONObject().put("key", "C").put("text", "三"))
                                    )
                                    .put("answer", JSONArray().put("A").put("C"))
                            )
                        )
                )
        ).toString()

        FakeAiServer(aiPayload).use { fake ->
            val recognized = ShitiAiClient.recognizeQuestions(
                apiBaseUrl = fake.profile.apiBaseUrl,
                apiKey = "test-key",
                modelName = fake.profile.modelName,
                rawText = "原始文本"
            ).questions
            assertEquals(listOf(QuestionType.CLOZE, QuestionType.ORDERING, QuestionType.READING), recognized.map { it.type })
            assertEquals(listOf("B"), recognized[0].clozeItems.map { it.answer })
            assertEquals(listOf("C", "A", "B"), recognized[1].answer)
            assertEquals(QuestionType.INDEFINITE, recognized[2].subQuestions.single().type)
            assertEquals(listOf("A", "C"), recognized[2].subQuestions.single().answer)
        }
    }

    @Test
    fun readingQuestionsKeepSubQuestionsAcrossAiReviewAndVariants() = runBlocking {
        val reading = Question(
            id = "r1",
            number = "1",
            type = QuestionType.READING,
            question = "阅读原文",
            subQuestions = listOf(
                SubQuestion(
                    id = "s1",
                    number = "1",
                    type = QuestionType.SINGLE,
                    question = "小题题干",
                    options = listOf(Option("A", "甲"), Option("B", "乙")),
                    answer = listOf("A")
                )
            ),
            answer = listOf("A")
        )
        FakeAiServer("""{"items":[{"questionId":"r1","analysis":"材料整体解析"}]}""").use { fake ->
            val suggestion = service.suggest(fake.profile, listOf(reading), AiEnhancementTask.ANALYSIS).single()
            assertEquals(reading.subQuestions, suggestion.proposed.subQuestions)
            assertTrue(fake.requestText.contains("subQuestions"))
        }
    }

    private class FakeAiServer(
        content: String,
        finishReason: String = "stop",
        status: Int = 200,
        beforeRespond: (() -> Unit)? = null
    ) : AutoCloseable {
        @Volatile var requestText: String = ""
        @Volatile var requestCount: Int = 0
        private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val profile = AiProfile("http://127.0.0.1:${server.address.port}", "", "fixture-model")
        init {
            server.createContext("/") { exchange ->
                requestText = exchange.requestBody.use { it.readBytes().toString(Charsets.UTF_8) }
                requestCount++
                beforeRespond?.invoke()
                val body = JSONObject().put("choices", JSONArray().put(JSONObject()
                    .put("finish_reason", finishReason)
                    .put("message", JSONObject().put("content", content)))).toString().toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(status, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            server.start()
        }
        override fun close() { server.stop(0) }
    }
}
