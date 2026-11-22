package com.shiti.quiz.data

import kotlin.test.Test
import kotlin.test.assertEquals

class DataMarkerTest {
    @Test
    fun backupSchemaIsVersioned() {
        assertEquals(1, DataMarker.BACKUP_SCHEMA_VERSION)
    }
}
