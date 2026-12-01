package moe.antimony.hoshi.features.jiten

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

internal const val JitenDefaultBaseUrl = "https://api.jiten.moe"
private const val AnilistGraphQlUrl = "https://graphql.anilist.co"

internal data class NameDictionaryEntry(
    val term: String,
    val reading: String,
    val gloss: String,
    val role: String = "",
)

internal object JitenApiClient {
    private val json = Json { ignoreUnknownKeys = true }

    fun searchSuggestions(
        query: String,
        limit: Int = 8,
        baseUrl: String = JitenDefaultBaseUrl,
        apiKey: String = "",
    ): List<JitenSearchSuggestion> {
        val cleaned = query.trim()
        if (cleaned.length < 2) return emptyList()
        val encoded = URLEncoder.encode(cleaned, "UTF-8")
        val url = "${baseUrl.trimEnd('/')}/api/media-deck/search-suggestions?query=$encoded&limit=${limit.coerceIn(1, 10)}"
        val body = httpGet(url, apiKey)
        return parseSearchSuggestions(body)
    }

    fun fetchDeckDetail(
        deckId: Int,
        fallbackAuthor: String = "",
        baseUrl: String = JitenDefaultBaseUrl,
        apiKey: String = "",
    ): BookJitenMetadata {
        val url = "${baseUrl.trimEnd('/')}/api/media-deck/$deckId/detail?offset=0"
        val body = httpGet(url, apiKey)
        return parseDeckDetail(body, fallbackAuthor = fallbackAuthor, nowMillis = System.currentTimeMillis())
    }

    /**
     * Builds a Yomitan-compatible character/name dictionary ZIP for a book using AniList's public
     * character API (matched via Jiten's AniList link or title search), falling back to Jiten's
     * Yomitan deck download when no character entries are found.
     */
    fun downloadNameDictionaryZip(
        bookTitle: String,
        anilistId: Int? = null,
        deckId: Int? = null,
        baseUrl: String = JitenDefaultBaseUrl,
        apiKey: String = "",
    ): Pair<String, ByteArray>? {
        val characters = runCatching { fetchAnilistCharacters(bookTitle, anilistId) }.getOrDefault(emptyList())
        if (characters.isNotEmpty()) {
            val dictTitle = "${bookTitle.trim().ifBlank { "Book" }} Names"
            val zipBytes = buildYomitanNameDictionaryZip(dictTitle, characters)
            return dictTitle to zipBytes
        }
        if (deckId != null && deckId > 0) {
            val jitenZip = runCatching { downloadJitenYomitanDeck(deckId, baseUrl, apiKey) }.getOrNull()
            if (jitenZip != null && jitenZip.isNotEmpty()) {
                val dictTitle = "${bookTitle.trim().ifBlank { "Book" }} (Jiten)"
                return dictTitle to jitenZip
            }
        }
        return null
    }

