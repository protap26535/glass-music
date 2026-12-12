package com.example.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build

/**
 * Centralized Notification Channel and Notification Resource definitions for Glass Music.
 * Ensures consistent channels, naming, and branded monochrome notification icons across
 * playback services, foreground notifications, and Firebase Cloud Messaging.
 */
object AppNotificationChannels {

    /**
     * Dedicated Notification Channel for Music Playback (Foreground Service).
     */
    const val PLAYBACK_CHANNEL_ID = "glass_music_playback"
    const val PLAYBACK_CHANNEL_NAME = "Glass Music Playback"

    /**
     * Dedicated Notification Channel for General App / Firebase / Updates notifications.
     */
    const val GENERAL_CHANNEL_ID = "glass_music_notifications"
    const val GENERAL_CHANNEL_NAME = "Glass Music Notifications"

    /**
     * Dedicated Notification Channel for Automatic New Song Drop Alerts.
     */
    const val NEW_MUSIC_CHANNEL_ID = "new_music_alerts"
    const val NEW_MUSIC_CHANNEL_NAME = "New Music Alerts"

    /**
     * Branded small monochrome silhouette notification icon.
     */
    val NOTIFICATION_ICON_RES = com.example.R.drawable.ic_notification

    private var channelsInitialized = false

    /**
     * Initializes all app notification channels idempotently.
     * Verifies channel existence against NotificationManager so cleared channels
     * or fresh test sandboxes never skip registration due to cached static state.
     */
    @Synchronized
    fun initChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return

            val alreadyRegistered = channelsInitialized &&
                notificationManager.getNotificationChannel(PLAYBACK_CHANNEL_ID) != null &&
                notificationManager.getNotificationChannel(GENERAL_CHANNEL_ID) != null &&
                notificationManager.getNotificationChannel(NEW_MUSIC_CHANNEL_ID) != null
            if (alreadyRegistered) return

            // 1. Playback Controls Channel
            val playbackChannel = NotificationChannel(
                PLAYBACK_CHANNEL_ID,
                PLAYBACK_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Notification bar playback controls for Glass Music"
                setShowBadge(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }

            // 2. General / Updates Channel
            val generalChannel = NotificationChannel(
                GENERAL_CHANNEL_ID,
                GENERAL_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Updates about trending playlists and music announcements"
                setShowBadge(true)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }

            // 3. New Music Alerts Channel
            val newMusicChannel = NotificationChannel(
                NEW_MUSIC_CHANNEL_ID,
                NEW_MUSIC_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Automatic alerts when new songs are published on Glass Music"
                setShowBadge(true)
                enableVibration(true)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }

            notificationManager.createNotificationChannel(playbackChannel)
            notificationManager.createNotificationChannel(generalChannel)
            notificationManager.createNotificationChannel(newMusicChannel)

            try {
                android.util.Log.d(
                    "GlassMusicFCM",
                    "Notification channels initialized (playback=$PLAYBACK_CHANNEL_ID, general=$GENERAL_CHANNEL_ID, new_music=$NEW_MUSIC_CHANNEL_ID)"
                )
            } catch (_: Throwable) {}
        }

        channelsInitialized = true
    }
}
