package com.shahar.floatingscratchpad

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shahar.floatingscratchpad.bubbles.BubbleNotificationManager
import com.shahar.floatingscratchpad.ui.scratchpad.ScratchpadScreen
import com.shahar.floatingscratchpad.ui.scratchpad.ScratchpadViewModel
import com.shahar.floatingscratchpad.ui.theme.FloatingScratchpadTheme

class MainActivity : ComponentActivity() {
    private var bubblesAllowed by mutableStateOf(true)
    private var pendingPreviewSnippet: String = ""

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                launchFloatingBubble(pendingPreviewSnippet)
            }
            refreshBubbleStatus()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        BubbleNotificationManager.ensureChannel(this)
        refreshBubbleStatus()

        setContent {
            FloatingScratchpadTheme {
                val viewModel: ScratchpadViewModel =
                    viewModel(factory = ScratchpadViewModel.factory(applicationContext))
                ScratchpadScreen(
                    viewModel = viewModel,
                    isBubbleMode = false,
                    bubblesAllowed = bubblesAllowed,
                    onFloatBubbleClick = {
                        requestAndLaunchBubble(viewModel.uiState.value.persistedText)
                    },
                    onNewNoteBubbleClick = {
                        if (
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !BubbleNotificationManager.hasNotificationPermission(this)
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            val created = BubbleNotificationManager.createNewFloatingNoteBubble(this)
                            if (created) {
                                moveTaskToBack(true)
                            } else {
                                BubbleNotificationManager.openBubbleSettings(this)
                            }
                        }
                    },
                    onOpenBubbleSettings = {
                        BubbleNotificationManager.openBubbleSettings(this)
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshBubbleStatus()
    }

    private fun refreshBubbleStatus() {
        bubblesAllowed = BubbleNotificationManager.areBubblesAllowed(this)
    }

    private fun requestAndLaunchBubble(previewSnippet: String) {
        pendingPreviewSnippet = previewSnippet
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !BubbleNotificationManager.hasNotificationPermission(this)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        launchFloatingBubble(previewSnippet)
    }

    private fun launchFloatingBubble(previewSnippet: String) {
        val posted =
            BubbleNotificationManager.showBubble(
                context = this,
                autoExpand = true,
                previewSnippet = previewSnippet,
            )
        if (posted) {
            moveTaskToBack(true)
        } else {
            BubbleNotificationManager.openBubbleSettings(this)
        }
    }
}
