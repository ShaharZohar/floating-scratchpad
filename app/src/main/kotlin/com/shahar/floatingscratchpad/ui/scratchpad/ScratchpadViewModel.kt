package com.shahar.floatingscratchpad.ui.scratchpad

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shahar.floatingscratchpad.data.DataStoreScratchpadRepository
import com.shahar.floatingscratchpad.data.ScratchpadStore
import com.shahar.floatingscratchpad.domain.FormatStyle
import com.shahar.floatingscratchpad.domain.InlineSpan
import com.shahar.floatingscratchpad.domain.MidnightResetPolicy
import com.shahar.floatingscratchpad.domain.RichTextEngine
import com.shahar.floatingscratchpad.domain.ScratchpadDocument
import com.shahar.floatingscratchpad.worker.MidnightClearScheduler
import com.shahar.floatingscratchpad.worker.WorkManagerMidnightClearScheduler
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * UI state for the Floating Rich-Text Scratchpad screen.
 */
data class ScratchpadUiState(
    val isLoaded: Boolean = false,
    val persistedText: String = "",
    val documentVersion: Int = 0,
    val spans: List<InlineSpan> = emptyList(),
    val activeTypingStyles: Set<FormatStyle> = emptySet(),
    val isEphemeralMode: Boolean = false,
    val countdownToMidnight: String = "",
    val lastClearedDocument: ScratchpadDocument? = null,
    val snackbarMessage: String? = null,
    val lastUpdatedEpochMillis: Long = 0L,
)

/**
 * ViewModel coordinating inline rich-text spans, checklist edits, debounced DataStore persistence,
 * and midnight ephemeral auto-clear.
 */
