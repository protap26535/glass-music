package com.example.firebase

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.SupabaseConfig
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class PushNotificationRecord(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val message: String,
    val imageUrl: String? = null,
    val target: String = "all_users",
    val songId: String? = null,
    val songTitle: String? = null,
    val playlistId: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val status: String = "Sent to All Users",
    val senderEmail: String = FirebaseManager.ADMIN_EMAIL
)

object AdminNotificationManager {
    private const val TAG = "AdminNotification"
    private const val PREFS_NAME = "admin_push_notifications"
    private const val KEY_HISTORY = "notification_history"
    private const val KEY_CLOUD_FUNCTION_URL = "cloud_function_url"
    const val DEFAULT_CLOUD_FUNCTION_URL = "https://us-central1-glass-music-online-55a68.cloudfunctions.net/sendPushNotification"

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getCloudFunctionUrl(context: Context): String {
        return getPrefs(context).getString(KEY_CLOUD_FUNCTION_URL, DEFAULT_CLOUD_FUNCTION_URL)
            ?: DEFAULT_CLOUD_FUNCTION_URL
    }

    fun setCloudFunctionUrl(context: Context, url: String) {
        getPrefs(context).edit().putString(KEY_CLOUD_FUNCTION_URL, url.trim()).apply()
    }

    fun clearLocalNotificationHistory(context: Context) {
        getPrefs(context).edit().remove(KEY_HISTORY).apply()
    }

