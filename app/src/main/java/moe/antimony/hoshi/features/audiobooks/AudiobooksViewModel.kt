package moe.antimony.hoshi.features.audiobooks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.di.DefaultDispatcher

data class AudiobooksUiState(
    val isLoading: Boolean = true,
    val books: List<AudiobookLibraryBook> = emptyList(),
    val query: String = "",
    val results: List<AudiobookSearchResult> = emptyList(),
    val expandedBookIds: Set<String> = emptySet(),
    val studyListUrl: String = "",
    val today: AudiobooksTodayState = AudiobooksTodayState.Unset,
    val listenedKeys: Set<String> = emptySet(),
    val scheduleDays: Map<LocalDate, GrammarDaySummary> = emptyMap(),
    val selectedDate: LocalDate = LocalDate.now(),
    val totalToListen: Int = 0,
    val dialogueLibraryUrl: String = "",
    val dialogueLibrary: DialogueLibraryState = DialogueLibraryState.Idle(),
) {
    val isSearching: Boolean
        get() = audiobookSearchTerms(query).isNotEmpty()
}

/** The Today section of the Audiobooks tab: the chapters for the IDs studied today. */
sealed interface AudiobooksTodayState {
    /** No study list link has been set. */
    data object Unset : AudiobooksTodayState

    data object Loading : AudiobooksTodayState

    data object Failed : AudiobooksTodayState

    data class Loaded(val list: StudyListChapters) : AudiobooksTodayState
}

/** What the Audiobooks tab knows about the server folder it can download books from. */
sealed interface DialogueLibraryState {
    /** [newBooks] books on the server are not on this device. */
    data class Idle(val newBooks: Int = 0) : DialogueLibraryState

    data class Downloading(val current: Int, val total: Int) : DialogueLibraryState

    /** The last check or download did not finish. */
    data object Failed : DialogueLibraryState
}

