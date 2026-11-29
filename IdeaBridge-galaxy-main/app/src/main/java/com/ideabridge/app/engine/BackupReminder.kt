package com.ideabridge.app.engine

/** متى يظهر تنبيه «صدّر نسخة احتياطية». منطق بحت قابل للاختبار على JVM. */
object BackupReminder {
    const val DAY_MS = 24L * 60 * 60 * 1000
    const val INTERVAL_MS = 7 * DAY_MS
    const val SNOOZE_MS = 3 * DAY_MS
    const val MIN_NOTES = 5

    /**
     * يظهر التنبيه إذا كان لديك ما يستحق الحماية (5 ملاحظات فأكثر)، ولم تُصدَّر نسخة منذ أسبوع أو أكثر
     * (أو لم تُصدَّر قط)، ولم تؤجّله.
     */
    fun shouldShow(noteCount: Int, lastBackupAt: Long, snoozeUntil: Long, now: Long): Boolean =
        noteCount >= MIN_NOTES &&
            now >= snoozeUntil &&
            (lastBackupAt <= 0L || now - lastBackupAt >= INTERVAL_MS)

    /** عدد الأيام منذ آخر نسخة، أو null إن لم تُصدَّر قط. */
    fun daysSince(lastBackupAt: Long, now: Long): Int? =
        if (lastBackupAt <= 0L) null else ((now - lastBackupAt) / DAY_MS).toInt().coerceAtLeast(0)
}
