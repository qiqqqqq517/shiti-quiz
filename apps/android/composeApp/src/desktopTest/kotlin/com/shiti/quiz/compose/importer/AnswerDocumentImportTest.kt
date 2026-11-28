package com.shiti.quiz.compose.importer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AnswerDocumentImportTest {
    @Test fun aReadableAnswerDocumentKeepsItsText() {
        assertEquals("1. A\n2. B", decodeAnswerDocument("1. A\n2. B".toByteArray(), "answers.txt"))
    }

    @Test fun emptyAndUnreadableDocumentsCannotBeReportedAsLoaded() {
        assertFailsWith<IllegalArgumentException> { decodeAnswerDocument(ByteArray(0), "empty.txt") }
        assertFailsWith<IllegalArgumentException> { decodeAnswerDocument(byteArrayOf(1, 2, 3), "answers.docx") }
        assertFailsWith<IllegalArgumentException> { decodeAnswerDocument("%PDF-1.7 invalid".toByteArray(), "scan.pdf") }
    }
}
