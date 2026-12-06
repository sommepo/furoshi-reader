package moe.antimony.hoshi.features.statistics

import java.time.LocalDate
import java.time.LocalDateTime
import moe.antimony.hoshi.epub.Bookmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyTrackerSyncTest {
    @Test
    fun normalizeBookSyncKeyMatchesAcrossDevices() {
        assertEquals("ようこそ実力至上主義の教室へ 3年生編1", normalizeBookSyncKey("ようこそ実力至上主義の教室へ　3年生編1"))
        assertEquals("nhkにようこそ!", normalizeBookSyncKey("  NHKにようこそ! "))
    }

    @Test
    fun shouldApplyRemoteProgressOnlyWhenNewerAndFromAnotherDevice() {
        val nowMs = 1_796_500_000_000L
        val olderApple = unixMillisToAppleSeconds(nowMs - 60_000L)
        val newerApple = unixMillisToAppleSeconds(nowMs + 60_000L)
        val remote = RemoteBookProgress(
            syncKey = "nhk",
            chapterIndex = 3,
            progress = 0.5,
            characterCount = 4200,
            inChapterChars = 3200,
            highWaterInChapterChars = 3200,
            updatedAtMillis = nowMs,
            device = "SM-F966B",
            installId = "fold8install0001",
        )
        // Same device should not re-apply its own remote entry.
        assertFalse(shouldApplyRemoteProgress(Bookmark(1, 0.1, 500, olderApple), remote, "fold8install0001"))
        // Another device with older bookmark should apply remote progress.
        assertTrue(shouldApplyRemoteProgress(Bookmark(1, 0.1, 500, olderApple), remote, "padproinstall002"))
        // Another device with no local bookmark should apply remote progress.
        assertTrue(shouldApplyRemoteProgress(null, remote, "padproinstall002"))
        // Another device with newer local bookmark should NOT overwrite with older remote.
        assertFalse(shouldApplyRemoteProgress(Bookmark(4, 0.2, 5100, newerApple), remote, "padproinstall002"))
    }

    @Test
    fun readingDayUsesFourAmBoundary() {
        assertEquals(LocalDate.of(2026, 11, 29), readingDayFor(LocalDateTime.of(2026, 11, 30, 3, 59)))
        assertEquals(LocalDate.of(2026, 11, 30), readingDayFor(LocalDateTime.of(2026, 11, 30, 4, 0)))
        assertEquals(LocalDate.of(2026, 11, 30), readingDayFor(LocalDateTime.of(2026, 11, 30, 21, 15)))
    }

    @Test
    fun mergeAndSerializeSaveSyncStatsMatchesReaderInfoSchema() {
        var record = SaveSyncStatsRecord()
        record = mergeSaveSyncRecord(record, "2026-11-30", "book-nhk", "NHKにようこそ!", 3200, 600_000L)
        record = mergeSaveSyncRecord(record, "2026-11-30", "book-nhk", "NHKにようこそ!", 800, 120_000L)
        record = mergeSaveSyncRecord(record, "2026-11-30", "book-sc", "生徒会の一存", 6500, 0L)

        assertEquals(2, record.days.size)
        val nhk = record.days.first { it.game == "book-nhk" }
        assertEquals(4000, nhk.chars)
        assertEquals(720_000L, nhk.activeMs)
        assertEquals(2, nhk.sessions)

        val payload = buildSaveSyncStatsPayload(record, deviceName = "Galaxy Z Fold8", sentMillis = 123456789L)
        assertTrue(payload.contains("\"app\":\"furoshi-reader\""))
        assertTrue(payload.contains("\"platform\":\"android\""))
        assertTrue(payload.contains("\"active_ms\":720000"))
        assertTrue(payload.contains("\"NHKにようこそ!\""))
    }
}
