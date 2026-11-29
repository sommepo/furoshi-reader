package moe.antimony.hoshi.epub

import kotlin.math.roundToInt

private val NonStoryHrefPatterns = listOf(
    "cover", "titlepage", "title-page", "p-cover", "p-titlepage", "p-fmatter",
    "toc", "p-toc", "nav", "navigation",
    "copyright", "colophon", "okuzuke", "p-colophon", "legal", "imprint",
    "caution", "credit", "p-caution", "p-ad", "advert", "sample", "promo",
    "frontmatter", "backmatter", "preface", "foreword", "afterword", "postscript",
)

private val NonStoryTitlePatterns = listOf(
    "表紙", "扉", "中扉", "口絵", "目次", "奥付", "著作権", "版権", "底本",
    "はじめに", "まえがき", "序文", "あとがき", "解説", "注意事項", "ご案内",
    "宣伝", "試し読み", "著者紹介", "著者略歴", "作品紹介", "既刊", "刊行",
    "cover", "title page", "table of contents", "contents", "copyright",
    "colophon", "legal", "preface", "foreword", "afterword", "postscript",
    "about the author", "acknowledgments", "acknowledgements", "dedication",
)

/**
 * Returns true when a spine item is front/back matter (cover, TOC, preface, legal/colophon,
 * afterword, ads, or empty image-only wrapper) rather than actual story chapters.
 */
internal fun isNonStoryMatterChapter(
    href: String,
    title: String?,
    chapterCharCount: Int,
): Boolean {
    if (chapterCharCount <= 0) return true
    val normalizedHref = href.substringAfterLast('/').substringBefore('#').lowercase()
    if (NonStoryHrefPatterns.any { token -> normalizedHref.contains(token) }) {
        return true
    }
    val normalizedTitle = title?.trim()?.lowercase().orEmpty()
    if (normalizedTitle.isNotEmpty() && NonStoryTitlePatterns.any { token -> normalizedTitle.contains(token) }) {
        return true
    }
    return false
}

/**
 * Counts only in-chapter characters up to ([chapterIndex], [progress]), excluding front/back matter
 * such as cover, preface, TOC, legal/copyright, and colophon.
 */
internal fun inChapterCharacterCount(
    book: EpubBook,
    chapterIndex: Int,
    progress: Double,
): Int {
    if (book.chapters.isEmpty()) return 0
    val clampedIndex = chapterIndex.coerceIn(0, book.chapters.lastIndex)
    val clampedProgress = progress.coerceIn(0.0, 1.0)
    val tocTitlesByHref = buildMap<String, String> {
        book.toc.forEach { entry ->
            val key = entry.href?.substringBefore('#').orEmpty()
            if (key.isNotBlank() && key !in this) {
                put(key, entry.label)
            }
        }
    }
    var total = 0
    for (index in 0..clampedIndex) {
        val chapter = book.chapters[index]
        val charCount = book.bookInfo.chapterInfo[chapter.href]?.chapterCount ?: 0
        val title = tocTitlesByHref[chapter.href.substringBefore('#')]
        if (isNonStoryMatterChapter(chapter.href, title, charCount)) continue
        total += if (index < clampedIndex) {
            charCount
        } else {
            (charCount * clampedProgress).roundToInt()
        }
    }
    return total.coerceAtLeast(0)
}

internal fun totalInChapterCharacters(book: EpubBook): Int =
    inChapterCharacterCount(book, book.chapters.lastIndex.coerceAtLeast(0), 1.0)
