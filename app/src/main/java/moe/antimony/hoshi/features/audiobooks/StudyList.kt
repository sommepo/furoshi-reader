package moe.antimony.hoshi.features.audiobooks

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import moe.antimony.hoshi.di.IoDispatcher

data class StudyDayRecord(
    val date: LocalDate,
    val done: Boolean,
    val ids: List<String>,
)

data class StudyScheduleSnapshot(
    val todayIds: List<String> = emptyList(),
    val days: Map<LocalDate, StudyDayRecord> = emptyMap(),
)

/**
 * The ID numbers a study tool says were studied today (and on past days), used by the Grammar
 * Audios tab to build the listening heatmap and put matching chapters first.
 */
interface StudyListSource {
    /** The link the list is read from; blank when none is set. */
    val url: Flow<String>

    /** Chapter keys already listened to by the user. */
    val listenedChapterKeys: Flow<Set<String>>
        get() = flowOf(emptySet())

    suspend fun setUrl(url: String)

    /** Today's IDs in study order. Throws when the list cannot be read. */
    suspend fun loadToday(url: String): List<String>

    /** Full schedule snapshot (today + historical studied days). */
    suspend fun loadSchedule(url: String): StudyScheduleSnapshot {
        val today = LocalDate.now()
        val ids = loadToday(url)
        val dayMap = if (ids.isNotEmpty()) {
            mapOf(today to StudyDayRecord(date = today, done = false, ids = ids))
        } else {
            emptyMap()
        }
        return StudyScheduleSnapshot(todayIds = ids, days = dayMap)
    }

    suspend fun markChapterListened(key: String) {}

    suspend fun toggleChapterListened(key: String) {}
}

@Singleton
class StudyListRepository internal constructor(
    private val dataStore: DataStore<Preferences>,
    private val today: () -> LocalDate,
    private val fetch: (String) -> String,
    private val ioDispatcher: CoroutineDispatcher,
) : StudyListSource {
    @Inject
    constructor(
        dataStore: StudyListDataStore,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ) : this(
        dataStore = dataStore.dataStore,
        today = LocalDate::now,
        fetch = ::fetchStudyList,
        ioDispatcher = ioDispatcher,
    )

    override val url: Flow<String> = dataStore.data.map { it[KEY_URL].orEmpty() }

    override val listenedChapterKeys: Flow<Set<String>> =
        dataStore.data.map { it[KEY_LISTENED_CHAPTERS].orEmpty() }

    override suspend fun setUrl(url: String) {
        dataStore.edit { it[KEY_URL] = url.trim() }
    }

    override suspend fun loadToday(url: String): List<String> =
        loadSchedule(url).todayIds

    override suspend fun loadSchedule(url: String): StudyScheduleSnapshot = withContext(ioDispatcher) {
        val currentDay = today()
        parseStudySchedule(fetch(studyListRequestUrl(url, currentDay)), currentDay)
    }

    override suspend fun markChapterListened(key: String) {
        dataStore.edit { prefs ->
            prefs[KEY_LISTENED_CHAPTERS] = prefs[KEY_LISTENED_CHAPTERS].orEmpty() + key
        }
    }

    override suspend fun toggleChapterListened(key: String) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_LISTENED_CHAPTERS].orEmpty()
            prefs[KEY_LISTENED_CHAPTERS] = if (key in current) current - key else current + key
        }
    }

    private companion object {
        val KEY_URL = stringPreferencesKey("studyListUrl")
        val KEY_LISTENED_CHAPTERS = stringSetPreferencesKey("listenedChapters")
    }
}

/** Wrapper so Hilt can tell this store apart from the app's other preference stores. */
class StudyListDataStore(val dataStore: DataStore<Preferences>)

private val Context.studyListDataStore by preferencesDataStore(name = "study-list-settings")

fun Context.studyListDataStore(): StudyListDataStore = StudyListDataStore(studyListDataStore)

internal const val StudyListDatePlaceholder = "{date}"

/** The device's own calendar day, written YYYY-MM-DD, replaces [StudyListDatePlaceholder]. */
internal fun studyListRequestUrl(url: String, date: LocalDate): String =
    url.trim().replace(StudyListDatePlaceholder, date.toString())

private val StudyListJson = Json { ignoreUnknownKeys = true }
private val StudyListKeys = listOf("day", "offered", "ids", "studied", "points")

/**
 * Reads the IDs from a plain JSON list, or from a list stored under `offered`, `ids`, `studied`
 * or `points`, optionally inside a `day` object. Entries are numbers, strings, or objects that
 * carry the number as `externalId` or `id`.
 */
internal fun parseStudyListIds(json: String): List<String> =
    StudyListJson.parseToJsonElement(json).studyListIds().distinct()

