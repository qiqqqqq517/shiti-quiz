package com.shiti.quiz.compose.platform.cloud

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopAutoBackupScheduleTest {
    @Test fun dailyWeeklyAndDisabledIntervalsRespectTheLastSuccessfulBackup() {
        val now = 1_800_000_000_000L
        assertTrue(desktopAutoBackupDue(1, now, now - 86_400_000L, 0))
        assertFalse(desktopAutoBackupDue(7, now, now - 86_400_000L, 0))
        assertTrue(desktopAutoBackupDue(7, now, now - 7 * 86_400_000L, 0))
        assertFalse(desktopAutoBackupDue(0, now, 0, 0))
    }

    @Test fun retriesAreThrottledAndFutureTimestampsCannotTriggerDuplicateBackups() {
        val now = 1_800_000_000_000L
        assertFalse(desktopAutoBackupDue(1, now, 0, now - 29 * 60_000L))
        assertTrue(desktopAutoBackupDue(1, now, 0, now - 30 * 60_000L))
        assertFalse(desktopAutoBackupDue(1, now, now + 1, 0))
        assertFalse(desktopAutoBackupDue(1, now, 0, now + 1))
    }
}
