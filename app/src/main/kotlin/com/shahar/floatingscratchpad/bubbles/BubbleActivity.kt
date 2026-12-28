package com.shahar.floatingscratchpad.bubbles

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shahar.floatingscratchpad.data.ScratchpadStore
import com.shahar.floatingscratchpad.ui.scratchpad.ScratchpadScreen
import com.shahar.floatingscratchpad.ui.scratchpad.ScratchpadViewModel
import com.shahar.floatingscratchpad.ui.theme.FloatingScratchpadTheme

/**
 * Compact, distraction-free activity embedded inside Android 17's App Bubble window
 * so the user can jot down quick formatted notes over any browser, call, or video.
 */
class BubbleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val noteId =
            intent.getStringExtra(BubbleNotificationManager.EXTRA_NOTE_ID)
                ?: ScratchpadStore.DEFAULT_NOTE_ID

        setContent {
            FloatingScratchpadTheme {
                val viewModel: ScratchpadViewModel =
                    viewModel(
                        key = "scratchpad_$noteId",
                        factory = ScratchpadViewModel.factory(applicationContext, noteId),
                    )
                ScratchpadScreen(
                    viewModel = viewModel,
                    isBubbleMode = true,
                    onNewNoteBubbleClick = {
                        BubbleNotificationManager.createNewFloatingNoteBubble(this)
                    },
                )
            }
        }
    }
}
