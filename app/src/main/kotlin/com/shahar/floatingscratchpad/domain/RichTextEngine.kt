package com.shahar.floatingscratchpad.domain

/**
 * Pure-Kotlin inline rich-text & checklist engine backing Compose's BasicTextField.
 *
 * All operations are deterministic and side-effect free so spans stay synchronized
 * with raw [androidx.compose.foundation.text.input.TextFieldState] text across edits
 * and configuration changes.
 */
object RichTextEngine {
    const val UNCHECKED_PREFIX = "☐ "
    const val CHECKED_PREFIX = "☑ "

    /**
     * Half-open `[start, end)` character bounds for styled line segments.
     */
    data class TextBounds(
        val start: Int,
        val end: Int,
    )

    /**
     * Result of a checklist structural edit (prefix insert/remove/toggle or newline continuation).
     */
    data class ChecklistEditResult(
        val text: String,
        val spans: List<InlineSpan>,
        val newCursorOffset: Int,
    )

    /**
     * Clamps spans to `0..textLength`, drops empty spans, sorts deterministically,
     * and merges overlapping or adjacent spans of the same [FormatStyle].
     */
    fun normalizeSpans(
        spans: List<InlineSpan>,
        textLength: Int,
    ): List<InlineSpan> {
        val maxLen = textLength.coerceAtLeast(0)
        if (maxLen == 0 || spans.isEmpty()) return emptyList()

        val sorted =
            spans
                .mapNotNull { span ->
                    val clampedStart = span.start.coerceIn(0, maxLen)
                    val clampedEnd = span.end.coerceIn(0, maxLen)
                    if (clampedStart < clampedEnd) {
                        InlineSpan(clampedStart, clampedEnd, span.style)
                    } else {
                        null
                    }
                }.sortedWith(
                    compareBy<InlineSpan>({ it.style.ordinal }, { it.start }, { it.end }),
                )

        val merged = mutableListOf<InlineSpan>()
        for (span in sorted) {
            val last = merged.lastOrNull()
            if (last != null && last.style == span.style && span.start <= last.end) {
                merged[merged.lastIndex] =
                    InlineSpan(
                        start = last.start,
                        end = maxOf(last.end, span.end),
                        style = last.style,
                    )
            } else {
                merged.add(span)
            }
        }
        return merged
    }

    /**
     * Toggles [style] over `[selectionStart, selectionEnd)`.
     * If the entire range is already covered by [style], removes [style] from that range
     * (splitting partially overlapping spans). Otherwise applies [style] and merges.
     */
    fun toggleStyle(
        spans: List<InlineSpan>,
        selectionStart: Int,
        selectionEnd: Int,
        style: FormatStyle,
        textLength: Int,
    ): List<InlineSpan> {
        val maxLen = textLength.coerceAtLeast(0)
        val start = minOf(selectionStart, selectionEnd).coerceIn(0, maxLen)
        val end = maxOf(selectionStart, selectionEnd).coerceIn(0, maxLen)
        val normalized = normalizeSpans(spans, maxLen)
        if (start == end) return normalized

        val alreadyCovered =
            normalized.any { it.style == style && it.start <= start && it.end >= end }

        if (!alreadyCovered) {
            return normalizeSpans(normalized + InlineSpan(start, end, style), maxLen)
        }

        val updated = mutableListOf<InlineSpan>()
        for (span in normalized) {
            if (span.style != style || span.end <= start || span.start >= end) {
                updated.add(span)
            } else {
                if (span.start < start) {
                    updated.add(InlineSpan(span.start, start, style))
                }
                if (span.end > end) {
                    updated.add(InlineSpan(end, span.end, style))
                }
            }
        }
        return normalizeSpans(updated, maxLen)
    }

    /**
     * Returns `true` if [style] is active at the cursor or fully covers the current selection.
     */
    fun isStyleActive(
        spans: List<InlineSpan>,
        selectionStart: Int,
        selectionEnd: Int,
        style: FormatStyle,
        textLength: Int = Int.MAX_VALUE,
    ): Boolean {
        val normalized = normalizeSpans(spans, textLength).filter { it.style == style }
        if (normalized.isEmpty()) return false

        val start = minOf(selectionStart, selectionEnd)
        val end = maxOf(selectionStart, selectionEnd)
        return if (start == end) {
            normalized.any { span ->
                (start > span.start && start <= span.end) ||
                    (start == 0 && span.start == 0 && span.end > 0)
            }
        } else {
            normalized.any { span -> span.start <= start && span.end >= end }
        }
    }

