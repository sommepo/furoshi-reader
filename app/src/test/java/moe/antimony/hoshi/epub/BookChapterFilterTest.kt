package moe.antimony.hoshi.epub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookChapterFilterTest {
    @Test
    fun excludesCoverPrefaceLegalAndColophonButKeepsStoryChapters() {
        assertTrue(isNonStoryMatterChapter("OEBPS/p-cover.xhtml", "表紙", 10))
        assertTrue(isNonStoryMatterChapter("OEBPS/p-toc.xhtml", "目次", 120))
        assertTrue(isNonStoryMatterChapter("OEBPS/chapter0.xhtml", "はじめに", 450))
        assertTrue(isNonStoryMatterChapter("OEBPS/p-colophon.xhtml", "奥付", 280))
        assertTrue(isNonStoryMatterChapter("OEBPS/copyright.xhtml", "Copyright", 300))
        assertTrue(isNonStoryMatterChapter("OEBPS/img01.xhtml", null, 0))

        assertFalse(isNonStoryMatterChapter("OEBPS/p-001.xhtml", "第一章", 3200))
        assertFalse(isNonStoryMatterChapter("OEBPS/ch02.xhtml", "第2話 生徒会", 6500))
        assertFalse(isNonStoryMatterChapter("OEBPS/body01.xhtml", null, 4100))
    }

    @Test
    fun inChapterCharacterCountSkipsFrontMatterAndCountsOnlyStoryProgress() {
        val book = EpubBook(
            title = "NHKにようこそ!",
            chapters = listOf(
                EpubChapter(id = "c0", href = "p-cover.xhtml", mediaType = "application/xhtml+xml", html = ""),
                EpubChapter(id = "c1", href = "p-toc.xhtml", mediaType = "application/xhtml+xml", html = ""),
                EpubChapter(id = "c2", href = "ch1.xhtml", mediaType = "application/xhtml+xml", html = ""),
                EpubChapter(id = "c3", href = "ch2.xhtml", mediaType = "application/xhtml+xml", html = ""),
                EpubChapter(id = "c4", href = "p-colophon.xhtml", mediaType = "application/xhtml+xml", html = ""),
            ),
            toc = listOf(
                EpubTocItem(label = "表紙", href = "p-cover.xhtml"),
                EpubTocItem(label = "目次", href = "p-toc.xhtml"),
                EpubTocItem(label = "第一章", href = "ch1.xhtml"),
                EpubTocItem(label = "第二章", href = "ch2.xhtml"),
                EpubTocItem(label = "奥付", href = "p-colophon.xhtml"),
            ),
            bookInfo = BookInfo(
                characterCount = 10_200,
                chapterInfo = mapOf(
                    "p-cover.xhtml" to BookInfo.ChapterInfo(spineIndex = 0, chapterCount = 10, currentTotal = 10),
                    "p-toc.xhtml" to BookInfo.ChapterInfo(spineIndex = 1, chapterCount = 190, currentTotal = 200),
                    "ch1.xhtml" to BookInfo.ChapterInfo(spineIndex = 2, chapterCount = 3200, currentTotal = 3400),
                    "ch2.xhtml" to BookInfo.ChapterInfo(spineIndex = 3, chapterCount = 6500, currentTotal = 9900),
                    "p-colophon.xhtml" to BookInfo.ChapterInfo(spineIndex = 4, chapterCount = 300, currentTotal = 10_200),
                ),
            ),
        )

        // Reading cover/TOC counts 0 in-chapter characters.
        assertEquals(0, inChapterCharacterCount(book, chapterIndex = 0, progress = 1.0))
        assertEquals(0, inChapterCharacterCount(book, chapterIndex = 1, progress = 1.0))
        // Halfway through ch1 = 1600 chars; end of ch1 = 3200 chars.
        assertEquals(1600, inChapterCharacterCount(book, chapterIndex = 2, progress = 0.5))
        assertEquals(3200, inChapterCharacterCount(book, chapterIndex = 2, progress = 1.0))
        // End of ch2 = 9700 chars; colophon adds 0.
        assertEquals(9700, inChapterCharacterCount(book, chapterIndex = 3, progress = 1.0))
        assertEquals(9700, inChapterCharacterCount(book, chapterIndex = 4, progress = 1.0))
        assertEquals(9700, totalInChapterCharacters(book))
    }
}
