package moe.antimony.hoshi.features.statistics

import android.content.Context
import android.os.Build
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
import java.time.LocalDateTime
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.antimony.hoshi.di.IoDispatcher
import moe.antimony.hoshi.epub.ReadingSession
import moe.antimony.hoshi.epub.ReadingSessions
import moe.antimony.hoshi.features.jiten.BookJitenStore
import moe.antimony.hoshi.features.sync.Timestamped

private val Context.studyTrackerSyncDataStore by preferencesDataStore(name = "furoshi-study-tracker-sync")

@Serializable
internal data class SaveSyncDayEntry(
    val day: String,
    val game: String,
    val chars: Int = 0,
    val activeMs: Long = 0L,
    val sessions: Int = 0,
)

@Serializable
internal data class SaveSyncStatsRecord(
    val games: Map<String, String> = emptyMap(),
    val days: List<SaveSyncDayEntry> = emptyList(),
)

internal fun readingDayFor(now: LocalDateTime = LocalDateTime.now()): LocalDate =
    if (now.hour < 4) now.toLocalDate().minusDays(1) else now.toLocalDate()

internal fun mergeSaveSyncRecord(
    existing: SaveSyncStatsRecord,
    day: String,
    bookId: String,
    bookTitle: String,
    deltaChars: Int,
    activeMs: Long,
): SaveSyncStatsRecord {
    val cleanGame = bookId.replace(Regex("[^A-Za-z0-9._:-]"), "_").take(64).ifBlank { "book" }
    val nextGames = existing.games + (cleanGame to bookTitle.trim().ifBlank { cleanGame })
    val mutableDays = existing.days.toMutableList()
    val idx = mutableDays.indexOfFirst { it.day == day && it.game == cleanGame }
    if (idx >= 0) {
        val prev = mutableDays[idx]
        mutableDays[idx] = prev.copy(
            chars = (prev.chars + deltaChars).coerceAtLeast(0),
            activeMs = (prev.activeMs + activeMs).coerceAtLeast(0L),
            sessions = prev.sessions + 1,
        )
    } else {
        mutableDays += SaveSyncDayEntry(
            day = day,
            game = cleanGame,
            chars = deltaChars.coerceAtLeast(0),
            activeMs = activeMs.coerceAtLeast(0L),
            sessions = 1,
        )
    }
    return SaveSyncStatsRecord(games = nextGames, days = mutableDays)
}

internal fun buildSaveSyncStatsPayload(
    record: SaveSyncStatsRecord,
    deviceName: String,
    sentMillis: Long,
): String = buildJsonObject {
    put("app", "furoshi-reader")
    put("device", deviceName.take(64).ifBlank { "Android" })
    put("platform", "android")
    put("sent", sentMillis)
    put("games", buildJsonObject {
        record.games.forEach { (id, title) -> put(id, title) }
    })
    put("days", buildJsonArray {
        record.days.forEach { entry ->
            add(buildJsonObject {
                put("day", entry.day)
                put("game", entry.game)
                put("chars", entry.chars)
                put("active_ms", entry.activeMs)
                put("sessions", entry.sessions)
            })
        }
    })
}.toString()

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
        today: LocalDate = readingDayFor(),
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

        var updatedRecord = SaveSyncStatsRecord()
        dataStore.edit { prefs ->
            val current = prefs[KEY_HIGH_WATER_JSON]?.let {
                runCatching { json.decodeFromString<Map<String, Int>>(it) }.getOrNull()
            }.orEmpty()
            prefs[KEY_HIGH_WATER_JSON] = json.encodeToString(current + (bookId to currentChars))

            val existingRecord = prefs[KEY_SAVE_SYNC_RECORD_JSON]?.let {
                runCatching { json.decodeFromString<SaveSyncStatsRecord>(it) }.getOrNull()
            } ?: SaveSyncStatsRecord()
            updatedRecord = mergeSaveSyncRecord(
                existing = existingRecord,
                day = today.toString(),
                bookId = bookId,
                bookTitle = bookTitle,
                deltaChars = deltaChars,
                activeMs = (trackedSeconds.coerceAtLeast(0.0) * 1000.0).toLong(),
            )
            prefs[KEY_SAVE_SYNC_RECORD_JSON] = json.encodeToString(updatedRecord)
        }

        val saveSyncUrl = jitenStore.saveSyncUrl.first().trim().trimEnd('/')
        val saveSyncCode = jitenStore.saveSyncCode.first().trim()
        val pushed = if (saveSyncUrl.isNotBlank() && saveSyncCode.isNotBlank()) {
            runCatching {
                val installId = jitenStore.getOrCreateSaveSyncInstallId()
                putStatsToSaveSync(
                    saveSyncBaseUrl = saveSyncUrl,
                    syncCode = saveSyncCode,
                    installId = installId,
                    record = updatedRecord,
                    sentMillis = now,
                )
            }.onFailure { err ->
                Log.w("StudyTrackerSync", "Failed to upload reading stats to Save Sync $saveSyncUrl", err)
            }.isSuccess
        } else {
            val trackerUrl = jitenStore.studyTrackerUrl.first().trim().trimEnd('/')
            if (trackerUrl.isNotBlank()) {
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
        }

        StudyTrackerCatchUpResult(
            deltaChars = deltaChars,
            pushedToTracker = pushed,
            localCatchUpSession = localSession,
        )
    }

    suspend fun pushSaveSyncNow(): Boolean = withContext(ioDispatcher) {
        val saveSyncUrl = jitenStore.saveSyncUrl.first().trim().trimEnd('/')
        val saveSyncCode = jitenStore.saveSyncCode.first().trim()
        if (saveSyncUrl.isBlank() || saveSyncCode.isBlank()) return@withContext false
        val record = dataStore.data.first()[KEY_SAVE_SYNC_RECORD_JSON]?.let {
            runCatching { json.decodeFromString<SaveSyncStatsRecord>(it) }.getOrNull()
        } ?: SaveSyncStatsRecord()
        val installId = jitenStore.getOrCreateSaveSyncInstallId()
        runCatching {
            putStatsToSaveSync(
                saveSyncBaseUrl = saveSyncUrl,
                syncCode = saveSyncCode,
                installId = installId,
                record = record,
                sentMillis = System.currentTimeMillis(),
            )
        }.onFailure { err ->
            Log.w("StudyTrackerSync", "Manual Save Sync upload failed for $saveSyncUrl", err)
        }.isSuccess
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

    private fun putStatsToSaveSync(
        saveSyncBaseUrl: String,
        syncCode: String,
        installId: String,
        record: SaveSyncStatsRecord,
        sentMillis: Long,
    ) {
        val endpoint = "$saveSyncBaseUrl/v1/stats/$installId"
        val deviceName = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android"
        val payload = buildSaveSyncStatsPayload(
            record = record,
            deviceName = deviceName,
            sentMillis = sentMillis,
        ).toByteArray(Charsets.UTF_8)
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "PUT"
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer $syncCode")
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("Accept", "application/json")
            connection.setFixedLengthStreamingMode(payload.size)
            connection.outputStream.use { it.write(payload) }
            check(connection.responseCode in 200..299) {
                "Save Sync returned HTTP ${connection.responseCode}"
            }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        val KEY_HIGH_WATER_JSON = stringPreferencesKey("in_chapter_high_water_chars")
        val KEY_SAVE_SYNC_RECORD_JSON = stringPreferencesKey("save_sync_stats_record_json")
    }
}