    /**
     * Reconciles [spans] when raw text transitions from [oldText] to [newText],
     * applying [activeTypingStyles] to newly inserted characters.
     */
    fun adjustSpansForEdit(
        oldText: String,
        newText: String,
        spans: List<InlineSpan>,
        activeTypingStyles: Set<FormatStyle> = emptySet(),
    ): List<InlineSpan> {
        if (oldText == newText) return normalizeSpans(spans, newText.length)

        var prefixLen = 0
        val minLen = minOf(oldText.length, newText.length)
        while (prefixLen < minLen && oldText[prefixLen] == newText[prefixLen]) {
            prefixLen++
        }

        val maxSuffix = minOf(oldText.length - prefixLen, newText.length - prefixLen)
        var suffixLen = 0
        while (
            suffixLen < maxSuffix &&
            oldText[oldText.length - 1 - suffixLen] == newText[newText.length - 1 - suffixLen]
        ) {
            suffixLen++
        }

        val changeStart = prefixLen
        val oldChangeEnd = oldText.length - suffixLen
        val newChangeEnd = newText.length - suffixLen
        val delta = newChangeEnd - oldChangeEnd

        val adjusted = mutableListOf<InlineSpan>()
        for (span in spans) {
            when {
                span.end <= changeStart -> {
                    adjusted.add(span)
                }
                span.start >= oldChangeEnd -> {
                    adjusted.add(InlineSpan(span.start + delta, span.end + delta, span.style))
                }
                span.start <= changeStart && span.end >= oldChangeEnd -> {
                    val expandedEnd = (span.end + delta).coerceAtLeast(span.start)
                    if (expandedEnd > span.start) {
                        adjusted.add(InlineSpan(span.start, expandedEnd, span.style))
                    }
                }
                else -> {
                    val newStart = if (span.start < changeStart) span.start else newChangeEnd
                    val newEnd = if (span.end > oldChangeEnd) span.end + delta else changeStart
                    if (newEnd > newStart) {
                        adjusted.add(InlineSpan(newStart, newEnd, span.style))
                    }
                }
            }
        }

        if (newChangeEnd > changeStart && activeTypingStyles.isNotEmpty()) {
            for (style in activeTypingStyles) {
                adjusted.add(InlineSpan(changeStart, newChangeEnd, style))
            }
        }

        return normalizeSpans(adjusted, newText.length)
    }

    /**
     * Toggles a bulleted checklist prefix (`☐ `) on the line containing [cursorOffset].
     */
    fun toggleChecklistOnLine(
        text: String,
        spans: List<InlineSpan>,
        cursorOffset: Int,
    ): ChecklistEditResult {
        val safeCursor = cursorOffset.coerceIn(0, text.length)
        val lineStart = findLineStart(text, safeCursor)
        val hasUnchecked = text.startsWith(UNCHECKED_PREFIX, startIndex = lineStart)
        val hasChecked = text.startsWith(CHECKED_PREFIX, startIndex = lineStart)

        return if (hasUnchecked || hasChecked) {
            val prefixLen = if (hasUnchecked) UNCHECKED_PREFIX.length else CHECKED_PREFIX.length
            val newText = text.removeRange(lineStart, lineStart + prefixLen)
            val newSpans = adjustSpansForEdit(text, newText, spans)
            val newCursor =
                if (safeCursor >= lineStart + prefixLen) {
                    safeCursor - prefixLen
                } else {
                    lineStart
                }
            ChecklistEditResult(newText, newSpans, newCursor.coerceIn(0, newText.length))
        } else {
            val newText =
                buildString(text.length + UNCHECKED_PREFIX.length) {
                    append(text, 0, lineStart)
                    append(UNCHECKED_PREFIX)
                    append(text, lineStart, text.length)
                }
            val newSpans = adjustSpansForEdit(text, newText, spans)
            val newCursor = (safeCursor + UNCHECKED_PREFIX.length).coerceIn(0, newText.length)
            ChecklistEditResult(newText, newSpans, newCursor)
        }
    }

    /**
     * Cycles the current line's checkmark state (`☐ ` <-> `☑ `, or inserts `☑ ` if plain text).
     */
    fun toggleCheckmarkOnLine(
        text: String,
        spans: List<InlineSpan>,
        cursorOffset: Int,
    ): ChecklistEditResult {
        val safeCursor = cursorOffset.coerceIn(0, text.length)
        val lineStart = findLineStart(text, safeCursor)

        return when {
            text.startsWith(UNCHECKED_PREFIX, startIndex = lineStart) -> {
                val newText =
                    text.replaceRange(lineStart, lineStart + UNCHECKED_PREFIX.length, CHECKED_PREFIX)
                ChecklistEditResult(newText, normalizeSpans(spans, newText.length), safeCursor)
            }
            text.startsWith(CHECKED_PREFIX, startIndex = lineStart) -> {
                val newText =
                    text.replaceRange(lineStart, lineStart + CHECKED_PREFIX.length, UNCHECKED_PREFIX)
                ChecklistEditResult(newText, normalizeSpans(spans, newText.length), safeCursor)
            }
            else -> {
                val newText =
                    buildString(text.length + CHECKED_PREFIX.length) {
                        append(text, 0, lineStart)
                        append(CHECKED_PREFIX)
                        append(text, lineStart, text.length)
                    }
                val newSpans = adjustSpansForEdit(text, newText, spans)
                val newCursor = (safeCursor + CHECKED_PREFIX.length).coerceIn(0, newText.length)
                ChecklistEditResult(newText, newSpans, newCursor)
            }
        }
    }

