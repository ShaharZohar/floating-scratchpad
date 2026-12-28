package com.shahar.floatingscratchpad.ui.scratchpad

import com.shahar.floatingscratchpad.data.ScratchpadStore
import com.shahar.floatingscratchpad.domain.FormatStyle
import com.shahar.floatingscratchpad.domain.InlineSpan
import com.shahar.floatingscratchpad.domain.ScratchpadDocument
import com.shahar.floatingscratchpad.worker.MidnightClearScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class ScratchpadViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val utc = ZoneId.of("UTC")

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `ephemeral rollover on startup clears stale note and allows undo recovery`() =
        runTest {
            val yesterday = ZonedDateTime.of(2026, 12, 27, 22, 0, 0, 0, utc).toInstant().toEpochMilli()
            val today = ZonedDateTime.of(2026, 12, 28, 7, 30, 0, 0, utc).toInstant().toEpochMilli()
            val store =
                FakeScratchpadStore(
                    initialDoc = ScratchpadDocument("Temp code 4829", listOf(InlineSpan(10, 14, FormatStyle.BOLD)), yesterday),
                    initialEphemeral = true,
                )
            val scheduler = FakeMidnightClearScheduler()

            val viewModel =
                ScratchpadViewModel(
                    store = store,
                    scheduler = scheduler,
                    clock = { today },
                    zoneId = utc,
                )
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.isLoaded)
            assertEquals("", viewModel.uiState.value.persistedText)
            assertTrue(viewModel.uiState.value.spans.isEmpty())
            assertEquals(1, scheduler.scheduleCount)

            // Verify Undo recovers the midnight-cleared note cleanly
            viewModel.undoClear()
            advanceUntilIdle()
            assertEquals("Temp code 4829", viewModel.uiState.value.persistedText)
            assertEquals(listOf(InlineSpan(10, 14, FormatStyle.BOLD)), viewModel.uiState.value.spans)
        }

    @Test
    fun `toggling ephemeral mode schedules and cancels midnight worker`() =
        runTest {
            val now = ZonedDateTime.of(2026, 12, 28, 20, 0, 0, 0, utc).toInstant().toEpochMilli()
            val store = FakeScratchpadStore()
            val scheduler = FakeMidnightClearScheduler()
            val viewModel =
                ScratchpadViewModel(
                    store = store,
                    scheduler = scheduler,
                    clock = { now },
                    zoneId = utc,
                )
            advanceUntilIdle()

            viewModel.setEphemeralMode(true)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isEphemeralMode)
            assertEquals(1, scheduler.scheduleCount)

            viewModel.setEphemeralMode(false)
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isEphemeralMode)
            assertEquals(1, scheduler.cancelCount)
        }

    @Test
    fun `formatting bold and checklist persists to store`() =
        runTest {
            val now = ZonedDateTime.of(2026, 12, 28, 19, 0, 0, 0, utc).toInstant().toEpochMilli()
            val store = FakeScratchpadStore()
            val scheduler = FakeMidnightClearScheduler()
            val viewModel =
                ScratchpadViewModel(
                    store = store,
                    scheduler = scheduler,
                    clock = { now },
                    zoneId = utc,
                )
            advanceUntilIdle()

            viewModel.onTextEdited("", "Call Sam", 8)
            viewModel.toggleFormatStyle(FormatStyle.BOLD, 5, 8, "Call Sam")
            advanceUntilIdle()

            assertEquals(listOf(InlineSpan(5, 8, FormatStyle.BOLD)), store.getDocument().spans)

            val checklist = viewModel.toggleChecklistLine("Call Sam", 8)
            advanceUntilIdle()
            assertEquals("☐ Call Sam", checklist.text)
            assertEquals("☐ Call Sam", store.getDocument().text)
        }

    @Test
    fun `multiple floating note IDs persist independently`() =
        runTest {
            val now = ZonedDateTime.of(2026, 12, 28, 20, 0, 0, 0, utc).toInstant().toEpochMilli()
            val store = FakeScratchpadStore()
            val scheduler = FakeMidnightClearScheduler()

            val vmA = ScratchpadViewModel(store, scheduler, noteId = "note-a", clock = { now }, zoneId = utc)
            val vmB = ScratchpadViewModel(store, scheduler, noteId = "note-b", clock = { now }, zoneId = utc)
            advanceUntilIdle()

            vmA.onTextEdited("", "Browser note", 12)
            vmB.onTextEdited("", "Call note", 9)
            advanceUntilIdle()

            assertEquals("Browser note", store.getDocument("note-a").text)
            assertEquals("Call note", store.getDocument("note-b").text)
        }

    private class FakeScratchpadStore(
        initialDoc: ScratchpadDocument = ScratchpadDocument(),
        initialEphemeral: Boolean = false,
    ) : ScratchpadStore {
        private val docs = mutableMapOf(ScratchpadStore.DEFAULT_NOTE_ID to initialDoc)
        private val docFlow = MutableStateFlow(initialDoc)
        private val ephemeralFlow = MutableStateFlow(initialEphemeral)

        override val documentFlow: Flow<ScratchpadDocument> = docFlow
        override val ephemeralModeFlow: Flow<Boolean> = ephemeralFlow

        override suspend fun getDocument(noteId: String): ScratchpadDocument =
            docs[noteId] ?: ScratchpadDocument()

        override suspend fun isEphemeralModeEnabled(): Boolean = ephemeralFlow.value

        override suspend fun saveDocument(
            document: ScratchpadDocument,
            noteId: String,
        ) {
            docs[noteId] = document
            if (noteId == ScratchpadStore.DEFAULT_NOTE_ID) {
                docFlow.value = document
            }
        }

        override suspend fun clearDocument(
            clearedAtEpochMillis: Long,
            noteId: String,
        ) {
            saveDocument(ScratchpadDocument("", emptyList(), clearedAtEpochMillis), noteId)
        }

        override suspend fun clearAllDocuments(clearedAtEpochMillis: Long) {
            docs.keys.toList().forEach { id ->
                clearDocument(clearedAtEpochMillis, id)
            }
        }

        override suspend fun setEphemeralMode(enabled: Boolean) {
            ephemeralFlow.value = enabled
        }
    }

    private class FakeMidnightClearScheduler : MidnightClearScheduler {
        var scheduleCount: Int = 0
        var cancelCount: Int = 0

        override fun scheduleNextMidnightClear() {
            scheduleCount++
        }

        override fun cancelScheduledClear() {
            cancelCount++
        }
    }
}
