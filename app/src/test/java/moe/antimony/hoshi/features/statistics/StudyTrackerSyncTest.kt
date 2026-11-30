package moe.antimony.hoshi.features.statistics

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyTrackerSyncTest {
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