    /**
     * Auto-continues a checklist item when Enter is pressed on a non-empty checklist line,
     * or exits checklist mode when Enter is pressed on an empty `☐ ` / `☑ ` line.
     *
     * Returns `null` when the edit is not a checklist newline transition.
     */
    fun handleChecklistNewline(
        oldText: String,
        newText: String,
        spans: List<InlineSpan>,
        cursorOffset: Int,
    ): ChecklistEditResult? {
        if (newText.length != oldText.length + 1) return null
        val newlineIndex = cursorOffset - 1
        if (newlineIndex !in newText.indices || newText[newlineIndex] != '\n') return null

        val prevLineStart = findLineStart(oldText, newlineIndex.coerceIn(0, oldText.length))
        val prevLineContent = oldText.substring(prevLineStart, newlineIndex.coerceIn(prevLineStart, oldText.length))

        val isUnchecked = prevLineContent.startsWith(UNCHECKED_PREFIX)
        val isChecked = prevLineContent.startsWith(CHECKED_PREFIX)
        if (!isUnchecked && !isChecked) return null

        val prefixLen = if (isUnchecked) UNCHECKED_PREFIX.length else CHECKED_PREFIX.length
        return if (prevLineContent.length == prefixLen) {
            // User pressed Enter on an empty checklist item -> remove empty prefix and newline.
            val cleanedText = newText.removeRange(prevLineStart, newlineIndex + 1)
            val adjustedSpans = adjustSpansForEdit(newText, cleanedText, spans)
            ChecklistEditResult(cleanedText, adjustedSpans, prevLineStart)
        } else {
            // Continue checklist on the newly created line.
            val insertAt = newlineIndex + 1
            val continuedText =
                buildString(newText.length + UNCHECKED_PREFIX.length) {
                    append(newText, 0, insertAt)
                    append(UNCHECKED_PREFIX)
                    append(newText, insertAt, newText.length)
                }
            val adjustedSpans = adjustSpansForEdit(newText, continuedText, spans)
            ChecklistEditResult(continuedText, adjustedSpans, insertAt + UNCHECKED_PREFIX.length)
        }
    }

    /**
     * Returns half-open `[start, end)` bounds of the body text of every completed (`☑ `) line
     * so Compose's `OutputTransformation` can apply strikethrough and muted styling.
     */
    fun findCheckedLineBounds(text: String): List<TextBounds> {
        if (text.isEmpty()) return emptyList()
        val bounds = mutableListOf<TextBounds>()
        var lineStart = 0
        while (lineStart <= text.length) {
            val nextNewline = text.indexOf('\n', startIndex = lineStart)
            val lineEnd = if (nextNewline == -1) text.length else nextNewline
            if (text.startsWith(CHECKED_PREFIX, startIndex = lineStart)) {
                val contentStart = lineStart + CHECKED_PREFIX.length
                if (lineEnd > contentStart) {
                    bounds.add(TextBounds(start = contentStart, end = lineEnd))
                }
            }
            if (nextNewline == -1) break
            lineStart = nextNewline + 1
        }
        return bounds
    }

    /**
     * Returns `true` if the line containing [cursorOffset] starts with a checklist prefix.
     */
    fun isCursorOnChecklistLine(
        text: String,
        cursorOffset: Int,
    ): Boolean {
        val safeCursor = cursorOffset.coerceIn(0, text.length)
        val lineStart = findLineStart(text, safeCursor)
        return text.startsWith(UNCHECKED_PREFIX, startIndex = lineStart) ||
            text.startsWith(CHECKED_PREFIX, startIndex = lineStart)
    }

    private fun findLineStart(
        text: String,
        cursorOffset: Int,
    ): Int {
        if (cursorOffset <= 0 || text.isEmpty()) return 0
        val prevNewline = text.lastIndexOf('\n', startIndex = (cursorOffset - 1).coerceAtLeast(0))
        return if (prevNewline == -1) 0 else prevNewline + 1
    }
}
