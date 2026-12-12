package com.example.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.data.Song
import com.example.util.EmbeddedArtworkExtractor
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MusicService : Service() {
    private val TAG = "MusicService"
    private val binder = MusicServiceBinder()
    private lateinit var playbackManager: MusicPlaybackManager
    private var mediaSession: MediaSession? = null

    // Coroutine Scope for background I/O operations
    private val serviceJob = Job()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)
    private var updateJob: Job? = null

    companion object {
        const val CHANNEL_ID = "glass_music_playback"
        const val NOTIFICATION_ID = 8012

        const val ACTION_PLAY = "com.example.glassmusic.PLAY"
        const val ACTION_PAUSE = "com.example.glassmusic.PAUSE"
        const val ACTION_NEXT = "com.example.glassmusic.NEXT"
        const val ACTION_PREVIOUS = "com.example.glassmusic.PREVIOUS"
    }

    inner class MusicServiceBinder : Binder() {
        fun getService(): MusicService = this@MusicService
    }

    override fun onCreate() {
        super.onCreate()
        playbackManager = MusicPlaybackManager.getInstance(applicationContext)
        setupMediaSession()

        // Sync service state with Playback Manager
        playbackManager.onStateChangedListener = {
            updateNotification()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.action?.let { action ->
            when (action) {
                ACTION_PLAY -> playbackManager.play(PlaybackTrigger.NOTIFICATION)
                ACTION_PAUSE -> playbackManager.pause(trigger = PlaybackTrigger.NOTIFICATION, manually = true)
                ACTION_NEXT -> playbackManager.handleNext(PlaybackTrigger.NOTIFICATION)
                ACTION_PREVIOUS -> playbackManager.handlePrevious(PlaybackTrigger.NOTIFICATION)
            }
        }
        return START_NOT_STICKY
    }

    private fun setupMediaSession() {
        mediaSession = MediaSession(applicationContext, "GlassMusicSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    playbackManager.play(PlaybackTrigger.MEDIA_SESSION)
                }

                override fun onPause() {
                    playbackManager.pause(trigger = PlaybackTrigger.MEDIA_SESSION, manually = true)
                }

                override fun onSkipToNext() {
                    playbackManager.handleNext(PlaybackTrigger.MEDIA_SESSION)
                }

                override fun onSkipToPrevious() {
                    playbackManager.handlePrevious(PlaybackTrigger.MEDIA_SESSION)
                }

                override fun onSeekTo(pos: Long) {
                    playbackManager.seekTo(pos)
                }
            })
            isActive = true
        }
    }

    private var cachedArtworkSongKey: String? = null
    private var cachedArtworkBitmap: Bitmap? = null
    private var lastMetadataKey: String? = null
    private var lastMetadataDuration: Long = -1L
    private var lastNotifiedForegroundKey: String? = null

    private fun updateNotification() {
        val song = playbackManager.currentSong.value
        val isPlaying = playbackManager.isPlaying.value

        if (song == null) {
            cachedArtworkSongKey = null
            cachedArtworkBitmap = null
            lastMetadataKey = null
            lastMetadataDuration = -1L
            lastNotifiedForegroundKey = null
            stopForeground(true)
            mediaSession?.isActive = false
            return
        }

        val songArtworkKey = "${song.path}|${song.artworkUri.orEmpty()}"
        val durationMs = playbackManager.duration.value
        val metadataKey = "${song.path}|${song.title}|${song.artist}|${song.album}"
        val foregroundKey = "$metadataKey|$isPlaying|$durationMs"
        if (lastNotifiedForegroundKey == foregroundKey) {
            return
        }

        // Cancel pending/previous notification update job to ensure strict thread-safety
        updateJob?.cancel()
        updateJob = serviceScope.launch {
            // Reuse cached notification bitmap when toggling Play/Pause on the same song
            val artworkBitmap = if (cachedArtworkSongKey == songArtworkKey && cachedArtworkBitmap != null) {
                cachedArtworkBitmap
            } else {
                withContext(Dispatchers.IO) {
                    getSongArtworkBitmap(applicationContext, song)
                }?.also { bmp ->
                    cachedArtworkSongKey = songArtworkKey
                    cachedArtworkBitmap = bmp
                }
            }

            // Only update MediaSession Metadata when track identity or duration changed
            if (lastMetadataKey != metadataKey || lastMetadataDuration != durationMs) {
                val metadataBuilder = MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, song.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, song.artist)
                    .putString(MediaMetadata.METADATA_KEY_ALBUM, song.album)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs)

                if (artworkBitmap != null) {
                    metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ART, artworkBitmap)
                    metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artworkBitmap)
                }
                mediaSession?.setMetadata(metadataBuilder.build())
                lastMetadataKey = metadataKey
                lastMetadataDuration = durationMs
            }

            // Sync with MediaSession PlaybackState
            val stateBuilder = PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_SKIP_TO_NEXT or
                    PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                    PlaybackState.ACTION_SEEK_TO
                )
                .setState(
                    if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    playbackManager.currentProgress.value,
                    playbackManager.playbackSpeed.value
                )
            mediaSession?.setPlaybackState(stateBuilder.build())
            mediaSession?.isActive = true

            createNotificationChannel()

            // Main Intent (opens player on click)
            val mainIntent = Intent(applicationContext, MainActivity::class.java)
            val mainPendingIntent = PendingIntent.getActivity(
                applicationContext, 0, mainIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            // Action Intents
            val prevIntent = Intent(applicationContext, MusicService::class.java).apply { action = ACTION_PREVIOUS }
            val prevPending = PendingIntent.getService(applicationContext, 1, prevIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

            // Use distinct PendingIntents for PLAY (code 2) and PAUSE (code 4) to bypass system caching bugs
            val playPausePending = if (isPlaying) {
                val pauseIntent = Intent(applicationContext, MusicService::class.java).apply { action = ACTION_PAUSE }
                PendingIntent.getService(applicationContext, 4, pauseIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            } else {
                val playIntent = Intent(applicationContext, MusicService::class.java).apply { action = ACTION_PLAY }
                PendingIntent.getService(applicationContext, 2, playIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            }

            val nextIntent = Intent(applicationContext, MusicService::class.java).apply { action = ACTION_NEXT }
            val nextPending = PendingIntent.getService(applicationContext, 3, nextIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

            val playPauseIcon = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            val notificationSmallIcon = com.example.util.AppNotificationChannels.NOTIFICATION_ICON_RES

            val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(applicationContext, CHANNEL_ID)
                    .setSmallIcon(notificationSmallIcon)
                    .setColor(applicationContext.getColor(com.example.R.color.purple_500))
                    .setContentTitle(song.title)
                    .setContentText(song.artist)
                    .setSubText(song.album)
                    .setOngoing(isPlaying)
                    .setContentIntent(mainPendingIntent)
                    .setStyle(
                        Notification.MediaStyle()
                            .setMediaSession(mediaSession?.sessionToken)
                            .setShowActionsInCompactView(0, 1, 2)
                    )
                    .addAction(
                        Notification.Action.Builder(
                            android.R.drawable.ic_media_previous,
                            "Previous",
                            prevPending
                        ).build()
                    )
                    .addAction(
                        Notification.Action.Builder(
                            playPauseIcon,
                            if (isPlaying) "Pause" else "Play",
                            playPausePending
                        ).build()
                    )
                    .addAction(
                        Notification.Action.Builder(
                            android.R.drawable.ic_media_next,
                            "Next",
                            nextPending
                        ).build()
                    )
                    .apply {
                        if (artworkBitmap != null) {
                            setLargeIcon(artworkBitmap)
                        }
                    }
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .build()
            } else {
                NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                    .setSmallIcon(notificationSmallIcon)
                    .setColor(androidx.core.content.ContextCompat.getColor(applicationContext, com.example.R.color.purple_500))
                    .setContentTitle(song.title)
                    .setContentText(song.artist)
                    .setSubText(song.album)
                    .setOngoing(isPlaying)
                    .setContentIntent(mainPendingIntent)
                    .addAction(android.R.drawable.ic_media_previous, "Previous", prevPending)
                    .addAction(playPauseIcon, if (isPlaying) "Pause" else "Play", playPausePending)
                    .addAction(android.R.drawable.ic_media_next, "Next", nextPending)
                    .apply {
                        if (artworkBitmap != null) {
                            setLargeIcon(artworkBitmap)
                        }
                    }
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .build()
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            lastNotifiedForegroundKey = foregroundKey
        }
    }

    private fun createNotificationChannel() {
        com.example.util.AppNotificationChannels.initChannels(applicationContext)
    }

    override fun onBind(intent: Intent?): IBinder {
        return binder
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        runCatching { playbackManager.onAnalyticsSessionFlush?.invoke() }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        runCatching { playbackManager.onAnalyticsSessionFlush?.invoke() }
        serviceJob.cancel()
        mediaSession?.release()
        super.onDestroy()
    }

    private fun decodeSampledBitmap(bytes: ByteArray, maxDim: Int = 384): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var inSampleSize = 1
            if (bounds.outWidth > maxDim || bounds.outHeight > maxDim) {
                val halfW = bounds.outWidth / 2
                val halfH = bounds.outHeight / 2
                while ((halfW / inSampleSize) >= maxDim && (halfH / inSampleSize) >= maxDim) {
                    inSampleSize *= 2
                }
            }
            val decodeOpts = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                this.inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        } catch (_: Throwable) {
            null
        }
    }

    // --- Helper Methods for Prioritized Artwork & Fallback Generation ---
    private fun getSongArtworkBitmap(context: Context, song: Song): Bitmap? {
        // ① Check disk artwork cache with LRU touch
        val cachedBytes = com.example.cache.CacheManager.getCachedArtwork(context, song.path)
        if (cachedBytes != null && cachedBytes.isNotEmpty()) {
            decodeSampledBitmap(cachedBytes)?.let { return it }
        }

        // ② Check online song artwork using shared OkHttpClient pool
        if (song.isOnline && !song.artworkUri.isNullOrBlank() && (song.artworkUri.startsWith("http://") || song.artworkUri.startsWith("https://"))) {
            try {
                val request = okhttp3.Request.Builder().url(song.artworkUri).build()
                com.example.data.SupabaseApiClient.sharedHttpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val bytes = response.body?.bytes()
                        if (bytes != null && bytes.isNotEmpty()) {
                            com.example.cache.CacheManager.putCachedArtwork(context, song.path, bytes)
                            decodeSampledBitmap(bytes)?.let { return it }
                        }
                    }
                }
            } catch (_: Exception) {
                // Ignore and fall back
            }
        }

        // ③ Pure-Kotlin embedded extraction without JNI error logging
        val file = File(song.path)
        if (file.exists()) {
            val bytes = EmbeddedArtworkExtractor.extractArtwork(file)
            if (bytes != null && bytes.isNotEmpty()) {
                com.example.cache.CacheManager.putCachedArtwork(context, song.path, bytes)
                decodeSampledBitmap(bytes)?.let { return it }
            }
        }

        // ④ Beautiful default placeholder (Deterministic, unique, visual gradient)
        return generateDynamicPlaceholderBitmap(song)
    }

    private fun generateDynamicPlaceholderBitmap(song: Song): Bitmap {
        val size = 256
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        val canvas = android.graphics.Canvas(bitmap)
        
        // Generate deterministic gradient colors based on title and artist hash
        val hash = (song.title + song.artist).hashCode()
        val presets = listOf(
            Pair(0xFF8E24AA.toInt(), 0xFF3F51B5.toInt()), // Purple to Indigo
            Pair(0xFFFF1744.toInt(), 0xFFD500F9.toInt()), // Red to Purple
            Pair(0xFF00E676.toInt(), 0xFF00B0FF.toInt()), // Green to Cyan
            Pair(0xFFFF9100.toInt(), 0xFFFF3D00.toInt()), // Amber to Orange
            Pair(0xFF1DE9B6.toInt(), 0xFF00E5FF.toInt()), // Teal to Cyan
            Pair(0xFF3D5AFE.toInt(), 0xFF00E5FF.toInt()), // Blue to Cyan
            Pair(0xFFF50057.toInt(), 0xFFFF8A80.toInt()), // Pink to Coral
            Pair(0xFF311B92.toInt(), 0xFF0091EA.toInt())  // Deep Purple to Blue
        )
        val colorPair = presets[Math.abs(hash % presets.size)]
        
        val paint = android.graphics.Paint().apply {
            isAntiAlias = true
            shader = android.graphics.LinearGradient(
                0f, 0f, size.toFloat(), size.toFloat(),
                colorPair.first, colorPair.second,
                android.graphics.Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        
        // Circle overlays for depth
        val overlayPaint = android.graphics.Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.WHITE
            alpha = 20
        }
        canvas.drawCircle(size * 0.3f, size * 0.3f, size * 0.4f, overlayPaint)
        canvas.drawCircle(size * 0.7f, size * 0.7f, size * 0.3f, overlayPaint)
        
        // First Letter of Title centered
        val textPaint = android.graphics.Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.WHITE
            textSize = 96f
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
            setShadowLayer(6f, 0f, 2f, android.graphics.Color.BLACK)
        }
        
        val text = song.title.firstOrNull()?.toString()?.uppercase() ?: "?"
        val textBounds = android.graphics.Rect()
        textPaint.getTextBounds(text, 0, text.length, textBounds)
        val textHeight = textBounds.height()
        canvas.drawText(text, size / 2f, (size / 2f) + (textHeight / 2f), textPaint)
        
        return bitmap
    }
}

