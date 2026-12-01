package moe.antimony.hoshi.features.bookshelf

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.features.jiten.BookJitenMetadata
import moe.antimony.hoshi.features.jiten.formatCompactWordCount
import moe.antimony.hoshi.features.jiten.formatJitenDifficultyBadge
import moe.antimony.hoshi.features.jiten.mapJitenGenreLabel
import moe.antimony.hoshi.ui.HoshiDropdownMenu
import androidx.compose.material3.DropdownMenuItem

enum class BookshelfGroupBy {
    Shelves,
    Difficulty,
    Author,
    Genre,
    Progress,
}

enum class BookshelfSortMode {
    Recent,
    Title,
    DifficultyAsc,
    DifficultyDesc,
    WordCountDesc,
    ProgressDesc,
}

data class BookshelfPlexGroup(
    val key: String,
    val title: String,
    val books: List<BookEntry>,
)

internal fun sortBooksPlex(
    books: List<BookEntry>,
    jitenByBookId: Map<String, BookJitenMetadata>,
    sortMode: BookshelfSortMode,
    progressByBookId: Map<String, Double> = emptyMap(),
): List<BookEntry> = when (sortMode) {
    BookshelfSortMode.Recent -> books.sortedWith(
        compareByDescending<BookEntry> { it.metadata.lastAccess }.thenBy { it.displayTitle.lowercase() },
    )
    BookshelfSortMode.Title -> books.sortedBy { it.displayTitle.lowercase() }
    BookshelfSortMode.DifficultyAsc -> books.sortedWith(
        compareBy<BookEntry> { jitenByBookId[it.metadata.id]?.difficulty ?: Double.MAX_VALUE }
            .thenBy { it.displayTitle.lowercase() },
    )
    BookshelfSortMode.DifficultyDesc -> books.sortedWith(
        compareByDescending<BookEntry> { jitenByBookId[it.metadata.id]?.difficulty ?: -1.0 }
            .thenBy { it.displayTitle.lowercase() },
    )
    BookshelfSortMode.WordCountDesc -> books.sortedWith(
        compareByDescending<BookEntry> { jitenByBookId[it.metadata.id]?.wordCount ?: -1 }
            .thenBy { it.displayTitle.lowercase() },
    )
    BookshelfSortMode.ProgressDesc -> books.sortedWith(
        compareByDescending<BookEntry> { progressByBookId[it.metadata.id] ?: 0.0 }
            .thenByDescending { it.metadata.lastAccess },
    )
}

