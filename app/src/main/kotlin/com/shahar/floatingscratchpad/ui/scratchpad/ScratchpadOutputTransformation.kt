package com.shahar.floatingscratchpad.ui.scratchpad

import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.shahar.floatingscratchpad.domain.FormatStyle
import com.shahar.floatingscratchpad.domain.InlineSpan
import com.shahar.floatingscratchpad.domain.RichTextEngine

/**
 * Jetpack Compose [OutputTransformation] that renders inline bolding, highlights,
 * and completed checklist strikethroughs directly inside `BasicTextField(state = ...)`
 * without mutating the underlying raw text buffer.
 */
data class ScratchpadOutputTransformation(
    private val spans: List<InlineSpan>,
    private val highlightBackground: Color,
    private val completedItemColor: Color,
) : OutputTransformation {
    override fun TextFieldBuffer.transformOutput() {
        val currentLength = length
        if (currentLength == 0) return

        for (span in spans) {
            val start = span.start.coerceIn(0, currentLength)
            val end = span.end.coerceIn(0, currentLength)
            if (start < end) {
                val style =
                    when (span.style) {
                        FormatStyle.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                        FormatStyle.HIGHLIGHT -> SpanStyle(background = highlightBackground)
                    }
                addStyle(style, start, end)
            }
        }

        val currentText = asCharSequence().toString()
        val checkedBounds = RichTextEngine.findCheckedLineBounds(currentText)
        for (bounds in checkedBounds) {
            val start = bounds.start.coerceIn(0, currentLength)
            val end = bounds.end.coerceIn(0, currentLength)
            if (start < end) {
                addStyle(
                    SpanStyle(
                        color = completedItemColor,
                        textDecoration = TextDecoration.LineThrough,
                    ),
                    start,
                    end,
                )
            }
        }
    }
}
