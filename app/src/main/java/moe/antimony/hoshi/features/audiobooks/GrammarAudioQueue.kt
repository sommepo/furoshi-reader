package moe.antimony.hoshi.features.audiobooks

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-memory queue of grammar audiobook chapters to auto-chain when the user starts an
 * unlistened listening session from the Grammar Audios heatmap.
 */
object GrammarAudioQueue {
    private val _remaining = MutableStateFlow<List<AudiobookOpenRequest>>(emptyList())
    val remaining: StateFlow<List<AudiobookOpenRequest>> = _remaining.asStateFlow()

    fun start(items: List<AudiobookOpenRequest>): AudiobookOpenRequest? {
        if (items.isEmpty()) {
            _remaining.value = emptyList()
            return null
        }
        _remaining.value = items.drop(1)
        return items.first()
    }

    fun popNext(): AudiobookOpenRequest? {
        val current = _remaining.value
        if (current.isEmpty()) return null
        _remaining.value = current.drop(1)
        return current.first()
    }

    fun clear() {
        _remaining.value = emptyList()
    }
}
