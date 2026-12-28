package com.shahar.floatingscratchpad.ui.scratchpad

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoDelete
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shahar.floatingscratchpad.R
import com.shahar.floatingscratchpad.domain.FormatStyle
import com.shahar.floatingscratchpad.domain.RichTextEngine
import com.shahar.floatingscratchpad.ui.theme.HighlightDark
import com.shahar.floatingscratchpad.ui.theme.HighlightLight
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun ScratchpadScreen(
    viewModel: ScratchpadViewModel,
    isBubbleMode: Boolean,
    bubblesAllowed: Boolean = true,
    onFloatBubbleClick: (() -> Unit)? = null,
    onNewNoteBubbleClick: (() -> Unit)? = null,
    onOpenBubbleSettings: (() -> Unit)? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val textFieldState = rememberTextFieldState()
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    var lastObservedText by remember { mutableStateOf("") }
    var isProgrammaticUpdate by remember { mutableStateOf(false) }

    // Synchronize external resets (initial load, midnight rollover, clear, undo) into TextFieldState.
    LaunchedEffect(uiState.documentVersion) {
        if (uiState.isLoaded && textFieldState.text.toString() != uiState.persistedText) {
            isProgrammaticUpdate = true
            textFieldState.setTextAndPlaceCursorAtEnd(uiState.persistedText)
            lastObservedText = uiState.persistedText
            isProgrammaticUpdate = false
        } else if (uiState.isLoaded) {
            lastObservedText = textFieldState.text.toString()
        }
    }

    // Observe text mutations from BasicTextField to keep inline spans & checklist continuation in sync.
    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }
            .distinctUntilChanged()
            .collect { newText ->
                if (isProgrammaticUpdate || !uiState.isLoaded) {
                    lastObservedText = newText
                    return@collect
                }
                val previousText = lastObservedText
                lastObservedText = newText
                val cursor = textFieldState.selection.end
                val checklistEdit =
                    viewModel.onTextEdited(
                        oldText = previousText,
                        newText = newText,
                        cursorOffset = cursor,
                    )
                if (checklistEdit != null) {
                    isProgrammaticUpdate = true
                    textFieldState.edit {
                        replace(0, length, checklistEdit.text)
                        this.selection = TextRange(checklistEdit.newCursorOffset)
                    }
                    lastObservedText = checklistEdit.text
                    isProgrammaticUpdate = false
                }
            }
    }

    // Flush pending writes on pause & verify midnight rollover on resume.
    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> viewModel.checkMidnightRollover()
                    Lifecycle.Event.ON_PAUSE -> viewModel.flushSave(textFieldState.text.toString())
                    else -> Unit
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Show status / Undo snackbar messages.
    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage ?: return@LaunchedEffect
        val actionLabel = if (uiState.lastClearedDocument != null) "Undo" else null
        val result =
            snackbarHostState.showSnackbar(
                message = message,
                actionLabel = actionLabel,
                duration = SnackbarDuration.Short,
            )
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.undoClear()
        } else {
            viewModel.dismissSnackbar()
        }
    }

    val isDark = isSystemInDarkTheme()
    val highlightColor = if (isDark) HighlightDark else HighlightLight
    val completedItemColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)

    val outputTransformation =
        remember(uiState.spans, highlightColor, completedItemColor) {
            ScratchpadOutputTransformation(
                spans = uiState.spans,
                highlightBackground = highlightColor,
                completedItemColor = completedItemColor,
            )
        }

    val currentText = textFieldState.text.toString()
    val selection = textFieldState.selection
    val isBoldActive =
        if (selection.collapsed) {
            FormatStyle.BOLD in uiState.activeTypingStyles ||
                RichTextEngine.isStyleActive(
                    spans = uiState.spans,
                    selectionStart = selection.start,
                    selectionEnd = selection.end,
                    style = FormatStyle.BOLD,
                    textLength = currentText.length,
                )
        } else {
            RichTextEngine.isStyleActive(
                spans = uiState.spans,
                selectionStart = selection.start,
                selectionEnd = selection.end,
                style = FormatStyle.BOLD,
                textLength = currentText.length,
            )
        }

    val isHighlightActive =
        if (selection.collapsed) {
            FormatStyle.HIGHLIGHT in uiState.activeTypingStyles ||
                RichTextEngine.isStyleActive(
                    spans = uiState.spans,
                    selectionStart = selection.start,
                    selectionEnd = selection.end,
                    style = FormatStyle.HIGHLIGHT,
                    textLength = currentText.length,
                )
        } else {
            RichTextEngine.isStyleActive(
                spans = uiState.spans,
                selectionStart = selection.start,
                selectionEnd = selection.end,
                style = FormatStyle.HIGHLIGHT,
                textLength = currentText.length,
            )
        }

    val isOnChecklistLine = RichTextEngine.isCursorOnChecklistLine(currentText, selection.end)

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .let { if (!isBubbleMode) it.statusBarsPadding() else it }
                    .navigationBarsPadding()
                    .imePadding(),
        ) {
            ScratchpadHeader(
                isBubbleMode = isBubbleMode,
                isEphemeralMode = uiState.isEphemeralMode,
                countdownToMidnight = uiState.countdownToMidnight,
                hasContent = currentText.isNotEmpty(),
                onToggleEphemeral = { viewModel.setEphemeralMode(!uiState.isEphemeralMode) },
                onClearClick = { viewModel.clearNow(currentText) },
                onFloatBubbleClick = onFloatBubbleClick,
                onNewNoteBubbleClick = onNewNoteBubbleClick,
            )

            if (!isBubbleMode && !bubblesAllowed && onOpenBubbleSettings != null) {
                BubbleSettingsBanner(onOpenSettings = onOpenBubbleSettings)
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            // Distraction-free BasicTextField editor
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                if (currentText.isEmpty()) {
                    Text(
                        text = "Jot down quick notes, links, or checklist items…",
                        style =
                            MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 16.sp,
                                lineHeight = 24.sp,
                            ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    )
                }

                BasicTextField(
                    state = textFieldState,
                    modifier = Modifier.fillMaxSize(),
                    textStyle =
                        MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 16.sp,
                            lineHeight = 24.sp,
                        ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 8),
                    outputTransformation = outputTransformation,
                )
            }

            // Floating inline formatting toolbar pinned cleanly above the keyboard
            FormattingToolbar(
                isBoldActive = isBoldActive,
                isHighlightActive = isHighlightActive,
                isChecklistActive = isOnChecklistLine,
                onBoldClick = {
                    viewModel.toggleFormatStyle(
                        style = FormatStyle.BOLD,
                        selectionStart = selection.start,
                        selectionEnd = selection.end,
                        currentText = currentText,
                    )
                },
                onHighlightClick = {
                    viewModel.toggleFormatStyle(
                        style = FormatStyle.HIGHLIGHT,
                        selectionStart = selection.start,
                        selectionEnd = selection.end,
                        currentText = currentText,
                    )
                },
                onChecklistClick = {
                    val result = viewModel.toggleChecklistLine(currentText, selection.end)
                    isProgrammaticUpdate = true
                    textFieldState.edit {
                        replace(0, length, result.text)
                        this.selection = TextRange(result.newCursorOffset)
                    }
                    lastObservedText = result.text
                    isProgrammaticUpdate = false
                },
                onToggleCheckmarkClick = {
                    val result = viewModel.toggleCheckmarkLine(currentText, selection.end)
                    isProgrammaticUpdate = true
                    textFieldState.edit {
                        replace(0, length, result.text)
                        this.selection = TextRange(result.newCursorOffset)
                    }
                    lastObservedText = result.text
                    isProgrammaticUpdate = false
                },
            )
        }
    }
}

