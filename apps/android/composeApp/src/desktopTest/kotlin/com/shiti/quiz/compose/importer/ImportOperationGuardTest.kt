package com.shiti.quiz.compose.importer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ImportOperationGuardTest {
    @Test fun anOldResponseCannotOverwriteAChangedDraft() {
        val guard = ImportOperationGuard()
        var draft = "原题"
        val request = assertNotNull(guard.begin())
        draft = "人工更正"
        guard.invalidate()
        assertFalse(guard.applyIfCurrent(request) { draft = "旧 AI 结果" })
        assertEquals("人工更正", draft)
        assertTrue(guard.finish(request))
    }

    @Test fun aCurrentResponseIsAppliedAndOnlyOneOperationMayRun() {
        val guard = ImportOperationGuard()
        val request = assertNotNull(guard.begin())
        assertNull(guard.begin())
        var applied = 0
        assertTrue(guard.applyIfCurrent(request) { applied++ })
        assertEquals(1, applied)
        assertTrue(guard.finish(request))
        assertNotNull(guard.begin())
        assertFalse(guard.finish(request), "旧请求不能结束后来的任务")
    }

    @Test fun closingTheWorkspaceInvalidatesItsResponseAndPreventsNewRequests() {
        val guard = ImportOperationGuard()
        val request = assertNotNull(guard.begin())
        guard.close()
        var applied = false
        assertFalse(guard.applyIfCurrent(request) { applied = true })
        assertFalse(applied)
        assertNull(guard.begin())
    }

    @Test fun replacingInputInvalidatesTheOldResultEvenWhenTextLooksTheSameAgain() {
        val guard = ImportOperationGuard()
        val request = assertNotNull(guard.begin())
        guard.invalidate()
        guard.invalidate()
        assertFalse(guard.applyIfCurrent(request) { error("过期结果不能回填") })
        assertTrue(guard.finish(request))
        val next = assertNotNull(guard.begin())
        assertTrue(guard.applyIfCurrent(next) {})
    }
}