internal fun normalizeAuthorName(raw: String?): String =
    raw.orEmpty()
        .replace('\u3000', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()

internal fun groupBooksPlex(
    books: List<BookEntry>,
    jitenByBookId: Map<String, BookJitenMetadata>,
    groupBy: BookshelfGroupBy,
    sortMode: BookshelfSortMode,
    progressByBookId: Map<String, Double> = emptyMap(),
): List<BookshelfPlexGroup> {
    val sorted = sortBooksPlex(books, jitenByBookId, sortMode, progressByBookId)
    val grouped: Map<String, List<BookEntry>> = when (groupBy) {
        BookshelfGroupBy.Shelves -> return emptyList()
        BookshelfGroupBy.Difficulty -> {
            val order = listOf(
                "Lv 1 · Beginner",
                "Lv 2 · Easy",
                "Lv 3 · Intermediate",
                "Lv 4 · Upper-Int",
                "Lv 5 · Advanced",
                "Unrated",
            )
            val buckets = sorted.groupBy { jitenByBookId[it.metadata.id]?.difficultyBand ?: "Unrated" }
            order.mapNotNull { band -> buckets[band]?.let { band to it } }.toMap()
        }
        BookshelfGroupBy.Author -> {
            sorted.groupBy { entry ->
                normalizeAuthorName(entry.metadata.author).ifBlank {
                    normalizeAuthorName(jitenByBookId[entry.metadata.id]?.author)
                }.ifBlank { "Unknown Author" }
            }.toSortedMap(compareBy<String> { it == "Unknown Author" }.thenBy { it.lowercase() })
        }
        BookshelfGroupBy.Genre -> {
            val map = linkedMapOf<String, MutableList<BookEntry>>()
            for (book in sorted) {
                val genres = jitenByBookId[book.metadata.id]?.genres.orEmpty()
                    .map { mapJitenGenreLabel(it) }
                    .distinct()
                    .ifEmpty { listOf("Untagged") }
                for (genre in genres) {
                    map.getOrPut(genre) { mutableListOf() } += book
                }
            }
            map.toSortedMap(compareBy<String> { it == "Untagged" }.thenBy { it.lowercase() })
        }
        BookshelfGroupBy.Progress -> {
            val order = listOf("Reading", "Unread", "Completed")
            val buckets = sorted.groupBy { entry ->
                val p = progressByBookId[entry.metadata.id] ?: 0.0
                when {
                    p >= 0.999 -> "Completed"
                    p > 0.0 -> "Reading"
                    else -> "Unread"
                }
            }
            order.mapNotNull { label -> buckets[label]?.let { label to it } }.toMap()
        }
    }
    return grouped.map { (title, list) ->
        BookshelfPlexGroup(key = "${groupBy.name}:$title", title = title, books = list)
    }
}

@Composable
internal fun BookshelfPlexFilterBar(
    groupBy: BookshelfGroupBy,
    sortMode: BookshelfSortMode,
    horizontalPaddingDp: Int,
    onGroupByChange: (BookshelfGroupBy) -> Unit,
    onSortModeChange: (BookshelfSortMode) -> Unit,
    onEnrichAllClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = horizontalPaddingDp.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            FilterChip(
                selected = sortMode != BookshelfSortMode.Recent,
                onClick = { sortMenuExpanded = true },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Sort,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = {
                    Text(
                        text = when (sortMode) {
                            BookshelfSortMode.Recent -> stringResource(R.string.bookshelf_sort_recent)
                            BookshelfSortMode.Title -> stringResource(R.string.bookshelf_sort_title)
                            BookshelfSortMode.DifficultyAsc -> stringResource(R.string.bookshelf_sort_difficulty_asc)
                            BookshelfSortMode.DifficultyDesc -> stringResource(R.string.bookshelf_sort_difficulty_desc)
                            BookshelfSortMode.WordCountDesc -> stringResource(R.string.bookshelf_sort_words)
                            BookshelfSortMode.ProgressDesc -> stringResource(R.string.bookshelf_sort_progress)
                        },
                        maxLines = 1,
                    )
                },
            )
            HoshiDropdownMenu(
                expanded = sortMenuExpanded,
                onDismissRequest = { sortMenuExpanded = false },
            ) {
                BookshelfSortMode.entries.forEach { mode ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                when (mode) {
                                    BookshelfSortMode.Recent -> stringResource(R.string.bookshelf_sort_recent)
                                    BookshelfSortMode.Title -> stringResource(R.string.bookshelf_sort_title)
                                    BookshelfSortMode.DifficultyAsc -> stringResource(R.string.bookshelf_sort_difficulty_asc)
                                    BookshelfSortMode.DifficultyDesc -> stringResource(R.string.bookshelf_sort_difficulty_desc)
                                    BookshelfSortMode.WordCountDesc -> stringResource(R.string.bookshelf_sort_words)
                                    BookshelfSortMode.ProgressDesc -> stringResource(R.string.bookshelf_sort_progress)
                                },
                            )
                        },
                        onClick = {
                            sortMenuExpanded = false
                            onSortModeChange(mode)
                        },
                    )
                }
            }
        }
        BookshelfGroupBy.entries.forEach { option ->
            FilterChip(
                selected = groupBy == option,
                onClick = { onGroupByChange(option) },
                label = {
                    Text(
                        text = when (option) {
                            BookshelfGroupBy.Shelves -> stringResource(R.string.bookshelf_group_shelves)
                            BookshelfGroupBy.Difficulty -> stringResource(R.string.bookshelf_group_difficulty)
                            BookshelfGroupBy.Author -> stringResource(R.string.bookshelf_group_author)
                            BookshelfGroupBy.Genre -> stringResource(R.string.bookshelf_group_genre)
                            BookshelfGroupBy.Progress -> stringResource(R.string.bookshelf_group_progress)
                        },
                        maxLines = 1,
                    )
                },
            )
        }
        FilterChip(
            selected = false,
            onClick = onEnrichAllClick,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            },
            label = { Text(stringResource(R.string.jiten_enrich_all)) },
        )
    }
}

