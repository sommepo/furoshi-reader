package moe.antimony.hoshi.features.jiten

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JitenEnrichmentTest {
    @Test
    fun parsesJitenSearchSuggestionsAndDeckDetail() {
        val searchJson = """
            {"suggestions":[{"deckId":42,"originalTitle":"NHKにようこそ!","romajiTitle":"NHK ni Youkoso!","englishTitle":"Welcome to the NHK","mediaType":4,"coverName":"https://cdn.jiten.moe/42/cover.jpg"}],"totalCount":1}
        """.trimIndent()
        val suggestions = JitenApiClient.parseSearchSuggestions(searchJson)
        assertEquals(1, suggestions.size)
        assertEquals(42, suggestions.first().deckId)
        assertEquals("NHKにようこそ!", suggestions.first().originalTitle)

        val detailJson = """
            {
              "data": {
                "mainDeck": {
                  "deckId": 42,
                  "originalTitle": "NHKにようこそ!",
                  "englishTitle": "Welcome to the NHK",
                  "mediaType": 4,
                  "characterCount": 98500,
                  "wordCount": 42100,
                  "uniqueWordCount": 5100,
                  "difficultyRaw": 3.24,
                  "genres": ["Drama", "Psychological"],
                  "tags": ["Hikikomori"],
                  "links": [{"url": "https://anilist.co/manga/30463"}]
                }
              }
            }
        """.trimIndent()
        val detail = JitenApiClient.parseDeckDetail(detailJson, fallbackAuthor = "滝本竜彦", nowMillis = 1234L)
        assertEquals(42, detail.deckId)
        assertEquals(3.24, detail.difficulty ?: 0.0, 0.001)
        assertEquals(42100, detail.wordCount)
        assertEquals("滝本竜彦", detail.author)
        assertEquals(listOf("Drama", "Psychological"), detail.genres)
        assertEquals(30463, detail.anilistId)
        assertEquals("Lv 3.2", formatJitenDifficultyBadge(detail.difficulty))
        assertEquals("42.1k w", formatCompactWordCount(detail.wordCount))
    }

    @Test
    fun buildsValidYomitanNameDictionaryZipFromAnilistCharacters() {
        val anilistJson = """
            {
              "data": {
                "Media": {
                  "characters": {
                    "edges": [
                      {
                        "role": "MAIN",
                        "node": {
                          "name": { "native": "佐藤 達広", "full": "Tatsuhiro Satou" },
                          "description": "Main protagonist."
                        }
                      }
                    ]
                  }
                }
              }
            }
        """.trimIndent()
        val entries = JitenApiClient.parseAnilistCharacters(anilistJson)
        assertTrue(entries.any { it.term == "佐藤達広" })
        assertTrue(entries.any { it.term == "佐藤" })
        assertTrue(entries.any { it.term == "達広" })

        val zipBytes = JitenApiClient.buildYomitanNameDictionaryZip("NHK Names", entries)
        val fileNames = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                fileNames += entry.name
                entry = zis.nextEntry
            }
        }
        assertTrue("index.json" in fileNames)
        assertTrue("term_bank_1.json" in fileNames)
    }
}
