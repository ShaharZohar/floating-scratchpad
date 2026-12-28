package com.shahar.floatingscratchpad.domain

import kotlinx.serialization.Serializable

/**
 * Inline rich-text formatting styles supported by the scratchpad editor.
 */
@Serializable
enum class FormatStyle {
    BOLD,
    HIGHLIGHT,
}

/**
 * Represents a half-open `[start, end)` character range styled with [style].
 */
@Serializable
data class InlineSpan(
    val start: Int,
    val end: Int,
    val style: FormatStyle,
) {
    init {
        require(start >= 0) { "Span start must be non-negative (was $start)" }
        require(end >= start) { "Span end ($end) must be >= start ($start)" }
    }
}

/**
 * Persisted state of the single floating scratchpad note.
 */
@Serializable
data class ScratchpadDocument(
    val text: String = "",
    val spans: List<InlineSpan> = emptyList(),
    val updatedAtEpochMillis: Long = 0L,
) {
    val hasContent: Boolean
        get() = text.isNotBlank()
}
