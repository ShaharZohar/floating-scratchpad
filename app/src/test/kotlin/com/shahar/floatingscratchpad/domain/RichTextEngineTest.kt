package com.shahar.floatingscratchpad.domain

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RichTextEngineTest {
    @Test
    fun `normalizeSpans merges overlapping and adjacent spans of same style without merging disjoint spans`() {
        val spans =
            listOf(
                InlineSpan(0, 4, FormatStyle.BOLD),
                InlineSpan(4, 8, FormatStyle.BOLD),
                InlineSpan(10, 14, FormatStyle.BOLD),
                InlineSpan(2, 6, FormatStyle.HIGHLIGHT),
            )

        val normalized = RichTextEngine.normalizeSpans(spans, textLength = 20)

        assertEquals(
            listOf(
                InlineSpan(0, 8, FormatStyle.BOLD),
                InlineSpan(10, 14, FormatStyle.BOLD),
                InlineSpan(2, 6, FormatStyle.HIGHLIGHT),
            ),
            normalized,
        )
    }

    @Test
    fun `toggleStyle applies and then splits existing span when toggled off in middle`() {
        val initial = RichTextEngine.toggleStyle(emptyList(), 0, 10, FormatStyle.BOLD, textLength = 12)
        assertEquals(listOf(InlineSpan(0, 10, FormatStyle.BOLD)), initial)
        assertTrue(RichTextEngine.isStyleActive(initial, 2, 6, FormatStyle.BOLD, 12))

        val split = RichTextEngine.toggleStyle(initial, 3, 7, FormatStyle.BOLD, textLength = 12)
        assertEquals(
            listOf(
                InlineSpan(0, 3, FormatStyle.BOLD),
                InlineSpan(7, 10, FormatStyle.BOLD),
            ),
            split,
        )
        assertFalse(RichTextEngine.isStyleActive(split, 3, 7, FormatStyle.BOLD, 12))
    }

    @Test
    fun `adjustSpansForEdit shifts trailing spans on insertion and expands spans when typing inside`() {
        val spans =
            listOf(
                InlineSpan(0, 5, FormatStyle.BOLD),
                InlineSpan(6, 11, FormatStyle.HIGHLIGHT),
            )
        // Insert "!!" at index 2 inside "Hello world" -> "He!!llo world"
        val updated =
            RichTextEngine.adjustSpansForEdit(
                oldText = "Hello world",
                newText = "He!!llo world",
                spans = spans,
            )

        assertEquals(
            listOf(
                InlineSpan(0, 7, FormatStyle.BOLD),
                InlineSpan(8, 13, FormatStyle.HIGHLIGHT),
            ),
            updated,
        )
    }

    @Test
    fun `adjustSpansForEdit applies activeTypingStyles to newly inserted text`() {
        val updated =
            RichTextEngine.adjustSpansForEdit(
                oldText = "Note: ",
                newText = "Note: urgent",
                spans = emptyList(),
                activeTypingStyles = setOf(FormatStyle.BOLD, FormatStyle.HIGHLIGHT),
            )

        assertEquals(
            listOf(
                InlineSpan(6, 12, FormatStyle.BOLD),
                InlineSpan(6, 12, FormatStyle.HIGHLIGHT),
            ),
            updated,
        )
    }

    @Test
    fun `toggleChecklistOnLine adds and removes unchecked prefix while shifting spans`() {
        val text = "Buy milk"
        val spans = listOf(InlineSpan(4, 8, FormatStyle.BOLD))

        val added = RichTextEngine.toggleChecklistOnLine(text, spans, cursorOffset = 8)
        assertEquals("☐ Buy milk", added.text)
        assertEquals(10, added.newCursorOffset)
        assertEquals(listOf(InlineSpan(6, 10, FormatStyle.BOLD)), added.spans)

        val removed = RichTextEngine.toggleChecklistOnLine(added.text, added.spans, cursorOffset = 10)
        assertEquals("Buy milk", removed.text)
        assertEquals(8, removed.newCursorOffset)
        assertEquals(listOf(InlineSpan(4, 8, FormatStyle.BOLD)), removed.spans)
    }

    @Test
    fun `toggleCheckmarkOnLine flips unchecked and checked prefixes and findCheckedLineBounds detects it`() {
        val text = "☐ Call Alex\n☐ Send deck"
        val checked = RichTextEngine.toggleCheckmarkOnLine(text, emptyList(), cursorOffset = 5)
        assertEquals("☑ Call Alex\n☐ Send deck", checked.text)

        val bounds = RichTextEngine.findCheckedLineBounds(checked.text)
        assertEquals(listOf(RichTextEngine.TextBounds(2, 11)), bounds)

        val unchecked = RichTextEngine.toggleCheckmarkOnLine(checked.text, emptyList(), cursorOffset = 5)
        assertEquals(text, unchecked.text)
        assertTrue(RichTextEngine.findCheckedLineBounds(unchecked.text).isEmpty())
    }

    @Test
    fun `handleChecklistNewline continues non-empty checklist item and exits on empty item`() {
        val continued =
            RichTextEngine.handleChecklistNewline(
                oldText = "☐ First item",
                newText = "☐ First item\n",
                spans = emptyList(),
                cursorOffset = 13,
            )
        assertNotNull(continued)
        assertEquals("☐ First item\n☐ ", continued!!.text)
        assertEquals(15, continued.newCursorOffset)

        val exited =
            RichTextEngine.handleChecklistNewline(
                oldText = "☐ First item\n☐ ",
                newText = "☐ First item\n☐ \n",
                spans = emptyList(),
                cursorOffset = 16,
            )
        assertNotNull(exited)
        assertEquals("☐ First item\n", exited!!.text)
        assertEquals(13, exited.newCursorOffset)

        val plainNewline =
            RichTextEngine.handleChecklistNewline(
                oldText = "Regular line",
                newText = "Regular line\n",
                spans = emptyList(),
                cursorOffset = 13,
            )
        assertNull(plainNewline)
    }

    @Test
    fun `ScratchpadDocument serializes and deserializes cleanly across configuration changes`() {
        val doc =
            ScratchpadDocument(
                text = "☐ Ship v1",
                spans = listOf(InlineSpan(2, 6, FormatStyle.BOLD), InlineSpan(7, 9, FormatStyle.HIGHLIGHT)),
                updatedAtEpochMillis = 1_700_000_000_000L,
            )
        val encoded = Json.encodeToString(doc)
        val decoded = Json.decodeFromString<ScratchpadDocument>(encoded)
        assertEquals(doc, decoded)
    }
}
