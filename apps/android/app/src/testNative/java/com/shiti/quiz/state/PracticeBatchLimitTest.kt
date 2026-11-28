package com.shiti.quiz.state

import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PracticeBatchLimitTest {
    private val repository = QuizRepository
    private val context get() = RuntimeEnvironment.getApplication()

    @Before fun before() {
        repository.resetForTesting()
        repository.init(context)
    }

    @After fun after() {
        repository.setPreferredPracticeBatchSize(context, "10", 10)
        repository.resetForTesting()
    }

    @Test fun customSettingIsBoundedWhenSavedAndAfterRestart() {
        repository.setPreferredPracticeBatchSize(context, "custom", 99_999_999)
        assertEquals(999, repository.preferredPracticeBatchCustomSize)
        assertEquals(999, repository.preferredPracticeBatchGroupSize())
        repository.resetForTesting()
        repository.init(context)
        assertEquals(999, repository.preferredPracticeBatchCustomSize)
        assertEquals(999, repository.preferredPracticeBatchGroupSize())
    }

    @Test fun legacyStoredSettingIsBoundedDuringInitialization() {
        val storage = com.shiti.quiz.data.AndroidQuizStorage.open(context)
        storage.saveSettings(mapOf("practice_preferred_batch_size_mode" to "custom",
            "practice_preferred_batch_custom_size" to "99999999"))
        org.junit.Assert.assertTrue(storage.flush())
        repository.resetForTesting()
        repository.init(context)
        assertEquals(999, repository.preferredPracticeBatchCustomSize)
        assertEquals(999, repository.preferredPracticeBatchGroupSize())
    }

    @Test fun rememberSettingsAndDirectResolutionShareTheProductBound() {
        repository.rememberPracticeSettings(context, batchSizeMode = "custom", customBatchSize = 1001)
        assertEquals(999, repository.preferredPracticeBatchCustomSize)
        assertEquals(999, repository.resolvePracticeBatchGroupSize("custom", Int.MAX_VALUE))
        assertEquals(1, repository.resolvePracticeBatchGroupSize("custom", 0))
        assertEquals(20, repository.resolvePracticeBatchGroupSize("20", Int.MAX_VALUE))
    }

    @Test fun directQueueConstructionBoundsBeforeAllocatingAndAllowsTheMaximum() {
        val item = PracticeQuestionSource("b", "bank", "group", Question(
            id = "q", type = QuestionType.SINGLE, question = "bounded", answer = listOf("A")))
        fun queue(size: Int, mode: String = QuizRepository.PRACTICE_MODE_BATCH) = NativeRandomPracticeQueue(
            listOf(item), setOf(QuestionType.SINGLE), mode, size, emptySet(), seed = 1L)
        // 1001 is deliberately small: this RED never allocates the unbounded reported value.
        assertEquals(999, queue(1001).initialItems.size)
        assertEquals(999, queue(999).initialItems.size)
        assertEquals(1, queue(0).initialItems.size)
        assertEquals(1, queue(Int.MAX_VALUE, QuizRepository.PRACTICE_MODE_INSTANT).initialItems.size)
    }
}
