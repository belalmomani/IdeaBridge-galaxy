package com.ideabridge.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupReminderTest {
    private val day = BackupReminder.DAY_MS
    private val now = 100 * day

    @Test fun neverBackedUpWithEnoughNotesShowsTheReminder() {
        assertTrue(BackupReminder.shouldShow(noteCount = 5, lastBackupAt = 0, snoozeUntil = 0, now = now))
    }

    @Test fun fewNotesDoNotNag() {
        assertFalse(BackupReminder.shouldShow(4, 0, 0, now))
    }

    @Test fun aRecentBackupHidesTheReminderUntilAWeekPasses() {
        assertFalse(BackupReminder.shouldShow(50, now - 6 * day, 0, now))
        assertTrue(BackupReminder.shouldShow(50, now - 7 * day, 0, now))
    }

    @Test fun snoozeHidesTheReminderUntilItExpires() {
        assertFalse(BackupReminder.shouldShow(50, 0, now + 1, now))
        assertTrue(BackupReminder.shouldShow(50, 0, now, now))
    }

    @Test fun daysSinceHandlesNeverAndPast() {
        assertNull(BackupReminder.daysSince(0, now))
        assertEquals(12, BackupReminder.daysSince(now - 12 * day - 5, now))
        assertEquals(0, BackupReminder.daysSince(now + day, now))
    }
}
