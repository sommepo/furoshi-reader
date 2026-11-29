package moe.antimony.hoshi.features.bookshelf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.LocalHoshiUiDependencies
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.EpubBook

private val HtmlImageSrcRegex = Regex("""(?:src|href|xlink:href)\s*=\s*["']([^"']+\.(?:png|jpe?g|webp|gif))["']""", RegexOption.IGNORE_CASE)

internal data class BookReadGalleryData(
    val unlockedPaths: List<String>,
    val totalImageCount: Int,
)

/**
 * Extracts image paths that appear in chapters up to the reader's current bookmark position so the
 * gallery only reveals illustrations the user has already reached.
 */
internal fun extractReadSoFarGalleryImages(
    book: EpubBook,
    readChapterIndex: Int,
    readProgress: Double,
): BookReadGalleryData {
    val allImages = linkedSetOf<String>()
    val unlockedImages = linkedSetOf<String>()
    val maxChapter = readChapterIndex.coerceIn(-1, book.chapters.lastIndex)

    book.chapters.forEachIndexed { index, chapter ->
        val baseDir = chapter.href.substringBeforeLast('/', missingDelimiterValue = "")
        val matches = HtmlImageSrcRegex.findAll(chapter.html).toList()
        val htmlLength = chapter.html.length.coerceAtLeast(1)
        for (match in matches) {
            val rawRef = match.groupValues[1].substringBefore('#').substringBefore('?')
            val resolved = resolveRelativeEpubPath(baseDir, rawRef)
            allImages += resolved
            val reached = when {
                index < maxChapter -> true
                index == maxChapter -> {
                    if (readProgress >= 0.99) true
                    else if (readProgress <= 0.0) false
                    else (match.range.first.toDouble() / htmlLength.toDouble()) <= readProgress
                }
                else -> false
            }
            if (reached) {
                unlockedImages += resolved
            }
        }
    }
    val totalCount = maxOf(allImages.size, book.bookInfo.images.orEmpty().size)
    return BookReadGalleryData(
        unlockedPaths = unlockedImages.toList(),
        totalImageCount = totalCount,
    )
}

internal fun resolveRelativeEpubPath(baseDir: String, ref: String): String {
    val cleaned = ref.trim().replace('\\', '/')
    if (cleaned.startsWith("/")) return cleaned.trimStart('/')
    val combined = if (baseDir.isBlank()) cleaned else "$baseDir/$cleaned"
    return File(combined).normalize().invariantSeparatorsPath
}

@Composable
internal fun BookReadGalleryDialog(
    entry: BookEntry,
    onDismiss: () -> Unit,
) {
    val deps = LocalHoshiUiDependencies.current
    var loading by remember(entry.metadata.id) { mutableStateOf(true) }
    var parsedBook by remember(entry.metadata.id) { mutableStateOf<EpubBook?>(null) }
    var galleryData by remember(entry.metadata.id) { mutableStateOf<BookReadGalleryData?>(null) }

    LaunchedEffect(entry.metadata.id) {
        loading = true
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val book = deps.epubBookParser.parse(entry.root)
                val bookmark = deps.bookRepository.loadBookmark(entry.root)
                val readChapter = bookmark?.chapterIndex ?: -1
                val readProgress = bookmark?.progress ?: 0.0
                book to extractReadSoFarGalleryImages(book, readChapter, readProgress)
            }.getOrNull()
        }
        parsedBook = loaded?.first
        galleryData = loaded?.second
        loading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.displayTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        galleryData?.let { data ->
                            Text(
                                text = stringResource(
                                    R.string.bookshelf_read_gallery_progress,
                                    data.unlockedPaths.size,
                                    data.totalImageCount,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_close),
                        )
                    }
                }
                when {
                    loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    galleryData == null || galleryData!!.unlockedPaths.isEmpty() -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhotoLibrary,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = stringResource(R.string.bookshelf_read_gallery_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    else -> {
                        val book = parsedBook!!
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(galleryData!!.unlockedPaths, key = { it }) { path ->
                                ReadGalleryBitmapCard(book = book, path = path)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadGalleryBitmapCard(
    book: EpubBook,
    path: String,
) {
    var bitmap by remember(book, path) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(book, path) {
        bitmap = withContext(Dispatchers.IO) {
            book.readResource(path)?.let { bytes ->
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }
        }
    }
    val loaded = bitmap
    if (loaded != null) {
        val ratio = (loaded.width.toFloat() / loaded.height.toFloat()).coerceIn(0.4f, 2.5f)
        Image(
            bitmap = loaded,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(RoundedCornerShape(10.dp)),
        )
    }
}
