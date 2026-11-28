package com.shiti.quiz.state

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.Rule
import com.shiti.quiz.security.TestKeystoreRule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class CloudRestoreJvmTest {
    @get:Rule val keystore = TestKeystoreRule()
    @Test fun isolatedCloudRestoreSafetyCases() {
        assertEquals(15, QuizRepositoryCloudRestoreSafetyTest(RuntimeEnvironment.getApplication()).runAll())
    }

    @Test fun reportsEachSafetyCaseToTheInstrumentationObserver() {
        val started = mutableListOf<Triple<String, Int, Int>>()
        val finished = mutableListOf<Triple<String, Int, Int>>()
        val failures = mutableListOf<Throwable?>()
        val count = QuizRepositoryCloudRestoreSafetyTest(RuntimeEnvironment.getApplication()).runAll(
            onCaseStarted = { name, index, total -> started.add(Triple(name, index, total)) },
            onCaseFinished = { name, index, total, failure ->
                finished.add(Triple(name, index, total))
                failures.add(failure)
            }
        )
        assertEquals(15, count)
        assertEquals(count, started.size)
        assertEquals(started, finished)
        assertEquals(count, started.map { it.first }.toSet().size)
        assertEquals((1..count).toList(), started.map { it.second })
        assertEquals(setOf(count), started.map { it.third }.toSet())
        assertEquals(List<Throwable?>(count) { null }, failures)
    }

    @Test fun completeJsonLargerThanImageEntryLimitIsAccepted() {
        val bytes = ("{\"schemaVersion\":3,\"banks\":[]}" + " ".repeat(21 * 1024 * 1024)).toByteArray()
        assertEquals(0, QuizRepository.previewBackupBytes(bytes).bankCount)
    }
}