@HiltViewModel
internal class AudiobooksViewModel internal constructor(
    private val library: AudiobookLibrarySource,
    private val studyList: StudyListSource,
    private val dialogueLibrary: DialogueLibrarySource,
    private val searchDispatcher: CoroutineDispatcher,
    private val coroutineScope: CoroutineScope?,
) : ViewModel() {
    @Inject
    constructor(
        library: AudiobookLibraryRepository,
        studyList: StudyListRepository,
        dialogueLibrary: DialogueLibraryRepository,
        @DefaultDispatcher searchDispatcher: CoroutineDispatcher,
    ) : this(
        library = library,
        studyList = studyList,
        dialogueLibrary = dialogueLibrary,
        searchDispatcher = searchDispatcher,
        coroutineScope = null,
    )

    private val scope: CoroutineScope
        get() = coroutineScope ?: viewModelScope

    private val _uiState = MutableStateFlow(AudiobooksUiState())
    val uiState: StateFlow<AudiobooksUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var todayJob: Job? = null
    private var todayIds: List<String>? = null
    private var scheduleSnapshot: StudyScheduleSnapshot? = null
    private var dialogueJob: Job? = null

    init {
        scope.launch {
            dialogueLibrary.url.distinctUntilChanged().collect { url ->
                _uiState.update { it.copy(dialogueLibraryUrl = url) }
                checkDialogueLibrary()
            }
        }
        scope.launch {
            studyList.url.distinctUntilChanged().collect { url ->
                _uiState.update { it.copy(studyListUrl = url) }
                todayIds = null
                scheduleSnapshot = null
                loadToday()
            }
        }
        scope.launch {
            studyList.listenedChapterKeys.distinctUntilChanged().collect { listened ->
                _uiState.update { it.copy(listenedKeys = listened) }
                showToday()
            }
        }
    }

    fun reload() {
        loadJob?.cancel()
        loadJob = scope.launch {
            val books = runCatching { library.loadLibrary() }.getOrDefault(emptyList())
            _uiState.update { state ->
                state.copy(
                    isLoading = false,
                    books = books,
                    // A single audiobook has nothing to choose between, so show its chapters at once.
                    expandedBookIds = state.expandedBookIds.intersect(books.mapTo(mutableSetOf()) { it.id })
                        .ifEmpty { books.singleOrNull()?.let { setOf(it.id) }.orEmpty() },
                )
            }
            search()
            showToday()
            loadToday()
            checkDialogueLibrary()
        }
    }

    fun onDialogueLibraryUrlChange(url: String) {
        scope.launch { dialogueLibrary.setUrl(url) }
    }

    fun onDownloadDialogues() {
        val url = _uiState.value.dialogueLibraryUrl
        if (url.isBlank() || _uiState.value.dialogueLibrary is DialogueLibraryState.Downloading) return
        dialogueJob?.cancel()
        dialogueJob = scope.launch {
            _uiState.update { it.copy(dialogueLibrary = DialogueLibraryState.Downloading(current = 0, total = 0)) }
            val next = try {
                dialogueLibrary.downloadNew(url) { current, total ->
                    _uiState.update { it.copy(dialogueLibrary = DialogueLibraryState.Downloading(current, total)) }
                }
                DialogueLibraryState.Idle()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                DialogueLibraryState.Failed
            }
            _uiState.update { it.copy(dialogueLibrary = next) }
            // Books that did arrive show up even when a later one failed.
            reload()
        }
    }

    private fun checkDialogueLibrary() {
        if (_uiState.value.dialogueLibrary is DialogueLibraryState.Downloading) return
        dialogueJob?.cancel()
        val url = _uiState.value.dialogueLibraryUrl
        if (url.isBlank()) {
            _uiState.update { it.copy(dialogueLibrary = DialogueLibraryState.Idle()) }
            return
        }
        dialogueJob = scope.launch {
            val next = try {
                DialogueLibraryState.Idle(newBooks = dialogueLibrary.countNew(url))
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                DialogueLibraryState.Failed
            }
            _uiState.update { it.copy(dialogueLibrary = next) }
        }
    }

    fun onStudyListUrlChange(url: String) {
        scope.launch { studyList.setUrl(url) }
    }

    /** Fetches today's IDs and study history; chapters shown meanwhile stay until the answer arrives. */
    private fun loadToday() {
        todayJob?.cancel()
        val url = _uiState.value.studyListUrl
        if (url.isBlank()) {
            _uiState.update {
                it.copy(
                    today = AudiobooksTodayState.Unset,
                    scheduleDays = emptyMap(),
                    totalToListen = 0,
                )
            }
            return
        }
        if (todayIds == null) {
            _uiState.update { it.copy(today = AudiobooksTodayState.Loading) }
        }
        todayJob = scope.launch {
            val snapshot = try {
                studyList.loadSchedule(url)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
            if (snapshot != null) {
                scheduleSnapshot = snapshot
                todayIds = snapshot.todayIds
                showToday()
            } else if (todayIds == null) {
                _uiState.update { it.copy(today = AudiobooksTodayState.Failed) }
            }
        }
    }

    private fun showToday() {
        val ids = todayIds ?: return
        val snapshot = scheduleSnapshot
        _uiState.update { state ->
            val listened = state.listenedKeys
            val daySummaries = buildMap {
                snapshot?.days?.forEach { (date, record) ->
                    val chapters = studyListChapters(state.books, record.ids)
                    val listenedCount = chapters.chapters.count { audiobookChapterListenKey(it) in listened }
                    put(
                        date,
                        GrammarDaySummary(
                            date = date,
                            record = record,
                            chapters = chapters,
                            listenedCount = listenedCount,
                            status = grammarDayListeningStatus(chapters, listened),
                        ),
                    )
                }
            }
            val uniqueUnlistened = daySummaries.values
                .flatMap { it.chapters.chapters }
                .distinctBy { audiobookChapterListenKey(it) }
                .count { audiobookChapterListenKey(it) !in listened }
            state.copy(
                today = AudiobooksTodayState.Loaded(studyListChapters(state.books, ids)),
                scheduleDays = daySummaries,
                totalToListen = uniqueUnlistened,
            )
        }
    }

    fun onSelectDate(date: LocalDate) {
        _uiState.update { it.copy(selectedDate = date) }
    }

    fun onMarkChapterListened(result: AudiobookSearchResult) {
        scope.launch { studyList.markChapterListened(audiobookChapterListenKey(result)) }
    }

    fun onToggleChapterListened(result: AudiobookSearchResult) {
        scope.launch { studyList.toggleChapterListened(audiobookChapterListenKey(result)) }
    }

    fun unlistenedQueueForDay(date: LocalDate): List<AudiobookSearchResult> {
        val state = _uiState.value
        val summary = state.scheduleDays[date] ?: return emptyList()
        return summary.chapters.chapters.filter { audiobookChapterListenKey(it) !in state.listenedKeys }
    }

    fun unlistenedQueueAll(): List<AudiobookSearchResult> {
        val state = _uiState.value
        return state.scheduleDays.entries
            .sortedByDescending { it.key }
            .flatMap { it.value.chapters.chapters }
            .distinctBy { audiobookChapterListenKey(it) }
            .filter { audiobookChapterListenKey(it) !in state.listenedKeys }
    }

    fun onQueryChange(query: String) {
        if (query == _uiState.value.query) return
        _uiState.update { it.copy(query = query) }
        search()
    }

    fun onToggleBook(bookId: String) {
        _uiState.update { state ->
            state.copy(
                expandedBookIds = if (bookId in state.expandedBookIds) {
                    state.expandedBookIds - bookId
                } else {
                    state.expandedBookIds + bookId
                },
            )
        }
    }

    private fun search() {
        searchJob?.cancel()
        val state = _uiState.value
        searchJob = scope.launch {
            val results = withContext(searchDispatcher) {
                searchAudiobookLibrary(state.books, state.query)
            }
            _uiState.update { current ->
                if (current.query == state.query && current.books === state.books) {
                    current.copy(results = results)
                } else {
                    current
                }
            }
        }
    }
}
