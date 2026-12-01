package moe.antimony.hoshi.features.jiten

import java.util.Locale
import kotlinx.serialization.Serializable

@Serializable
data class BookJitenMetadata(
    val deckId: Int,
    val originalTitle: String = "",
    val romajiTitle: String = "",
    val englishTitle: String = "",
    val mediaType: Int = 4,
    val difficulty: Double? = null,
    val wordCount: Int = 0,
    val characterCount: Int = 0,
    val uniqueWordCount: Int = 0,
    val author: String = "",
    val genres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val anilistId: Int? = null,
    val coverUrl: String = "",
    val description: String = "",
    val syncedAtMillis: Long = 0L,
) {
    val displayTitle: String
        get() = originalTitle.ifBlank { englishTitle }.ifBlank { romajiTitle }

    val difficultyBand: String
        get() {
            val score = difficulty ?: return "Unrated"
            return when {
                score < 1.5 -> "Lv 1 · Beginner"
                score < 2.5 -> "Lv 2 · Easy"
                score < 3.5 -> "Lv 3 · Intermediate"
                score < 4.5 -> "Lv 4 · Upper-Int"
                else -> "Lv 5 · Advanced"
            }
        }
}

@Serializable
data class BookBlurb(
    val english: String = "",
    val japanese: String = "",
    val source: String = "",
    val updatedAtMillis: Long = 0L,
) {
    val hasAny: Boolean get() = english.isNotBlank() || japanese.isNotBlank()
}

data class JitenSearchSuggestion(
    val deckId: Int,
    val originalTitle: String,
    val romajiTitle: String,
    val englishTitle: String,
    val mediaType: Int,
    val coverUrl: String,
)

internal fun formatJitenDifficultyBadge(difficulty: Double?): String? {
    val value = difficulty ?: return null
    if (!value.isFinite() || value <= 0.0) return null
    return String.format(Locale.US, "Lv %.1f", value)
}

internal fun formatCompactWordCount(wordCount: Int): String = when {
    wordCount <= 0 -> ""
    wordCount >= 1_000_000 -> String.format(Locale.US, "%.1fM w", wordCount / 1_000_000.0)
    wordCount >= 1_000 -> String.format(Locale.US, "%.1fk w", wordCount / 1_000.0)
    else -> "$wordCount w"
}

internal fun extractAnilistIdFromLinks(urls: List<String>): Int? {
    val regex = Regex("""anilist\.co/(?:anime|manga|novel)/(\d+)""", RegexOption.IGNORE_CASE)
    return urls.firstNotNullOfOrNull { url ->
        regex.find(url)?.groupValues?.getOrNull(1)?.toIntOrNull()
    }
}

private val JitenGenreNames = mapOf(
    1 to "Action",
    2 to "Adventure",
    3 to "Comedy",
    4 to "Drama",
    5 to "Ecchi",
    6 to "Fantasy",
    7 to "Horror",
    8 to "Mahou Shoujo",
    9 to "Mecha",
    10 to "Music",
    11 to "Mystery",
    12 to "Psychological",
    13 to "Romance",
    14 to "Sci-Fi",
    15 to "Slice of Life",
    16 to "Sports",
    17 to "Supernatural",
    18 to "Thriller",
    19 to "Adult",
)

internal fun mapJitenGenreLabel(raw: String): String {
    val trimmed = raw.trim()
    val asInt = trimmed.toIntOrNull() ?: return trimmed
    return JitenGenreNames[asInt] ?: trimmed
}

internal fun looksJapaneseText(text: String): Boolean {
    val sample = text.trim()
    if (sample.isEmpty()) return false
    val jpCount = sample.count { ch ->
        ch in '\u3040'..'\u309F' || ch in '\u30A0'..'\u30FF' || ch in '\u4E00'..'\u9FFF'
    }
    return jpCount >= 12 && jpCount.toDouble() / sample.length.toDouble() >= 0.15
}

internal fun cleanBlurbHtml(raw: String): String = raw
    .replace(Regex("(?i)<br\\s*/?>"), "\n")
    .replace(Regex("(?i)</p\\s*>"), "\n\n")
    .replace(Regex("<[^>]+>"), "")
    .replace("&quot;", "\"")
    .replace("&amp;", "&")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&#39;", "'")
    .replace("&apos;", "'")
    .replace("&nbsp;", " ")
    .replace(Regex("\n{3,}"), "\n\n")
    .trim()
