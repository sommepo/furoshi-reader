package moe.antimony.hoshi.features.audiobooks

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GrammarHeatmapTest {
    @Test
    fun parseStudyScheduleReadsDaysAndEarnedFromGrammarLibraryPayload() {
        val today = LocalDate.of(2026, 11, 26)
        val payload = """
            {
              "date": "2026-11-26",
              "day": { "date": "2026-11-26", "done": false, "offered": ["142", "143"] },
              "days": {
                "2026-11-24": { "done": true, "offered": ["140", "141"] },
                "2026-11-25": { "done": true, "offered": ["142"] }
              },
              "earned": {
                "144": "2026-11-25"
              }
            }
        """.trimIndent()

        val snapshot = parseStudySchedule(payload, today)

        assertEquals(listOf("142", "143"), snapshot.todayIds)
        assertEquals(listOf("140", "141"), snapshot.days[LocalDate.of(2026, 11, 24)]?.ids)
        assertEquals(listOf("142", "144"), snapshot.days[LocalDate.of(2026, 11, 25)]?.ids)
        assertEquals(listOf("142", "143"), snapshot.days[today]?.ids)
    }

    @Test
    fun dayListeningStatusDistinguishesToListenPartialAndAllListened() {
        val first = AudiobookSearchResult("b1", "Book", AudiobookLibraryChapter("142 〜わりに", 0), false)
        val second = AudiobookSearchResult("b1", "Book", AudiobookLibraryChapter("143 〜くせに", 100), false)
        val chapters = StudyListChapters(chapters = listOf(first, second))

        assertEquals(
            GrammarDayListeningStatus.ToListen,
            grammarDayListeningStatus(chapters, emptySet()),
        )
        assertEquals(
            GrammarDayListeningStatus.Partial,
            grammarDayListeningStatus(chapters, setOf(audiobookChapterListenKey(first))),
        )
        assertEquals(
            GrammarDayListeningStatus.AllListened,
            grammarDayListeningStatus(
                chapters,
                setOf(audiobookChapterListenKey(first), audiobookChapterListenKey(second)),
            ),
        )
    }

    @Test
    fun heatmapWeeksEndOnTodayWithoutFutureDates() {
        val today = LocalDate.of(2026, 11, 26)
        val weeks = grammarHeatmapWeeks(today = today, weekCount = 4)
        assertEquals(4, weeks.size)
        assertTrue(weeks.flatten().filterNotNull().none { it.isAfter(today) })
        assertTrue(weeks.last().contains(today))
    }

    @Test
    fun grammarAudioQueueChainsAndClears() {
        val a = AudiobookOpenRequest("b1", 0)
        val b = AudiobookOpenRequest("b1", 100)
        assertEquals(a, GrammarAudioQueue.start(listOf(a, b)))
        assertEquals(listOf(b), GrammarAudioQueue.remaining.value)
        assertEquals(b, GrammarAudioQueue.popNext())
        assertTrue(GrammarAudioQueue.remaining.value.isEmpty())
        GrammarAudioQueue.clear()
    }
}