internal fun parseStudySchedule(json: String, today: LocalDate): StudyScheduleSnapshot {
    val root = StudyListJson.parseToJsonElement(json)
    val todayIds = runCatching { root.studyListIds().distinct() }.getOrElse { emptyList() }
    val days = linkedMapOf<LocalDate, StudyDayRecord>()
    if (root is JsonObject) {
        val daysObj = root["days"] as? JsonObject
        if (daysObj != null) {
            for ((dateKey, value) in daysObj) {
                val date = runCatching { LocalDate.parse(dateKey.trim()) }.getOrNull() ?: continue
                val obj = value as? JsonObject ?: continue
                val ids = runCatching { obj.studyListIds().distinct() }.getOrDefault(emptyList())
                val done = (obj["done"] as? JsonPrimitive)?.booleanOrNull ?: ids.isNotEmpty()
                if (ids.isNotEmpty() || done) {
                    days[date] = StudyDayRecord(date = date, done = done, ids = ids)
                }
            }
        }
        val earnedObj = root["earned"] as? JsonObject
        if (earnedObj != null) {
            for ((idKey, dateValue) in earnedObj) {
                val dateStr = (dateValue as? JsonPrimitive)?.content?.trim() ?: continue
                val date = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: continue
                val id = idKey.trim()
                if (id.isEmpty()) continue
                val existing = days[date]
                val mergedIds = ((existing?.ids.orEmpty()) + id).distinct()
                days[date] = StudyDayRecord(
                    date = date,
                    done = existing?.done ?: true,
                    ids = mergedIds,
                )
            }
        }
        val dayObj = root["day"] as? JsonObject
        if (dayObj != null) {
            val dateStr = (dayObj["date"] as? JsonPrimitive)?.content?.trim()
            val date = dateStr?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today
            val ids = runCatching { dayObj.studyListIds().distinct() }.getOrDefault(todayIds)
            val done = (dayObj["done"] as? JsonPrimitive)?.booleanOrNull ?: false
            if (ids.isNotEmpty() && date !in days) {
                days[date] = StudyDayRecord(date = date, done = done, ids = ids)
            }
        }
    }
    if (days.isEmpty() && todayIds.isNotEmpty()) {
        days[today] = StudyDayRecord(date = today, done = false, ids = todayIds)
    }
    if (todayIds.isEmpty() && days.isEmpty()) {
        // Trigger the same validation error as parseStudyListIds for malformed JSON objects.
        root.studyListIds()
    }
    return StudyScheduleSnapshot(todayIds = todayIds, days = days)
}

internal fun audiobookChapterListenKey(result: AudiobookSearchResult): String =
    "${result.bookId}:${result.chapter.startCharacter}"

private fun JsonElement.studyListIds(): List<String> =
    when (this) {
        is JsonArray -> mapNotNull { it.studyListId() }
        is JsonObject -> StudyListKeys.firstNotNullOfOrNull { key ->
            this[key]?.takeIf { it is JsonArray || it is JsonObject }?.studyListIds()
        } ?: error("The study list has no list of IDs.")
        else -> error("The study list has no list of IDs.")
    }

private fun JsonElement.studyListId(): String? =
    when (this) {
        is JsonPrimitive -> content.trim().takeIf { it.isNotEmpty() && it != "null" }
        is JsonObject -> (this["externalId"] ?: this["id"])?.studyListId()
        else -> null
    }

private fun fetchStudyList(url: String): String =
    try {
        requestStudyList(url)
    } catch (error: Exception) {
        Log.w("StudyList", "Unable to load the study list", error)
        throw error
    }

private fun requestStudyList(url: String): String {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        connection.setRequestProperty("Accept", "application/json")
        check(connection.responseCode in 200..299) { "Study list request failed: ${connection.responseCode}" }
        return connection.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
    } finally {
        connection.disconnect()
    }
}

private val LeadingChapterIds = Regex("^\\D{0,3}(\\d+(?:[・･,、/+&]\\d+)*)")
private val ChapterIdSeparators = Regex("[・･,、/+&]")

/**
 * The numbers a chapter or book title starts with, compared by value so "042" and "42" are the
 * same ID. A title covering several points lists them joined, like "321・336 あり得ない".
 */
internal fun studyListChapterIds(label: String): List<String> =
    LeadingChapterIds.find(audiobookSearchNormalize(label).trim())
        ?.groupValues
        ?.get(1)
        ?.split(ChapterIdSeparators)
        ?.map { it.trimStart('0') }
        .orEmpty()

data class StudyListChapters(
    /** Chapters for today's IDs, in study order. */
    val chapters: List<AudiobookSearchResult> = emptyList(),
    /** Today's IDs that no audiobook chapter carries. */
    val missingIds: List<String> = emptyList(),
)

internal fun studyListChapters(
    books: List<AudiobookLibraryBook>,
    ids: List<String>,
): StudyListChapters {
    val chaptersById = buildMap<String, MutableList<AudiobookSearchResult>> {
        for (book in books) {
            val chapterIds = mutableSetOf<String>()
            for (chapter in book.chapters) {
                val result = AudiobookSearchResult(
                    bookId = book.id,
                    bookTitle = book.title,
                    chapter = chapter,
                    matchedInText = false,
                )
                for (id in studyListChapterIds(chapter.label)) {
                    chapterIds += id
                    getOrPut(id) { mutableListOf() } += result
                }
            }
            // A book that is one dialogue carries the ID in its own title; it opens from the start.
            val result = AudiobookSearchResult(
                bookId = book.id,
                bookTitle = book.title,
                chapter = AudiobookLibraryChapter(label = book.title, startCharacter = 0),
                matchedInText = false,
            )
            for (id in studyListChapterIds(book.title)) {
                if (id !in chapterIds) getOrPut(id) { mutableListOf() } += result
            }
        }
    }
    val chapters = mutableListOf<AudiobookSearchResult>()
    val missing = mutableListOf<String>()
    for (id in ids) {
        val found = chaptersById[id.trim().trimStart('0')]
        if (found == null) missing += id else chapters += found
    }
    // One dialogue covering two of today's points is listed once.
    return StudyListChapters(chapters = chapters.distinct(), missingIds = missing)
}