    /**
     * Retrieves notification history (persisted locally and synced with backend when available).
     */
    fun getLocalNotificationHistory(context: Context): List<PushNotificationRecord> {
        val prefs = getPrefs(context)
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            val list = mutableListOf<PushNotificationRecord>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    PushNotificationRecord(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        title = obj.optString("title", ""),
                        message = obj.optString("message", ""),
                        imageUrl = obj.optString("image_url").ifBlank { null },
                        target = obj.optString("target", "all_users"),
                        songId = obj.optString("song_id").ifBlank { null },
                        songTitle = obj.optString("song_title").ifBlank { null },
                        playlistId = obj.optString("playlist_id").ifBlank { null },
                        timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                        status = obj.optString("status", "Sent"),
                        senderEmail = obj.optString("sender_email", FirebaseManager.ADMIN_EMAIL)
                    )
                )
            }
            list.sortedByDescending { it.timestamp }
        } catch (t: Throwable) {
            Log.w(TAG, "Error parsing notification history: ${t.message}")
            emptyList()
        }
    }

    private fun saveLocalRecord(context: Context, record: PushNotificationRecord) {
        val currentList = getLocalNotificationHistory(context).toMutableList()
        currentList.removeAll { it.id == record.id }
        currentList.add(0, record)
        val cappedList = currentList.take(50)

        val array = JSONArray()
        for (item in cappedList) {
            val obj = JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("message", item.message)
                put("image_url", item.imageUrl ?: "")
                put("target", item.target)
                put("song_id", item.songId ?: "")
                put("song_title", item.songTitle ?: "")
                put("playlist_id", item.playlistId ?: "")
                put("timestamp", item.timestamp)
                put("status", item.status)
                put("sender_email", item.senderEmail)
            }
            array.put(obj)
        }

        getPrefs(context).edit().putString(KEY_HISTORY, array.toString()).apply()
    }

    /**
     * Triggers a secure HTTP call to the Firebase / Supabase Cloud Function to dispatch
     * Firebase Cloud Messaging (FCM) notifications.
     *
     * Security:
     * - Only verified administrator (protapbarmon865@gmail.com) can call this.
     * - Attaches cryptographically signed Firebase ID token in Authorization header.
     * - Audience supports "all_users" (Topic) or "specific" (Target recipient/UID/Token).
     */
    suspend fun sendAdminNotificationViaCloudFunction(
        context: Context,
        title: String,
        body: String,
        target: String = "all_users", // "all_users" or "specific"
        specificRecipient: String? = null,
        imageUrl: String? = null,
        songId: String? = null,
        songTitle: String? = null,
        playlistId: String? = null
    ): Result<PushNotificationRecord> = withContext(Dispatchers.IO) {
        val adminCheck = FirebaseManager.verifyAdminAuthorization()
        if (adminCheck.isFailure) {
            return@withContext Result.failure(
                adminCheck.exceptionOrNull() ?: SecurityException("Admin privileges required to dispatch notifications")
            )
        }
        val adminIdToken = adminCheck.getOrNull() ?: ""

        val cloudFunctionUrl = getCloudFunctionUrl(context)
        val cleanTarget = if (target.equals("specific", ignoreCase = true)) "specific" else "all_users"
        val recordId = UUID.randomUUID().toString()

        val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }

        // Build the payload for Cloud Function
        val payload = JSONObject().apply {
            put("id", recordId)
            put("title", title.trim())
            put("body", body.trim())
            put("target", cleanTarget)
            if (cleanTarget == "specific" && !specificRecipient.isNullOrBlank()) {
                put("recipient", specificRecipient.trim())
            }
            if (!imageUrl.isNullOrBlank()) {
                put("imageUrl", imageUrl.trim())
            }
            val dataObj = JSONObject().apply {
                if (!songId.isNullOrBlank()) put("song_id", songId.trim())
                if (!songTitle.isNullOrBlank()) put("song_title", songTitle.trim())
                if (!playlistId.isNullOrBlank()) put("playlist_id", playlistId.trim())
                put("click_action", "FLUTTER_NOTIFICATION_CLICK")
                put("type", "admin_announcement")
            }
            put("data", dataObj)
            put("senderEmail", FirebaseManager.ADMIN_EMAIL)
            put("timestamp", System.currentTimeMillis())
        }

        var deliveryStatus = "Dispatched via Cloud Function ($cleanTarget)"
        var functionCallSucceeded = false

        // 1. Invoke Cloud Function securely with Firebase ID Token
        try {
            val req = Request.Builder()
                .url(cloudFunctionUrl)
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer $adminIdToken")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            httpClient.newCall(req).execute().use { response ->
                val responseString = response.body?.string() ?: ""
                Log.d(TAG, "Cloud Function response HTTP ${response.code}: $responseString")
                if (response.isSuccessful) {
                    deliveryStatus = "Dispatched via Cloud Function (HTTP ${response.code})"
                    functionCallSucceeded = true
                } else {
                    deliveryStatus = "Cloud Function response (HTTP ${response.code}): ${response.message.ifBlank { "Function Error" }}"
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Cloud Function HTTP call exception: ${t.message}")
            deliveryStatus = "Queued (Cloud Function endpoint unreachable: ${t.message})"
        }

        // 2. Mirror into Supabase notifications table if configured (for edge triggers / history)
        if (SupabaseConfig.isConfigured()) {
            try {
                val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
                val anonKey = SupabaseConfig.getSupabaseAnonKey()
                val url = "$baseUrl/rest/v1/notifications"

                val dbPayload = JSONObject().apply {
                    put("id", recordId)
                    put("title", title.trim())
                    put("body", body.trim())
                    put("image_url", imageUrl?.trim()?.ifBlank { null } ?: JSONObject.NULL)
                    put("target", if (cleanTarget == "specific" && !specificRecipient.isNullOrBlank()) "specific:$specificRecipient" else cleanTarget)
                    put("song_id", songId?.trim()?.ifBlank { null } ?: JSONObject.NULL)
                    put("playlist_id", playlistId?.trim()?.ifBlank { null } ?: JSONObject.NULL)
                    put("created_at", isoFormat.format(Date()))
                    put("status", if (functionCallSucceeded) "dispatched" else "pending")
                    put("sender_email", FirebaseManager.ADMIN_EMAIL)
                }

                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("apikey", anonKey)
                    .header("Authorization", "Bearer $anonKey")
                    .header("Content-Type", "application/json")
                    .header("Prefer", "return=minimal")
                if (adminIdToken.isNotBlank()) {
                    reqBuilder.header("X-Firebase-Auth", adminIdToken)
                }
                val req = reqBuilder.post(dbPayload.toString().toRequestBody(jsonMediaType)).build()
                httpClient.newCall(req).execute().use { response ->
                    Log.d(TAG, "Backend notification mirroring HTTP ${response.code}")
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Backend notification registration skipped: ${t.message}")
            }
        }

        val targetLabel = if (cleanTarget == "specific" && !specificRecipient.isNullOrBlank()) {
            "Specific ($specificRecipient)"
        } else {
            "All Users"
        }

        val record = PushNotificationRecord(
            id = recordId,
            title = title.trim(),
            message = body.trim(),
            imageUrl = imageUrl?.trim()?.ifBlank { null },
            target = targetLabel,
            songId = songId?.trim()?.ifBlank { null },
            songTitle = songTitle?.trim()?.ifBlank { null },
            playlistId = playlistId?.trim()?.ifBlank { null },
            timestamp = System.currentTimeMillis(),
            status = deliveryStatus,
            senderEmail = FirebaseManager.ADMIN_EMAIL
        )

        saveLocalRecord(context, record)
        Result.success(record)
    }

    /**
     * Sends an admin push notification using Cloud Function dispatch.
     */
    suspend fun sendAdminNotification(
        context: Context,
        title: String,
        message: String,
        imageUrl: String? = null,
        target: String = "all_users",
        songId: String? = null,
        songTitle: String? = null,
        playlistId: String? = null
    ): Result<PushNotificationRecord> {
        return sendAdminNotificationViaCloudFunction(
            context = context,
            title = title,
            body = message,
            target = target,
            imageUrl = imageUrl,
            songId = songId,
            songTitle = songTitle,
            playlistId = playlistId
        )
    }

    /**
     * Dispatches an immediate test notification to this device using the system NotificationManager
     * so that the administrator can test the formatting, icon, and deep-link handling locally.
     */
    fun postDeviceTestNotification(
        context: Context,
        title: String,
        message: String,
        songId: String? = null,
        playlistId: String? = null
    ) {
        com.example.util.AppNotificationChannels.initChannels(context)
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = com.example.util.AppNotificationChannels.GENERAL_CHANNEL_ID

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (songId != null) {
                putExtra("DEEP_LINK_SONG_ID", songId)
            }
            if (playlistId != null) {
                putExtra("DEEP_LINK_PLAYLIST_ID", playlistId)
            }
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            System.currentTimeMillis().toInt(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(com.example.util.AppNotificationChannels.NOTIFICATION_ICON_RES)
            .setColor(androidx.core.content.ContextCompat.getColor(context, com.example.R.color.purple_500))
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        notificationManager.notify(System.currentTimeMillis().toInt(), notification)
    }

    /**
     * Clears any stale or invalid pending topic operations from the Firebase TopicsStore
     * if Google Play Services or network registration is unavailable, preventing background
     * 'Failed to sync topics. Won't retry sync. FCM Registration failed!' error logs.
     */
    fun cleanupInvalidTopicQueueIfUnsupported(context: Context) {
        try {
            val gmsStatus = try {
                com.google.android.gms.common.GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
            } catch (e: Throwable) {
                -1
            }
            if (gmsStatus != com.google.android.gms.common.ConnectionResult.SUCCESS) {
                context.getSharedPreferences("com.google.android.gms.appid", Context.MODE_PRIVATE)
                    .edit()
                    .remove("topic_operation_queue")
                    .apply()
            }
        } catch (t: Throwable) {
            // Ignore cache cleanup errors
        }
    }

    private const val TAG_FCM = "GlassMusicFCM"
    private const val TAG_TOPIC = "GlassMusicTopic"
    private const val TOPIC_PREFS_NAME = "fcm_topic_subscriptions"
    private const val KEY_SUBSCRIBED_TOKEN = "all_users_subscribed_token"
    private const val KEY_SUBSCRIBED_ALL_USERS = "all_users_subscribed"
    private const val KEY_LAST_ERROR = "all_users_last_error"
    private const val KEY_LAST_SYNC_AT = "all_users_last_sync_at"
    private const val MAX_TOPIC_ATTEMPTS = 3

    private val topicScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val topicSyncInFlight = AtomicBoolean(false)

    private fun maskToken(token: String?): String {
        val clean = token?.trim().orEmpty()
        if (clean.isEmpty()) return "<empty>"
        val prefix = clean.take(8)
        return "$prefix... (len=${clean.length})"
    }

    fun isSubscribedToAllUsers(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(TOPIC_PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_SUBSCRIBED_ALL_USERS, false) &&
            !prefs.getString(KEY_SUBSCRIBED_TOKEN, null).isNullOrBlank()
    }

    /**
     * Re-subscribes to the all_users topic whenever FCM rotates or issues a new registration token
     * (e.g. app reinstall, token refresh, or first initialization).
     */
    fun resubscribeOnTokenRefresh(context: Context, newToken: String) {
        if (newToken.isBlank()) {
            Log.w(TAG_FCM, "onNewToken received blank token; skipping all_users resubscription")
            return
        }
        val appContext = context.applicationContext
        Log.i(TAG_FCM, "Token refresh registered: token=${maskToken(newToken)}")
        Log.i(TAG_TOPIC, "Token rotated; invalidating cached subscription and re-subscribing to '${NewMusicNotificationHelper.TOPIC_ALL_USERS}'")

        try {
            val prefs = appContext.getSharedPreferences(TOPIC_PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .remove(KEY_SUBSCRIBED_TOKEN)
                .putBoolean(KEY_SUBSCRIBED_ALL_USERS, false)
                .apply()

            performTopicSubscriptionWithRetry(
                context = appContext,
                token = newToken,
                attempt = 1,
                reason = "token_refresh"
            )
        } catch (t: Throwable) {
            Log.e(TAG_TOPIC, "FCM token refresh topic subscription error: ${t.message}", t)
        }
    }

    /**
     * Subscribes device to the public all_users FCM topic safely with bounded retries.
     * Persists the subscribed token so reinstalled apps or rotated tokens automatically re-subscribe,
     * while avoiding redundant topic sync network calls when already subscribed with the current token.
     */
    fun subscribeToUpdatesTopic(context: Context? = null, force: Boolean = false) {
        val appContext = context?.applicationContext
        try {
            if (appContext != null) {
                val gmsStatus = try {
                    com.google.android.gms.common.GoogleApiAvailability.getInstance()
                        .isGooglePlayServicesAvailable(appContext)
                } catch (_: Throwable) {
                    -1
                }
                if (gmsStatus != com.google.android.gms.common.ConnectionResult.SUCCESS) {
                    Log.w(TAG_FCM, "Google Play Services unavailable (status=$gmsStatus); cannot retrieve FCM token or subscribe to '${NewMusicNotificationHelper.TOPIC_ALL_USERS}'")
                    cleanupInvalidTopicQueueIfUnsupported(appContext)
                    return
                }
            }

            if (!force && !topicSyncInFlight.compareAndSet(false, true)) {
                Log.d(TAG_TOPIC, "Topic sync already in progress for '${NewMusicNotificationHelper.TOPIC_ALL_USERS}'; coalescing request")
                return
            }

            try {
                FirebaseMessaging.getInstance().isAutoInitEnabled = true
            } catch (_: Throwable) {}

            Log.d(TAG_FCM, "Requesting FCM registration token...")
            FirebaseMessaging.getInstance().token
                .addOnSuccessListener { token ->
                    if (token.isNullOrBlank()) {
                        topicSyncInFlight.set(false)
                        Log.w(TAG_FCM, "FCM token retrieval succeeded with blank token")
                        return@addOnSuccessListener
                    }

                    Log.i(TAG_FCM, "FCM token acquired successfully: token=${maskToken(token)}")
                    val prefs = appContext?.getSharedPreferences(TOPIC_PREFS_NAME, Context.MODE_PRIVATE)
                    val alreadySubscribed = prefs != null &&
                        !force &&
                        prefs.getBoolean(KEY_SUBSCRIBED_ALL_USERS, false) &&
                        prefs.getString(KEY_SUBSCRIBED_TOKEN, null) == token

                    if (alreadySubscribed) {
                        topicSyncInFlight.set(false)
                        Log.d(TAG_TOPIC, "Already subscribed to '${NewMusicNotificationHelper.TOPIC_ALL_USERS}' for current token=${maskToken(token)}")
                        return@addOnSuccessListener
                    }

                    performTopicSubscriptionWithRetry(
                        context = appContext,
                        token = token,
                        attempt = 1,
                        reason = if (force) "forced_sync" else "startup_sync"
                    )
                }
                .addOnFailureListener { e ->
                    topicSyncInFlight.set(false)
                    Log.w(TAG_FCM, "FCM token retrieval failed: ${e.message}", e)
                    appContext?.let {
                        it.getSharedPreferences(TOPIC_PREFS_NAME, Context.MODE_PRIVATE)
                            .edit()
                            .putString(KEY_LAST_ERROR, "token_fetch_failed: ${e.message}")
                            .apply()
                        cleanupInvalidTopicQueueIfUnsupported(it)
                    }
                }
        } catch (t: Throwable) {
            topicSyncInFlight.set(false)
            Log.e(TAG_TOPIC, "FCM topic subscription error: ${t.message}", t)
        }
    }

    private fun performTopicSubscriptionWithRetry(
        context: Context?,
        token: String,
        attempt: Int,
        reason: String
    ) {
        val topic = NewMusicNotificationHelper.TOPIC_ALL_USERS
        Log.i(TAG_TOPIC, "Subscribing to topic '$topic' (attempt=$attempt/$MAX_TOPIC_ATTEMPTS, reason=$reason, token=${maskToken(token)})")

        try {
            FirebaseMessaging.getInstance().subscribeToTopic(topic)
                .addOnSuccessListener {
                    topicSyncInFlight.set(false)
                    context?.getSharedPreferences(TOPIC_PREFS_NAME, Context.MODE_PRIVATE)
                        ?.edit()
                        ?.putString(KEY_SUBSCRIBED_TOKEN, token)
                        ?.putBoolean(KEY_SUBSCRIBED_ALL_USERS, true)
                        ?.putLong(KEY_LAST_SYNC_AT, System.currentTimeMillis())
                        ?.remove(KEY_LAST_ERROR)
                        ?.apply()
                    Log.i(TAG_TOPIC, "Subscribed successfully to FCM topic '$topic' (attempt=$attempt, token=${maskToken(token)})")
                }
                .addOnFailureListener { e ->
                    val errMsg = e.message ?: e::class.java.simpleName
                    Log.w(TAG_TOPIC, "Failed subscribing to topic '$topic' (attempt=$attempt/$MAX_TOPIC_ATTEMPTS): $errMsg", e)
                    context?.getSharedPreferences(TOPIC_PREFS_NAME, Context.MODE_PRIVATE)
                        ?.edit()
                        ?.putString(KEY_LAST_ERROR, "attempt_$attempt: $errMsg")
                        ?.apply()

                    if (attempt < MAX_TOPIC_ATTEMPTS) {
                        val backoffMs = when (attempt) {
                            1 -> 2_000L
                            2 -> 6_000L
                            else -> 15_000L
                        }
                        Log.i(TAG_TOPIC, "Scheduling topic '$topic' subscription retry ${attempt + 1}/$MAX_TOPIC_ATTEMPTS in ${backoffMs}ms")
                        topicScope.launch {
                            delay(backoffMs)
                            performTopicSubscriptionWithRetry(
                                context = context,
                                token = token,
                                attempt = attempt + 1,
                                reason = "${reason}_retry"
                            )
                        }
                    } else {
                        topicSyncInFlight.set(false)
                        Log.e(TAG_TOPIC, "Exhausted $MAX_TOPIC_ATTEMPTS topic subscription attempts for '$topic': $errMsg")
                    }
                }
        } catch (t: Throwable) {
            topicSyncInFlight.set(false)
            Log.e(TAG_TOPIC, "Unexpected exception subscribing to '$topic' (attempt=$attempt): ${t.message}", t)
        }
    }
}
