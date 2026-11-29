package moe.antimony.hoshi.features.bookshelf

import moe.antimony.hoshi.epub.BookInfo
import moe.antimony.hoshi.epub.EpubBook
import moe.antimony.hoshi.epub.EpubChapter
import org.junit.Assert.assertEquals
import org.junit.Test

class BookReadGalleryTest {
    @Test
    fun extractsOnlyImagesUpToReadPositionAndHidesLaterChapterSpoilers() {
        val book = EpubBook(
            title = "Test",
            chapters = listOf(
                EpubChapter(id = "c1", href = "OEBPS/ch1.xhtml", mediaType = "application/xhtml+xml", html = "<p>Hi</p><img src=\"../images/img1.jpg\"/>"),
                EpubChapter(id = "c2", href = "OEBPS/ch2.xhtml", mediaType = "application/xhtml+xml", html = "<img src=\"../images/img2.png\"/>" + "a".repeat(200) + "<img src=\"../images/img3.png\"/>"),
                EpubChapter(id = "c3", href = "OEBPS/ch3.xhtml", mediaType = "application/xhtml+xml", html = "<img src=\"../images/spoiler.jpg\"/>"),
            ),
            bookInfo = BookInfo(characterCount = 1000, chapterInfo = emptyMap()),
        )

        val unread = extractReadSoFarGalleryImages(book, readChapterIndex = 0, readProgress = 0.0)
        assertEquals(emptyList<String>(), unread.unlockedPaths)
        assertEquals(4, unread.totalImageCount)

        val midCh2 = extractReadSoFarGalleryImages(book, readChapterIndex = 1, readProgress = 0.5)
        assertEquals(listOf("images/img1.jpg", "images/img2.png"), midCh2.unlockedPaths)
        assertEquals(4, midCh2.totalImageCount)

        val finished = extractReadSoFarGalleryImages(book, readChapterIndex = 2, readProgress = 1.0)
        assertEquals(4, finished.unlockedPaths.size)
    }
}