    internal fun parseSearchSuggestions(responseBody: String): List<JitenSearchSuggestion> {
        val root = json.parseToJsonElement(responseBody).jsonObject
        val suggestions = root["suggestions"] as? JsonArray ?: return emptyList()
        return suggestions.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val deckId = obj["deckId"]?.jsonPrimitive?.intOrNull
                ?: obj["id"]?.jsonPrimitive?.intOrNull
                ?: return@mapNotNull null
            JitenSearchSuggestion(
                deckId = deckId,
                originalTitle = obj["originalTitle"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
                romajiTitle = obj["romajiTitle"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
                englishTitle = obj["englishTitle"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
                mediaType = obj["mediaType"]?.jsonPrimitive?.intOrNull ?: 4,
                coverUrl = obj["coverName"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
            )
        }
    }

    internal fun parseDeckDetail(
        responseBody: String,
        fallbackAuthor: String = "",
        nowMillis: Long = System.currentTimeMillis(),
    ): BookJitenMetadata {
        val root = json.parseToJsonElement(responseBody).jsonObject
        val data = root["data"] as? JsonObject ?: root
        val main = (data["mainDeck"] as? JsonObject)
            ?: (data["parentDeck"] as? JsonObject)
            ?: error("Jiten deck detail missing mainDeck")
        val deckId = main["deckId"]?.jsonPrimitive?.intOrNull ?: error("Missing deckId")
        val difficulty = main["difficultyRaw"]?.jsonPrimitive?.doubleOrNull
            ?: main["difficulty"]?.jsonPrimitive?.doubleOrNull
        val links = (main["links"] as? JsonArray).orEmpty().mapNotNull { entry ->
            (entry as? JsonObject)?.get("url")?.jsonPrimitive?.contentOrNull?.trim()
        }
        val genres = extractStringList(main["genres"]).map { mapJitenGenreLabel(it) }.distinct()
        val tags = extractStringList(main["tags"])
        val author = main["author"]?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: fallbackAuthor.trim()
        val description = cleanBlurbHtml(main["description"]?.jsonPrimitive?.contentOrNull.orEmpty())
        return BookJitenMetadata(
            deckId = deckId,
            originalTitle = main["originalTitle"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
            romajiTitle = main["romajiTitle"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
            englishTitle = main["englishTitle"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
            mediaType = main["mediaType"]?.jsonPrimitive?.intOrNull ?: 4,
            difficulty = difficulty,
            wordCount = main["wordCount"]?.jsonPrimitive?.intOrNull?.coerceAtLeast(0) ?: 0,
            characterCount = main["characterCount"]?.jsonPrimitive?.intOrNull?.coerceAtLeast(0) ?: 0,
            uniqueWordCount = main["uniqueWordCount"]?.jsonPrimitive?.intOrNull?.coerceAtLeast(0) ?: 0,
            author = author,
            genres = genres,
            tags = tags,
            anilistId = extractAnilistIdFromLinks(links),
            coverUrl = main["coverName"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
            description = description,
            syncedAtMillis = nowMillis,
        )
    }

    /**
     * Fetches official blurbs (English and/or Japanese) from Jiten, AniList, and Google Books.
     */
    fun fetchOfficialBlurb(
        bookTitle: String,
        author: String = "",
        anilistId: Int? = null,
        jitenDescription: String = "",
        nowMillis: Long = System.currentTimeMillis(),
    ): BookBlurb? {
        var english = ""
        var japanese = ""
        val sources = linkedSetOf<String>()

        val cleanedJiten = cleanBlurbHtml(jitenDescription)
        if (cleanedJiten.isNotBlank()) {
            if (looksJapaneseText(cleanedJiten)) {
                japanese = cleanedJiten
            } else {
                english = cleanedJiten
            }
            sources += "Jiten"
        }

        if (english.isBlank()) {
            val anilistDesc = runCatching { fetchAnilistDescription(bookTitle, anilistId) }.getOrNull().orEmpty()
            if (anilistDesc.isNotBlank()) {
                if (looksJapaneseText(anilistDesc)) {
                    if (japanese.isBlank()) japanese = anilistDesc
                } else {
                    english = anilistDesc
                }
                sources += "AniList"
            }
        }

        if (japanese.isBlank() || english.isBlank()) {
            val gbDesc = runCatching { fetchGoogleBooksDescription(bookTitle, author) }.getOrNull().orEmpty()
            if (gbDesc.isNotBlank()) {
                if (looksJapaneseText(gbDesc)) {
                    if (japanese.isBlank()) {
                        japanese = gbDesc
                        sources += "Google Books"
                    }
                } else if (english.isBlank()) {
                    english = gbDesc
                    sources += "Google Books"
                }
            }
        }

        if (english.isBlank() && japanese.isBlank()) return null
        return BookBlurb(
            english = english,
            japanese = japanese,
            source = sources.joinToString(" / "),
            updatedAtMillis = nowMillis,
        )
    }

    private fun fetchAnilistDescription(bookTitle: String, anilistId: Int?): String {
        val query = if (anilistId != null && anilistId > 0) {
            """query (${'$'}id: Int) { Media(id: ${'$'}id) { description(asHtml: false) } }"""
        } else {
            """query (${'$'}search: String) { Media(search: ${'$'}search, type: MANGA) { description(asHtml: false) } }"""
        }
        val variables = if (anilistId != null && anilistId > 0) {
            buildJsonObject { put("id", anilistId) }
        } else {
            buildJsonObject { put("search", bookTitle.trim()) }
        }
        val body = buildJsonObject {
            put("query", query)
            put("variables", variables)
        }.toString()
        val response = httpPostJson(AnilistGraphQlUrl, body)
        val root = json.parseToJsonElement(response).jsonObject
        val media = (root["data"] as? JsonObject)?.get("Media") as? JsonObject ?: return ""
        return cleanBlurbHtml(media["description"]?.jsonPrimitive?.contentOrNull.orEmpty())
    }

    private fun fetchGoogleBooksDescription(bookTitle: String, author: String): String {
        val queryText = listOf(bookTitle.trim(), author.trim()).filter { it.isNotBlank() }.joinToString(" ")
        if (queryText.length < 2) return ""
        val encoded = URLEncoder.encode(queryText, "UTF-8")
        val url = "https://www.googleapis.com/books/v1/volumes?q=$encoded&maxResults=3"
        val response = httpGet(url, apiKey = "")
        val root = json.parseToJsonElement(response).jsonObject
        val items = root["items"] as? JsonArray ?: return ""
        for (item in items) {
            val info = (item as? JsonObject)?.get("volumeInfo") as? JsonObject ?: continue
            val desc = cleanBlurbHtml(info["description"]?.jsonPrimitive?.contentOrNull.orEmpty())
            if (desc.length >= 24) return desc
        }
        return ""
    }

    private fun extractStringList(element: kotlinx.serialization.json.JsonElement?): List<String> {
        val array = element as? JsonArray ?: return emptyList()
        return array.mapNotNull { item ->
            when (item) {
                is JsonPrimitive -> item.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                is JsonObject -> item["name"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                else -> null
            }
        }.distinct()
    }

    internal fun buildYomitanNameDictionaryZip(
        dictionaryTitle: String,
        entries: List<NameDictionaryEntry>,
    ): ByteArray {
        val indexJson = buildJsonObject {
            put("title", dictionaryTitle)
            put("format", 3)
            put("revision", "furoshi-names-1")
            put("sequenced", false)
            put("author", "Furoshi Reader")
            put("description", "Character & name dictionary generated for $dictionaryTitle")
        }.toString()

        val termBank = buildJsonArray {
            entries.forEach { entry ->
                add(
                    buildJsonArray {
                        add(JsonPrimitive(entry.term))
                        add(JsonPrimitive(entry.reading))
                        add(JsonPrimitive(if (entry.role.isNotBlank()) "name ${entry.role.lowercase()}" else "name"))
                        add(JsonPrimitive(""))
                        add(JsonPrimitive(100))
                        add(buildJsonArray { add(JsonPrimitive(entry.gloss)) })
                        add(JsonPrimitive(0))
                        add(JsonPrimitive("name"))
                    },
                )
            }
        }.toString()

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("index.json"))
            zip.write(indexJson.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("term_bank_1.json"))
            zip.write(termBank.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    private fun fetchAnilistCharacters(bookTitle: String, anilistId: Int?): List<NameDictionaryEntry> {
        val query = if (anilistId != null) {
            """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id) {
                characters(sort: [ROLE, RELEVANCE], perPage: 50) {
                  edges {
                    role
                    node { name { native full alternative } description(asHtml: false) }
                  }
                }
              }
            }
            """.trimIndent()
        } else {
            """
            query (${'$'}search: String) {
              Media(search: ${'$'}search, type: MANGA) {
                characters(sort: [ROLE, RELEVANCE], perPage: 50) {
                  edges {
                    role
                    node { name { native full alternative } description(asHtml: false) }
                  }
                }
              }
            }
            """.trimIndent()
        }
        val payload = buildJsonObject {
            put("query", query)
            put(
                "variables",
                buildJsonObject {
                    if (anilistId != null) put("id", anilistId) else put("search", bookTitle.trim())
                },
            )
        }.toString()
        val response = httpPostJson(AnilistGraphQlUrl, payload)
        return parseAnilistCharacters(response)
    }

    internal fun parseAnilistCharacters(responseBody: String): List<NameDictionaryEntry> {
        val root = json.parseToJsonElement(responseBody).jsonObject
        val media = root["data"]?.jsonObject?.get("Media") as? JsonObject ?: return emptyList()
        val edges = media["characters"]?.jsonObject?.get("edges") as? JsonArray ?: return emptyList()
        val entries = mutableListOf<NameDictionaryEntry>()
        val seen = mutableSetOf<String>()
        for (edge in edges) {
            val edgeObj = edge as? JsonObject ?: continue
            val role = edgeObj["role"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val node = edgeObj["node"] as? JsonObject ?: continue
            val nameObj = node["name"] as? JsonObject ?: continue
            val nativeName = nameObj["native"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val fullRomaji = nameObj["full"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val desc = node["description"]?.jsonPrimitive?.contentOrNull.orEmpty()
                .replace(Regex("~!.*?!~", RegexOption.DOT_MATCHES_ALL), "")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(180)
            if (nativeName.isBlank()) continue
            val gloss = buildString {
                if (fullRomaji.isNotBlank()) append(fullRomaji)
                if (role.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(role.lowercase().replaceFirstChar { it.uppercase() })
                }
                if (desc.isNotBlank()) {
                    if (isNotEmpty()) append("\n")
                    append(desc)
                }
            }.ifBlank { nativeName }

            val forms = buildList {
                val compact = nativeName.replace(Regex("[\\s　]+"), "")
                add(compact)
                val parts = nativeName.split(Regex("[\\s　・]+")).filter { it.length >= 2 }
                if (parts.size > 1) addAll(parts)
            }.distinct()

            for (form in forms) {
                if (seen.add(form)) {
                    entries += NameDictionaryEntry(
                        term = form,
                        reading = "",
                        gloss = gloss,
                        role = role,
                    )
                }
            }
        }
        return entries
    }

    private fun downloadJitenYomitanDeck(deckId: Int, baseUrl: String, apiKey: String): ByteArray {
        val url = "${baseUrl.trimEnd('/')}/api/media-deck/$deckId/download"
        val body = """{"format":5,"downloadType":1,"order":1}"""
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 20_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("User-Agent", "FuroshiReader/1.0")
            if (apiKey.isNotBlank()) connection.setRequestProperty("x-api-key", apiKey.trim())
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            check(connection.responseCode in 200..299) { "Jiten deck download failed (${connection.responseCode})" }
            return connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    private fun httpGet(url: String, apiKey: String = ""): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "FuroshiReader/1.0")
            if (apiKey.isNotBlank()) connection.setRequestProperty("x-api-key", apiKey.trim())
            check(connection.responseCode in 200..299) { "HTTP ${connection.responseCode} from $url" }
            return connection.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            connection.disconnect()
        }
    }

    private fun httpPostJson(url: String, payload: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 12_000
            connection.doOutput = true
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("User-Agent", "FuroshiReader/1.0")
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            check(connection.responseCode in 200..299) { "HTTP ${connection.responseCode} from $url" }
            return connection.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            connection.disconnect()
        }
    }
}
