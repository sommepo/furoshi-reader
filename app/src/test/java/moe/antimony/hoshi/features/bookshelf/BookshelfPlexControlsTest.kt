package moe.antimony.hoshi.features.bookshelf

import java.io.File
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.features.jiten.BookJitenMetadata
import org.junit.Assert.assertEquals
import org.junit.Test

class BookshelfPlexControlsTest {
    private fun entry(id: String, title: String, author: String? = null, lastAccess: Double = 0.0) = BookEntry(
        root = File("/tmp/$id"),
        metadata = BookMetadata(id = id, title = title, author = author, lastAccess = lastAccess),
    )

    @Test
    fun sortsAndGroupsBooksByDifficultyAuthorGenreAndProgress() {
        val nhk = entry("nhk", "NHKにようこそ!", author = "滝本　竜彦", lastAccess = 100.0)
        val council = entry("sc", "生徒会の一存", author = "葵せきな", lastAccess = 200.0)
        val done = entry("done", "告白", author = null, lastAccess = 50.0)
        val progress = mapOf("nhk" to 0.4, "sc" to 0.0, "done" to 1.0)
        val jiten = mapOf(
            "nhk" to BookJitenMetadata(deckId = 1, difficulty = 3.2, wordCount = 42000, author = "", genres = listOf("4", "12")),
            "sc" to BookJitenMetadata(deckId = 2, difficulty = 2.1, wordCount = 28000, author = "", genres = listOf("3")),
            "done" to BookJitenMetadata(deckId = 3, difficulty = 4.6, wordCount = 55000, author = "湊かなえ", genres = listOf("Drama")),
        )

        val byDifficultyAsc = sortBooksPlex(listOf(nhk, council, done), jiten, BookshelfSortMode.DifficultyAsc, progress)
        assertEquals(listOf("sc", "nhk", "done"), byDifficultyAsc.map { it.metadata.id })

        val byWords = sortBooksPlex(listOf(nhk, council, done), jiten, BookshelfSortMode.WordCountDesc, progress)
        assertEquals(listOf("done", "nhk", "sc"), byWords.map { it.metadata.id })

        val diffGroups = groupBooksPlex(listOf(nhk, council, done), jiten, BookshelfGroupBy.Difficulty, BookshelfSortMode.DifficultyAsc, progress)
        assertEquals(listOf("Lv 2 · Easy", "Lv 3 · Intermediate", "Lv 5 · Advanced"), diffGroups.map { it.title })

        val authorGroups = groupBooksPlex(listOf(nhk, council, done), jiten, BookshelfGroupBy.Author, BookshelfSortMode.Title, progress)
        assertEquals(setOf("滝本 竜彦", "湊かなえ", "葵せきな"), authorGroups.map { it.title }.toSet())

        val genreGroups = groupBooksPlex(listOf(nhk, council, done), jiten, BookshelfGroupBy.Genre, BookshelfSortMode.Title, progress)
        assertEquals(listOf("Comedy", "Drama", "Psychological"), genreGroups.map { it.title })
        assertEquals(2, genreGroups.first { it.title == "Drama" }.books.size)

        val progressGroups = groupBooksPlex(listOf(nhk, council, done), jiten, BookshelfGroupBy.Progress, BookshelfSortMode.Recent, progress)
        assertEquals(listOf("Reading", "Unread", "Completed"), progressGroups.map { it.title })
    }
}
