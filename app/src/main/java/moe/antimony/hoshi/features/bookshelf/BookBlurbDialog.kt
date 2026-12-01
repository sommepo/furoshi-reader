package moe.antimony.hoshi.features.bookshelf

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import moe.antimony.hoshi.LocalHoshiUiDependencies
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.features.jiten.BookBlurb
import moe.antimony.hoshi.features.jiten.BookJitenMetadata
import moe.antimony.hoshi.features.jiten.formatCompactWordCount
import moe.antimony.hoshi.features.jiten.formatJitenDifficultyBadge
import moe.antimony.hoshi.ui.HoshiAlertDialog

@Composable
internal fun BookBlurbDialog(
    entry: BookEntry,
    jitenMetadata: BookJitenMetadata?,
    onDismiss: () -> Unit,
) {
    val deps = LocalHoshiUiDependencies.current
    val scope = rememberCoroutineScope()
    val blurbsByBookId by deps.bookJitenStore.blurbsByBookId.collectAsStateWithLifecycle(
        initialValue = emptyMap(),
    )
    val storedBlurb = blurbsByBookId[entry.metadata.id]
    var fetchedBlurb by remember(entry.metadata.id) { mutableStateOf<BookBlurb?>(null) }
    var isLoading by remember(entry.metadata.id) { mutableStateOf(false) }
    var showJapanese by remember(entry.metadata.id) { mutableStateOf(false) }

    val activeBlurb = storedBlurb ?: fetchedBlurb

    LaunchedEffect(entry.metadata.id, storedBlurb) {
        if (storedBlurb == null || !storedBlurb.hasAny) {
            isLoading = true
            fetchedBlurb = runCatching {
                deps.bookJitenStore.fetchOrLoadBlurb(
                    bookId = entry.metadata.id,
                    bookTitle = entry.displayTitle,
                    author = entry.metadata.author.orEmpty(),
                )
            }.getOrNull()
            isLoading = false
        }
    }

    val hasEnglish = activeBlurb?.english?.isNotBlank() == true
    val hasJapanese = activeBlurb?.japanese?.isNotBlank() == true
    val effectiveShowJapanese = when {
        showJapanese && hasJapanese -> true
        !hasEnglish && hasJapanese -> true
        else -> false
    }

    HoshiAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = entry.displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        enabled = !isLoading,
                        onClick = {
                            scope.launch {
                                isLoading = true
                                fetchedBlurb = runCatching {
                                    deps.bookJitenStore.fetchOrLoadBlurb(
                                        bookId = entry.metadata.id,
                                        bookTitle = entry.displayTitle,
                                        author = entry.metadata.author.orEmpty(),
                                        forceRefresh = true,
                                    )
                                }.getOrNull()
                                isLoading = false
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.bookshelf_blurb_refresh),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                val metaSummary = listOfNotNull(
                    normalizeAuthorName(entry.metadata.author).ifBlank {
                        normalizeAuthorName(jitenMetadata?.author)
                    }.takeIf { it.isNotBlank() },
                    formatJitenDifficultyBadge(jitenMetadata?.difficulty),
                    jitenMetadata?.let { formatCompactWordCount(it.wordCount).takeIf { w -> w.isNotEmpty() } },
                ).joinToString(" · ")
                if (metaSummary.isNotBlank()) {
                    Text(
                        text = metaSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (hasEnglish && hasJapanese) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !effectiveShowJapanese,
                            onClick = { showJapanese = false },
                            label = { Text(stringResource(R.string.bookshelf_blurb_lang_en)) },
                        )
                        FilterChip(
                            selected = effectiveShowJapanese,
                            onClick = { showJapanese = true },
                            label = { Text(stringResource(R.string.bookshelf_blurb_lang_ja)) },
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                when {
                    isLoading && activeBlurb == null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        }
                    }
                    activeBlurb == null || !activeBlurb.hasAny -> {
                        Text(
                            text = stringResource(R.string.bookshelf_blurb_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> {
                        val body = if (effectiveShowJapanese) activeBlurb.japanese else activeBlurb.english
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (activeBlurb.source.isNotBlank()) {
                            Spacer(Modifier.height(12.dp))
                            HorizontalDivider()
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.bookshelf_blurb_source, activeBlurb.source),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}