class ScratchpadViewModel(
    private val store: ScratchpadStore,
    private val scheduler: MidnightClearScheduler,
    private val noteId: String = ScratchpadStore.DEFAULT_NOTE_ID,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {
    private val _uiState = MutableStateFlow(ScratchpadUiState())
    val uiState: StateFlow<ScratchpadUiState> = _uiState.asStateFlow()

    private var saveJob: Job? = null
    private var latestText: String = ""

    init {
        loadInitialState()
    }

    private fun loadInitialState() {
        viewModelScope.launch {
            val doc = store.getDocument(noteId)
            val ephemeralEnabled = store.isEphemeralModeEnabled()
            val now = clock()
            val countdown = MidnightResetPolicy.formatCountdownToMidnight(now, zoneId)

            if (
                MidnightResetPolicy.shouldAutoClear(
                    lastModifiedEpochMillis = doc.updatedAtEpochMillis,
                    nowEpochMillis = now,
                    isEphemeralEnabled = ephemeralEnabled,
                    hasContent = doc.hasContent,
                    zoneId = zoneId,
                )
            ) {
                store.clearDocument(now, noteId)
                scheduler.scheduleNextMidnightClear()
                latestText = ""
                _uiState.value =
                    ScratchpadUiState(
                        isLoaded = true,
                        persistedText = "",
                        documentVersion = 1,
                        spans = emptyList(),
                        isEphemeralMode = ephemeralEnabled,
                        countdownToMidnight = countdown,
                        lastClearedDocument = doc,
                        snackbarMessage = "Fresh pad — cleared at midnight",
                        lastUpdatedEpochMillis = now,
                    )
            } else {
                latestText = doc.text
                if (ephemeralEnabled) {
                    scheduler.scheduleNextMidnightClear()
                }
                _uiState.value =
                    ScratchpadUiState(
                        isLoaded = true,
                        persistedText = doc.text,
                        documentVersion = 1,
                        spans = RichTextEngine.normalizeSpans(doc.spans, doc.text.length),
                        isEphemeralMode = ephemeralEnabled,
                        countdownToMidnight = countdown,
                        lastUpdatedEpochMillis = doc.updatedAtEpochMillis,
                    )
            }
        }
    }

    /**
     * Evaluates whether a local midnight boundary was crossed while the app was backgrounded
     * or the device was asleep, wiping stale ephemeral notes immediately on resume.
     */
    fun checkMidnightRollover() {
        val current = _uiState.value
        if (!current.isLoaded) return

        val now = clock()
        val countdown = MidnightResetPolicy.formatCountdownToMidnight(now, zoneId)
        val hasContent = latestText.isNotBlank()

        if (
            MidnightResetPolicy.shouldAutoClear(
                lastModifiedEpochMillis = current.lastUpdatedEpochMillis,
                nowEpochMillis = now,
                isEphemeralEnabled = current.isEphemeralMode,
                hasContent = hasContent,
                zoneId = zoneId,
            )
        ) {
            val snapshot =
                ScratchpadDocument(
                    text = latestText,
                    spans = current.spans,
                    updatedAtEpochMillis = current.lastUpdatedEpochMillis,
                )
            latestText = ""
            saveJob?.cancel()
            viewModelScope.launch {
                store.clearDocument(now, noteId)
                scheduler.scheduleNextMidnightClear()
            }
            _uiState.update { state ->
                state.copy(
                    persistedText = "",
                    documentVersion = state.documentVersion + 1,
                    spans = emptyList(),
                    activeTypingStyles = emptySet(),
                    countdownToMidnight = countdown,
                    lastClearedDocument = snapshot,
                    snackbarMessage = "Fresh pad — cleared at midnight",
                    lastUpdatedEpochMillis = now,
                )
            }
        } else {
            _uiState.update { it.copy(countdownToMidnight = countdown) }
        }
    }

    /**
     * Reconciles inline spans when the editor text changes.
     * Returns a [RichTextEngine.ChecklistEditResult] when pressing Enter triggers
     * checklist auto-continuation or exit so the caller can update `TextFieldState` cleanly.
     */
    fun onTextEdited(
        oldText: String,
        newText: String,
        cursorOffset: Int,
    ): RichTextEngine.ChecklistEditResult? {
        val current = _uiState.value
        val adjustedSpans =
            RichTextEngine.adjustSpansForEdit(
                oldText = oldText,
                newText = newText,
                spans = current.spans,
                activeTypingStyles = current.activeTypingStyles,
            )

        val checklistTransition =
            RichTextEngine.handleChecklistNewline(
                oldText = oldText,
                newText = newText,
                spans = adjustedSpans,
                cursorOffset = cursorOffset,
            )

        val finalText = checklistTransition?.text ?: newText
        val finalSpans = checklistTransition?.spans ?: adjustedSpans
        val now = clock()
        latestText = finalText

        _uiState.update { state ->
            state.copy(
                spans = finalSpans,
                lastUpdatedEpochMillis = now,
            )
        }
        scheduleDebouncedSave(finalText, finalSpans, now)
        return checklistTransition
    }

    /**
     * Toggles [style] on the active selection, or toggles the typing style when collapsed.
     */
    fun toggleFormatStyle(
        style: FormatStyle,
        selectionStart: Int,
        selectionEnd: Int,
        currentText: String,
    ) {
        val current = _uiState.value
        if (selectionStart == selectionEnd) {
            val updatedTyping =
                if (style in current.activeTypingStyles) {
                    current.activeTypingStyles - style
                } else {
                    current.activeTypingStyles + style
                }
            _uiState.update { it.copy(activeTypingStyles = updatedTyping) }
        } else {
            val updatedSpans =
                RichTextEngine.toggleStyle(
                    spans = current.spans,
                    selectionStart = selectionStart,
                    selectionEnd = selectionEnd,
                    style = style,
                    textLength = currentText.length,
                )
            val now = clock()
            latestText = currentText
            _uiState.update { state ->
                state.copy(
                    spans = updatedSpans,
                    lastUpdatedEpochMillis = now,
                )
            }
            scheduleDebouncedSave(currentText, updatedSpans, now)
        }
    }

    /**
     * Inserts or removes a bulleted checklist prefix (`☐ `) on the current line.
     */
    fun toggleChecklistLine(
        currentText: String,
        cursorOffset: Int,
    ): RichTextEngine.ChecklistEditResult {
        val result =
            RichTextEngine.toggleChecklistOnLine(
                text = currentText,
                spans = _uiState.value.spans,
                cursorOffset = cursorOffset,
            )
        val now = clock()
        latestText = result.text
        _uiState.update { state ->
            state.copy(
                spans = result.spans,
                lastUpdatedEpochMillis = now,
            )
        }
        scheduleDebouncedSave(result.text, result.spans, now)
        return result
    }

    /**
     * Toggles the checkmark (`☐ ` <-> `☑ `) on the current line.
     */
    fun toggleCheckmarkLine(
        currentText: String,
        cursorOffset: Int,
    ): RichTextEngine.ChecklistEditResult {
        val result =
            RichTextEngine.toggleCheckmarkOnLine(
                text = currentText,
                spans = _uiState.value.spans,
                cursorOffset = cursorOffset,
            )
        val now = clock()
        latestText = result.text
        _uiState.update { state ->
            state.copy(
                spans = result.spans,
                lastUpdatedEpochMillis = now,
            )
        }
        scheduleDebouncedSave(result.text, result.spans, now)
        return result
    }

    /**
     * Enables or disables Midnight Ephemeral Mode and updates WorkManager scheduling.
     */
    fun setEphemeralMode(enabled: Boolean) {
        val now = clock()
        val countdown = MidnightResetPolicy.formatCountdownToMidnight(now, zoneId)
        _uiState.update { state ->
            state.copy(
                isEphemeralMode = enabled,
                countdownToMidnight = countdown,
                snackbarMessage =
                    if (enabled) {
                        "Ephemeral mode on — clears at midnight ($countdown)"
                    } else {
                        "Ephemeral mode off — notes stay saved"
                    },
            )
        }
        viewModelScope.launch {
            store.setEphemeralMode(enabled)
            if (enabled) {
                scheduler.scheduleNextMidnightClear()
            } else {
                scheduler.cancelScheduledClear()
            }
        }
    }

    /**
     * Immediately clears the scratchpad, keeping a single-step Undo snapshot in memory.
     */
    fun clearNow(currentText: String) {
        if (currentText.isEmpty() && _uiState.value.spans.isEmpty()) return
        val now = clock()
        val snapshot =
            ScratchpadDocument(
                text = currentText,
                spans = _uiState.value.spans,
                updatedAtEpochMillis = _uiState.value.lastUpdatedEpochMillis,
            )
        latestText = ""
        saveJob?.cancel()
        viewModelScope.launch {
            store.clearDocument(now, noteId)
        }
        _uiState.update { state ->
            state.copy(
                persistedText = "",
                documentVersion = state.documentVersion + 1,
                spans = emptyList(),
                activeTypingStyles = emptySet(),
                lastClearedDocument = snapshot,
                snackbarMessage = "Scratchpad cleared",
                lastUpdatedEpochMillis = now,
            )
        }
    }

    /**
     * Restores the most recently cleared scratchpad document.
     */
    fun undoClear() {
        val snapshot = _uiState.value.lastClearedDocument ?: return
        val now = clock()
        val restored = snapshot.copy(updatedAtEpochMillis = now)
        latestText = restored.text
        saveJob?.cancel()
        viewModelScope.launch {
            store.saveDocument(restored, noteId)
        }
        _uiState.update { state ->
            state.copy(
                persistedText = restored.text,
                documentVersion = state.documentVersion + 1,
                spans = restored.spans,
                lastClearedDocument = null,
                snackbarMessage = null,
                lastUpdatedEpochMillis = now,
            )
        }
    }

    fun dismissSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    /**
     * Flushes any pending debounced write immediately (called on lifecycle pause/stop).
     */
    fun flushSave(currentText: String) {
        saveJob?.cancel()
        latestText = currentText
        val spans = _uiState.value.spans
        val now = clock()
        viewModelScope.launch {
            store.saveDocument(
                document =
                    ScratchpadDocument(
                        text = currentText,
                        spans = spans,
                        updatedAtEpochMillis = now,
                    ),
                noteId = noteId,
            )
        }
    }

    private fun scheduleDebouncedSave(
        text: String,
        spans: List<InlineSpan>,
        timestamp: Long,
    ) {
        saveJob?.cancel()
        saveJob =
            viewModelScope.launch {
                delay(SAVE_DEBOUNCE_MILLIS)
                store.saveDocument(
                    document =
                        ScratchpadDocument(
                            text = text,
                            spans = spans,
                            updatedAtEpochMillis = timestamp,
                        ),
                    noteId = noteId,
                )
            }
    }

    companion object {
        private const val SAVE_DEBOUNCE_MILLIS = 300L

        fun factory(
            context: Context,
            noteId: String = ScratchpadStore.DEFAULT_NOTE_ID,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val appContext = context.applicationContext
                    return ScratchpadViewModel(
                        store = DataStoreScratchpadRepository.getInstance(appContext),
                        scheduler = WorkManagerMidnightClearScheduler(appContext),
                        noteId = noteId,
                    ) as T
                }
            }
    }
}
