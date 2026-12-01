package moe.antimony.hoshi.features.jiten

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import moe.antimony.hoshi.di.IoDispatcher

private val Context.jitenDataStore by preferencesDataStore(name = "furoshi-jiten-store")

@Singleton
class BookJitenStore @Inject constructor(
    @ApplicationContext context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val dataStore: DataStore<Preferences> = context.jitenDataStore
    private val json = Json { ignoreUnknownKeys = true }

    val metadataByBookId: Flow<Map<String, BookJitenMetadata>> = dataStore.data.map { prefs ->
        val raw = prefs[KEY_METADATA_JSON].orEmpty()
        if (raw.isBlank()) emptyMap()
        else runCatching { json.decodeFromString<Map<String, BookJitenMetadata>>(raw) }.getOrDefault(emptyMap())
    }

    val blurbsByBookId: Flow<Map<String, BookBlurb>> = dataStore.data.map { prefs ->
        val raw = prefs[KEY_BLURBS_JSON].orEmpty()
        if (raw.isBlank()) emptyMap()
        else runCatching { json.decodeFromString<Map<String, BookBlurb>>(raw) }.getOrDefault(emptyMap())
    }

    val studyTrackerUrl: Flow<String> = dataStore.data.map { it[KEY_TRACKER_URL].orEmpty() }

    val jitenApiKey: Flow<String> = dataStore.data.map { it[KEY_JITEN_API_KEY].orEmpty() }

    val saveSyncUrl: Flow<String> = dataStore.data.map { it[KEY_SAVE_SYNC_URL].orEmpty() }

    val saveSyncCode: Flow<String> = dataStore.data.map { it[KEY_SAVE_SYNC_CODE].orEmpty() }

    suspend fun setStudyTrackerUrl(url: String) {
        dataStore.edit { it[KEY_TRACKER_URL] = url.trim().trimEnd('/') }
    }

    suspend fun setJitenApiKey(key: String) {
        dataStore.edit { it[KEY_JITEN_API_KEY] = key.trim() }
    }

    suspend fun setSaveSyncConfig(url: String, code: String) {
        dataStore.edit {
            it[KEY_SAVE_SYNC_URL] = url.trim().trimEnd('/')
            it[KEY_SAVE_SYNC_CODE] = code.trim()
        }
    }

    suspend fun getOrCreateSaveSyncInstallId(): String {
        val existing = dataStore.data.first()[KEY_SAVE_SYNC_INSTALL_ID].orEmpty()
        if (existing.matches(Regex("^[0-9a-f]{16}$"))) return existing
        val generated = java.security.SecureRandom().let { rng ->
            val bytes = ByteArray(8)
            rng.nextBytes(bytes)
            bytes.joinToString("") { "%02x".format(it) }
        }
        dataStore.edit { it[KEY_SAVE_SYNC_INSTALL_ID] = generated }
        return generated
    }

    suspend fun saveMetadata(bookId: String, metadata: BookJitenMetadata) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_METADATA_JSON]?.let {
                runCatching { json.decodeFromString<Map<String, BookJitenMetadata>>(it) }.getOrNull()
            }.orEmpty()
            prefs[KEY_METADATA_JSON] = json.encodeToString(current + (bookId to metadata))
        }
    }

    suspend fun enrichBookByTitle(
        bookId: String,
        title: String,
        fallbackAuthor: String = "",
    ): BookJitenMetadata? = withContext(ioDispatcher) {
        val apiKey = jitenApiKey.first()
        val suggestions = JitenApiClient.searchSuggestions(query = title, limit = 5, apiKey = apiKey)
        // Prefer Novel (4) or Web Novel (8) or Non-fiction (5) when matching EPUBs.
        val preferred = suggestions.firstOrNull { it.mediaType in setOf(4, 5, 8) }
            ?: suggestions.firstOrNull()
            ?: return@withContext null
        val detail = JitenApiClient.fetchDeckDetail(
            deckId = preferred.deckId,
            fallbackAuthor = fallbackAuthor,
            apiKey = apiKey,
        )
        saveMetadata(bookId, detail)
        detail
    }

    suspend fun linkBookToDeck(
        bookId: String,
        deckId: Int,
        fallbackAuthor: String = "",
    ): BookJitenMetadata = withContext(ioDispatcher) {
        val apiKey = jitenApiKey.first()
        val detail = JitenApiClient.fetchDeckDetail(
            deckId = deckId,
            fallbackAuthor = fallbackAuthor,
            apiKey = apiKey,
        )
        saveMetadata(bookId, detail)
        detail
    }

    suspend fun downloadNameDictionaryZip(
        bookId: String,
        bookTitle: String,
    ): Pair<String, ByteArray>? = withContext(ioDispatcher) {
        val existing = metadataByBookId.first()[bookId]
        val apiKey = jitenApiKey.first()
        JitenApiClient.downloadNameDictionaryZip(
            bookTitle = existing?.originalTitle?.ifBlank { bookTitle } ?: bookTitle,
            anilistId = existing?.anilistId,
            deckId = existing?.deckId,
            apiKey = apiKey,
        )
    }

    suspend fun saveBlurb(bookId: String, blurb: BookBlurb) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_BLURBS_JSON]?.let {
                runCatching { json.decodeFromString<Map<String, BookBlurb>>(it) }.getOrNull()
            }.orEmpty()
            prefs[KEY_BLURBS_JSON] = json.encodeToString(current + (bookId to blurb))
        }
    }

    suspend fun fetchOrLoadBlurb(
        bookId: String,
        bookTitle: String,
        author: String = "",
        forceRefresh: Boolean = false,
    ): BookBlurb? = withContext(ioDispatcher) {
        if (!forceRefresh) {
            val cached = blurbsByBookId.first()[bookId]
            if (cached != null && cached.hasAny) return@withContext cached
        }
        val jiten = metadataByBookId.first()[bookId]
        val fetched = JitenApiClient.fetchOfficialBlurb(
            bookTitle = jiten?.originalTitle?.ifBlank { bookTitle } ?: bookTitle,
            author = author.ifBlank { jiten?.author.orEmpty() },
            anilistId = jiten?.anilistId,
            jitenDescription = jiten?.description.orEmpty(),
        )
        if (fetched != null && fetched.hasAny) {
            saveBlurb(bookId, fetched)
        }
        fetched
    }

    private companion object {
        val KEY_METADATA_JSON = stringPreferencesKey("jiten_book_metadata_json")
        val KEY_BLURBS_JSON = stringPreferencesKey("book_blurbs_json")
        val KEY_TRACKER_URL = stringPreferencesKey("study_tracker_url")
        val KEY_JITEN_API_KEY = stringPreferencesKey("jiten_api_key")
        val KEY_SAVE_SYNC_URL = stringPreferencesKey("save_sync_url")
        val KEY_SAVE_SYNC_CODE = stringPreferencesKey("save_sync_code")
        val KEY_SAVE_SYNC_INSTALL_ID = stringPreferencesKey("save_sync_install_id")
    }
}
