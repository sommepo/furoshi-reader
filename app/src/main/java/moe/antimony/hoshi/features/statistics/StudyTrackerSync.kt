package moe.antimony.hoshi.features.statistics

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.antimony.hoshi.di.IoDispatcher
import moe.antimony.hoshi.epub.ReadingSession
import moe.antimony.hoshi.epub.ReadingSessions
import moe.antimony.hoshi.features.jiten.BookJitenStore
import moe.antimony.hoshi.features.sync.Timestamped

private val Context.studyTrackerSyncDataStore by preferencesDataStore(name = "furoshi-study-tracker-sync")

data class StudyTrackerCatchUpResult(
    val deltaChars: Int,
    val pushedToTracker: Boolean,
    val localCatchUpSession: ReadingSessions?,
)

@Singleton
class StudyTrackerSyncRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val jitenStore: BookJitenStore,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val dataStore: DataStore<Preferences> = context.studyTrackerSyncDataStore
    private val json = Json { ignoreUnknownKeys = true }

    val lastLoggedInChapterCharsByBook: Flow<Map<String, Int>> = dataStore.data.map { prefs ->
        val raw = prefs[KEY_HIGH_WATER_JSON].orEmpty()
        if (raw.isBlank()) emptyMap()
        else runCatching { json.decodeFromString<Map<String, Int>>(raw) }.getOrDefault(emptyMap())
    }

    /**
     * Computes unread in-chapter character delta for [bookId] even when the reader timer is paused,
     * builds a local catch-up [ReadingSession] when [includeLocalCatchUp] is true, and pushes the
     * in-chapter progress to Japanese-Study-Tracker if a tracker URL is configured.
     */
    suspend fun syncInChapterProgress(
        bookId: String,
        bookTitle: String,
        inChapterChars: Int,
        trackedSeconds: Double = 0.0,
        includeLocalCatchUp: Boolean = true,
        today: LocalDate = LocalDate.now(),
    ): StudyTrackerCatchUpResult = withContext(ioDispatcher) {
        val currentChars = inChapterChars.coerceAtLeast(0)
        val highWaterMap = lastLoggedInChapterCharsByBook.first()
        val previousChars = highWaterMap[bookId] ?: 0
        val deltaChars = (currentChars - previousChars).coerceAtLeast(0)
        if (deltaChars <= 0) {
            return@withContext StudyTrackerCatchUpResult(
                deltaChars = 0,
                pushedToTracker = false,
                localCatchUpSession = null,
            )
        }

        val now = System.currentTimeMillis()
        val localSession = if (includeLocalCatchUp) {
            val id = "CATCHUP-${UUID.randomUUID().toString().uppercase()}"
            val session = ReadingSession(
                startedAt = now,
                endedAt = now,
                charactersRead = deltaChars,
                readingTime = trackedSeconds.coerceAtLeast(0.0),
            )
            mapOf(id to Timestamped<ReadingSession?>(now, session))
        } else {
            null
        }

        dataStore.edit { prefs ->
            val current = prefs[KEY_HIGH_WATER_JSON]?.let {
                runCatching { json.decodeFromString<Map<String, Int>>(it) }.getOrNull()
            }.orEmpty()
            prefs[KEY_HIGH_WATER_JSON] = json.encodeToString(current + (bookId to currentChars))
        }

        val trackerUrl = jitenStore.studyTrackerUrl.first().trim().trimEnd('/')
        val pushed = if (trackerUrl.isNotBlank()) {
            runCatching {
                pushQuickAddToTracker(
                    trackerBaseUrl = trackerUrl,
                    date = today,
                    bookId = bookId,
                    bookTitle = bookTitle,
                    deltaChars = deltaChars,
                    minutes = (trackedSeconds / 60.0).coerceAtLeast(0.0),
                    totalInChapterChars = currentChars,
                )
            }.onFailure { err ->
                Log.w("StudyTrackerSync", "Failed to push reading catch-up to $trackerUrl", err)
            }.isSuccess
        } else {
            false
        }

        StudyTrackerCatchUpResult(
            deltaChars = deltaChars,
            pushedToTracker = pushed,
            localCatchUpSession = localSession,
        )
    }

    suspend fun resetBookHighWater(bookId: String) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_HIGH_WATER_JSON]?.let {
                runCatching { json.decodeFromString<Map<String, Int>>(it) }.getOrNull()
            }.orEmpty()
            prefs[KEY_HIGH_WATER_JSON] = json.encodeToString(current - bookId)
        }
    }

    internal fun buildQuickAddPayload(
        bookId: String,
        bookTitle: String,
        date: LocalDate,
        deltaChars: Int,
        minutes: Double,
        totalInChapterChars: Int,
    ): String {
        val safeBookId = bookId.replace(Regex("[^A-Za-z0-9._:-]"), "_").take(32).ifBlank { "book" }
        val clientId = "furoshi:$safeBookId:$date:$totalInChapterChars".take(100)
        val roundedMinutes = kotlin.math.round(minutes * 100.0) / 100.0
        val note = "[Furoshi] ${bookTitle.trim().take(80)}: +$deltaChars chars (in-chapter total: $totalInChapterChars)"
        return buildJsonObject {
            put("clientId", clientId)
            if (roundedMinutes > 0.0) {
                put("category", "reading")
                put("minutes", roundedMinutes)
            }
            put("note", note)
        }.toString()
    }

    private fun pushQuickAddToTracker(
        trackerBaseUrl: String,
        date: LocalDate,
        bookId: String,
        bookTitle: String,
        deltaChars: Int,
        minutes: Double,
        totalInChapterChars: Int,
    ) {
        val endpoint = "$trackerBaseUrl/api/logs/$date/add"
        val payload = buildQuickAddPayload(
            bookId = bookId,
            bookTitle = bookTitle,
            date = date,
            deltaChars = deltaChars,
            minutes = minutes,
            totalInChapterChars = totalInChapterChars,
        )
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json")
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            check(connection.responseCode in 200..299) {
                "Japanese-Study-Tracker returned HTTP ${connection.responseCode}"
            }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        val KEY_HIGH_WATER_JSON = stringPreferencesKey("in_chapter_high_water_chars")
    }
}
