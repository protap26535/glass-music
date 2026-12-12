package com.example.firebase

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.util.AppNotificationChannels
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class AppFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.i(TAG_FCM, "onNewToken invoked (prefix=${token.take(8)}..., len=${token.length})")
        Log.i(TAG_TOPIC, "Triggering topic resubscription for '${NewMusicNotificationHelper.TOPIC_ALL_USERS}' after token refresh")
        AdminNotificationManager.resubscribeOnTokenRefresh(applicationContext, token)
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        Log.i(
            TAG_FCM,
            "onMessageReceived from=${remoteMessage.from}, messageId=${remoteMessage.messageId}, hasNotification=${remoteMessage.notification != null}, dataKeys=${remoteMessage.data.keys}"
        )

        val content = NewMusicNotificationHelper.buildNotificationContent(
            data = remoteMessage.data,
            remoteTitle = remoteMessage.notification?.title,
            remoteBody = remoteMessage.notification?.body,
            remoteImageUrl = remoteMessage.notification?.imageUrl?.toString()
        )

        Log.d(
            TAG_FCM,
            "Parsed FCM payload: type=${content.notificationType}, songId=${content.songId}, channelId=${content.channelId}, hasCover=${!content.coverUrl.isNullOrBlank()}"
        )
        showNotification(content)
    }

    private fun showNotification(content: NewMusicNotificationContent) {
        AppNotificationChannels.initChannels(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG_FCM, "Notification suppressed in foreground: POST_NOTIFICATIONS permission not granted")
            return
        }

        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (notificationManager == null) {
            Log.e(TAG_FCM, "Notification post failed: NotificationManager service unavailable")
            return
        }
        val pendingIntent = NewMusicNotificationHelper.buildContentIntent(
            context = this,
            songId = content.songId,
            playlistId = content.playlistId,
            notificationType = content.notificationType
        )

        val coverBitmap = NewMusicNotificationHelper.fetchDownsampledCoverBitmap(content.coverUrl)

        val builder = NotificationCompat.Builder(this, content.channelId)
            .setSmallIcon(AppNotificationChannels.NOTIFICATION_ICON_RES)
            .setColor(ContextCompat.getColor(this, R.color.purple_500))
            .setContentTitle(content.title)
            .setContentText(content.body)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        if (coverBitmap != null) {
            builder
                .setLargeIcon(coverBitmap)
                .setStyle(
                    NotificationCompat.BigPictureStyle()
                        .bigPicture(coverBitmap)
                        .bigLargeIcon(null as Bitmap?)
                        .setBigContentTitle(content.title)
                        .setSummaryText(content.body)
                )
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(content.body))
        }

        val notificationId = NewMusicNotificationHelper.notificationIdFor(
            songId = content.songId,
            fallbackKey = content.playlistId ?: "${content.title}:${content.body}"
        )

        try {
            notificationManager.notify(notificationId, builder.build())
            Log.i(
                TAG_FCM,
                "Notification displayed (notificationId=$notificationId, channelId=${content.channelId}, songId=${content.songId}, coverLoaded=${coverBitmap != null})"
            )
        } catch (secEx: SecurityException) {
            Log.e(TAG_FCM, "Notification post failed with SecurityException: ${secEx.message}", secEx)
        }
    }

    companion object {
        private const val TAG_FCM = "GlassMusicFCM"
        private const val TAG_TOPIC = "GlassMusicTopic"
    }
}