@Composable
internal fun BookJitenBadgeRow(
    metadata: BookJitenMetadata?,
    modifier: Modifier = Modifier,
) {
    if (metadata == null) return
    val difficultyText = formatJitenDifficultyBadge(metadata.difficulty)
    val wordsText = formatCompactWordCount(metadata.wordCount)
    if (difficultyText == null && wordsText.isEmpty()) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        difficultyText?.let { badge ->
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)),
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }
        }
        if (wordsText.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Text(
                    text = wordsText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
internal fun BookLongPressActionDialog(
    entry: BookEntry,
    jitenMetadata: BookJitenMetadata?,
    onDismiss: () -> Unit,
    onOpenReadGallery: () -> Unit,
    onEnrichJiten: () -> Unit,
    onDownloadNameDict: () -> Unit,
    onMoveToShelf: () -> Unit,
    onSelectMultiple: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = entry.displayTitle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                )
                if (jitenMetadata != null) {
                    val details = listOfNotNull(
                        formatJitenDifficultyBadge(jitenMetadata.difficulty),
                        formatCompactWordCount(jitenMetadata.wordCount).takeIf { it.isNotEmpty() },
                        jitenMetadata.author.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    if (details.isNotBlank()) {
                        Text(
                            text = details,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        text = {
            Column {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.bookshelf_action_read_gallery)) },
                    leadingContent = { Icon(Icons.Rounded.PhotoLibrary, contentDescription = null) },
                    modifier = Modifier.clickable {
                        onDismiss()
                        onOpenReadGallery()
                    },
                )
                HorizontalDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.bookshelf_action_enrich_jiten)) },
                    leadingContent = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                    modifier = Modifier.clickable {
                        onDismiss()
                        onEnrichJiten()
                    },
                )
                HorizontalDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.bookshelf_action_download_name_dict)) },
                    leadingContent = { Icon(Icons.Rounded.MenuBook, contentDescription = null) },
                    modifier = Modifier.clickable {
                        onDismiss()
                        onDownloadNameDict()
                    },
                )
                HorizontalDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.bookshelf_move)) },
                    leadingContent = { Icon(Icons.Rounded.DriveFileMove, contentDescription = null) },
                    modifier = Modifier.clickable {
                        onDismiss()
                        onMoveToShelf()
                    },
                )
                HorizontalDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.bookshelf_action_select_multiple)) },
                    leadingContent = { Icon(Icons.Rounded.CheckBox, contentDescription = null) },
                    modifier = Modifier.clickable {
                        onDismiss()
                        onSelectMultiple()
                    },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

@Composable
internal fun BookshelfMultiSelectBar(
    selectedCount: Int,
    shelves: List<moe.antimony.hoshi.epub.BookShelf>,
    onMoveSelectedBooks: (String?) -> Unit,
    onCreateShelfForSelectedBooks: () -> Unit,
    onEnrichSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    onClearSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var moveMenuExpanded by remember { mutableStateOf(false) }
    Surface(
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 12.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 4.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "$selectedCount",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
            Box {
                IconButton(onClick = { moveMenuExpanded = true }) {
                    Icon(
                        Icons.Rounded.DriveFileMove,
                        contentDescription = stringResource(R.string.bookshelf_move_selected_books),
                    )
                }
                HoshiDropdownMenu(
                    expanded = moveMenuExpanded,
                    onDismissRequest = { moveMenuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bookshelf_no_shelf)) },
                        onClick = {
                            moveMenuExpanded = false
                            onMoveSelectedBooks(null)
                        },
                    )
                    shelves.forEach { shelf ->
                        DropdownMenuItem(
                            text = { Text(shelf.name) },
                            onClick = {
                                moveMenuExpanded = false
                                onMoveSelectedBooks(shelf.name)
                            },
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bookshelf_new_shelf)) },
                        onClick = {
                            moveMenuExpanded = false
                            onCreateShelfForSelectedBooks()
                        },
                    )
                }
            }
            IconButton(onClick = onEnrichSelected) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = stringResource(R.string.bookshelf_action_enrich_jiten))
            }
            IconButton(onClick = onDeleteSelected) {
                Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.action_delete))
            }
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = onClearSelection) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
            }
        }
    }
}