@Composable
private fun ScratchpadHeader(
    isBubbleMode: Boolean,
    isEphemeralMode: Boolean,
    countdownToMidnight: String,
    hasContent: Boolean,
    onToggleEphemeral: () -> Unit,
    onClearClick: () -> Unit,
    onFloatBubbleClick: (() -> Unit)?,
    onNewNoteBubbleClick: (() -> Unit)?,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_floating_note_badge),
                contentDescription = "Floating Scratchpad icon",
                modifier = Modifier.size(26.dp),
            )

            Text(
                text = "Scratchpad",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
            )

            EphemeralModePill(
                enabled = isEphemeralMode,
                countdown = countdownToMidnight,
                onClick = onToggleEphemeral,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (!isBubbleMode && onFloatBubbleClick != null) {
                FilledTonalButton(
                    onClick = onFloatBubbleClick,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_bubble_scratchpad),
                        contentDescription = "Dock as Bubble",
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Bubble",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }

            if (onNewNoteBubbleClick != null) {
                IconButton(
                    onClick = onNewNoteBubbleClick,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "New floating note",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            IconButton(
                onClick = onClearClick,
                enabled = hasContent,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Clear scratchpad",
                    tint =
                        if (hasContent) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        },
                )
            }
        }
    }
}

@Composable
private fun EphemeralModePill(
    enabled: Boolean,
    countdown: String,
    onClick: () -> Unit,
) {
    val containerColor =
        if (enabled) {
            MaterialTheme.colorScheme.tertiaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        }
    val contentColor =
        if (enabled) {
            MaterialTheme.colorScheme.onTertiaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }

    Row(
        modifier =
            Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(containerColor)
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.AutoDelete,
            contentDescription = "Toggle midnight auto-clear",
            tint = contentColor,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text =
                if (enabled) {
                    countdown.ifEmpty { "00:00" }
                } else {
                    "Keep"
                },
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = contentColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun BubbleSettingsBanner(onOpenSettings: () -> Unit) {
    Surface(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Enable App Bubbles to float over any app.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpenSettings) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Settings", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun FormattingToolbar(
    isBoldActive: Boolean,
    isHighlightActive: Boolean,
    isChecklistActive: Boolean,
    onBoldClick: () -> Unit,
    onHighlightClick: () -> Unit,
    onChecklistClick: () -> Unit,
    onToggleCheckmarkClick: () -> Unit,
) {
    Surface(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 2.dp,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            FormatToggleButton(
                icon = Icons.Outlined.FormatBold,
                label = "Bold",
                active = isBoldActive,
                onClick = onBoldClick,
            )
            FormatToggleButton(
                icon = Icons.Outlined.BorderColor,
                label = "Highlight",
                active = isHighlightActive,
                onClick = onHighlightClick,
            )
            FormatToggleButton(
                icon = Icons.Outlined.Checklist,
                label = "List",
                active = isChecklistActive,
                onClick = onChecklistClick,
            )
            FormatToggleButton(
                icon = Icons.Outlined.CheckBox,
                label = "Done",
                active = false,
                onClick = onToggleCheckmarkClick,
            )
        }
    }
}

@Composable
private fun FormatToggleButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val bgColor =
        if (active) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        }
    val fgColor =
        if (active) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }

    Row(
        modifier =
            Modifier
                .clip(CircleShape)
                .background(bgColor)
                .then(
                    if (active) {
                        Modifier.border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                            shape = CircleShape,
                        )
                    } else {
                        Modifier
                    },
                ).clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = fgColor,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = fgColor,
        )
    }
}
