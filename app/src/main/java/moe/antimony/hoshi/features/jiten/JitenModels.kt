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
