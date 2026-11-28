package com.shiti.quiz.compose.platform.cloud

/** Daily/weekly backups share manual successes; failed attempts wait at least thirty minutes. */
internal fun desktopAutoBackupDue(days: Int, now: Long, lastSuccess: Long, lastAttempt: Long): Boolean {
    if (days !in listOf(1, 7) || now < 0 || lastSuccess > now || lastAttempt > now) return false
    return now - lastSuccess.coerceAtLeast(0L) >= days * 86_400_000L &&
        now - lastAttempt.coerceAtLeast(0L) >= 30 * 60_000L
}
