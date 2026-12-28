package com.shahar.floatingscratchpad.bubbles

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.shahar.floatingscratchpad.R
import com.shahar.floatingscratchpad.data.ScratchpadStore
import java.util.UUID

/**
 * Manages docked floating scratchpad bubbles using Android's App Bubbles /
 * [NotificationCompat.BubbleMetadata] and long-lived dynamic [ShortcutInfoCompat].
 *
 * Supports both the primary scratchpad bubble and additional independent floating notes
 * created via the in-app `+` New Note button.
 */
object BubbleNotificationManager {
    const val EXTRA_NOTE_ID = "extra_note_id"

    private const val CHANNEL_ID = "scratchpad_bubble_channel"
    private const val DEFAULT_SHORTCUT_ID = "floating_scratchpad_bubble"
    private const val DEFAULT_NOTIFICATION_ID = 1701
    private const val BUBBLE_DESIRED_HEIGHT_DP = 560

    /**
     * Ensures the high-importance bubble-enabled notification channel exists.
     */
    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return

        val channel =
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.bubble_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.bubble_channel_description)
                setShowBadge(false)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setAllowBubbles(true)
                }
            }
        manager.createNotificationChannel(channel)
    }

    /**
     * Returns `true` if the app has permission to post notifications (required for Bubbles).
     */
    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
        val granted =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        return granted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /**
     * Returns `true` if the user has allowed bubbles for this app and channel.
     */
    fun areBubblesAllowed(context: Context): Boolean {
        ensureChannel(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val pref = manager.bubblePreference
            if (pref == NotificationManager.BUBBLE_PREFERENCE_NONE) return false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val channel = manager.getNotificationChannel(CHANNEL_ID)
            if (channel != null && !channel.canBubble()) return false
        }
        return true
    }

    /**
     * Spawns a brand-new independent floating note bubble with a fresh [noteId].
     */
    fun createNewFloatingNoteBubble(context: Context): Boolean {
        val newNoteId = "note-${UUID.randomUUID().toString().take(8)}"
        return showBubble(
            context = context,
            noteId = newNoteId,
            autoExpand = true,
            previewSnippet = "New floating note",
        )
    }

    /**
     * Publishes or updates a floating scratchpad App Bubble for [noteId] so it docks
     * on the edge of the screen over any browser, call, or video.
     */
    fun showBubble(
        context: Context,
        noteId: String = ScratchpadStore.DEFAULT_NOTE_ID,
        autoExpand: Boolean = true,
        previewSnippet: String = "",
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        ensureChannel(context)

        val isDefault = noteId == ScratchpadStore.DEFAULT_NOTE_ID
        val shortcutId = if (isDefault) DEFAULT_SHORTCUT_ID else "floating_scratchpad_$noteId"
        val notificationId =
            if (isDefault) {
                DEFAULT_NOTIFICATION_ID
            } else {
                DEFAULT_NOTIFICATION_ID + 1 + (noteId.hashCode() and 0x0FFF)
            }
        val title =
            if (isDefault) {
                context.getString(R.string.bubble_activity_label)
            } else {
                "Note #${noteId.takeLast(4).uppercase()}"
            }

        val bubbleIcon = IconCompat.createWithResource(context, R.drawable.ic_floating_note_badge)
        val person =
            Person.Builder()
                .setName(title)
                .setIcon(bubbleIcon)
                .setImportant(true)
                .build()

        val bubbleIntent =
            Intent(context, BubbleActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = Uri.parse("scratchpad://note/$noteId")
                putExtra(EXTRA_NOTE_ID, noteId)
                flags = Intent.FLAG_ACTIVITY_NEW_DOCUMENT
            }

        val pendingIntentFlags =
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_MUTABLE
                } else {
                    0
                }

        val bubblePendingIntent =
            PendingIntent.getActivity(
                context,
                notificationId,
                bubbleIntent,
                pendingIntentFlags,
            )

        // Publish long-lived shortcut for Android 11+ & Android 17 App Bubbles.
        val shortcut =
            ShortcutInfoCompat.Builder(context, shortcutId)
                .setShortLabel(if (isDefault) context.getString(R.string.app_name) else title)
                .setLongLabel(title)
                .setIcon(bubbleIcon)
                .setIntent(bubbleIntent)
                .setPerson(person)
                .setLocusId(LocusIdCompat(shortcutId))
                .setLongLived(true)
                .build()
        ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)

        val bubbleMetadata =
            NotificationCompat.BubbleMetadata.Builder(bubblePendingIntent, bubbleIcon)
                .setDesiredHeight(BUBBLE_DESIRED_HEIGHT_DP)
                .setAutoExpandBubble(autoExpand)
                .setSuppressNotification(true)
                .build()

        val summaryText =
            previewSnippet
                .lineSequence()
                .firstOrNull { it.isNotBlank() }
                ?.take(80)
                ?: "Tap to jot down quick notes"

        val messagingStyle =
            NotificationCompat.MessagingStyle(person)
                .setConversationTitle(title)
                .addMessage(summaryText, System.currentTimeMillis(), person)

        val notification =
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_bubble_scratchpad)
                .setContentTitle(title)
                .setContentText(summaryText)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setShortcutId(shortcutId)
                .setLocusId(LocusIdCompat(shortcutId))
                .setStyle(messagingStyle)
                .setBubbleMetadata(bubbleMetadata)
                .setContentIntent(bubblePendingIntent)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)
        return true
    }

    /**
     * Dismisses the primary docked floating scratchpad bubble.
     */
    fun dismissBubble(context: Context) {
        NotificationManagerCompat.from(context).cancel(DEFAULT_NOTIFICATION_ID)
    }

    /**
     * Opens the system App Bubble settings screen for this app.
     */
    fun openBubbleSettings(context: Context) {
        val intent =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Intent(Settings.ACTION_APP_NOTIFICATION_BUBBLE_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
            } else {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
            }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
