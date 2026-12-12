package com.example.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.os.Build
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.data.AudioSourceResolver
import com.example.data.Song
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.selects.onTimeout

// --- Playback State Machine Models ---

enum class PlaybackState {
    IDLE,
    LOADING,
    BUFFERING,
    PLAYING,
    PAUSED,
    ENDED,
    ERROR
}

enum class PlaybackIntent {
    PLAY,
    PAUSED
}

enum class PlaybackTrigger {
    USER_PLAY,
    USER_RESUME,
    USER_PAUSE,
    AUTO_NEXT,
    AUDIO_FOCUS_LOSS,
    AUDIO_FOCUS_GAIN,
    LIFECYCLE,
    RESTORE_STATE,
    MEDIA_SESSION,
    NOTIFICATION,
    BUFFER_READY,
    PLAYER_READY,
    QUEUE_CHANGE,
    SLEEP_TIMER,
    ERROR_FALLBACK,
    UNKNOWN
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class MusicPlaybackManager private constructor(context: Context) {
    private val TAG = "MusicPlaybackManager"
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    // Coroutine Scope for playback operations
    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // Single Authoritative ExoPlayer instance
    private val player: ExoPlayer

    // State Flows
    private val _currentSong = MutableStateFlow<Song?>(null)
    val currentSong: StateFlow<Song?> = _currentSong.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    // Explicit state machine flows
    private val _playbackIntent = MutableStateFlow(PlaybackIntent.PAUSED)
    val playbackIntent: StateFlow<PlaybackIntent> = _playbackIntent.asStateFlow()

    private val _playerState = MutableStateFlow(PlaybackState.IDLE)
    val playerState: StateFlow<PlaybackState> = _playerState.asStateFlow()

    private val _lastTrigger = MutableStateFlow(PlaybackTrigger.UNKNOWN)
    val lastTrigger: StateFlow<PlaybackTrigger> = _lastTrigger.asStateFlow()

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _currentProgress = MutableStateFlow(0L)
    val currentProgress: StateFlow<Long> = _currentProgress.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _playbackPitch = MutableStateFlow(1.0f)
    val playbackPitch: StateFlow<Float> = _playbackPitch.asStateFlow()

    private val _isShuffle = MutableStateFlow(false)
    val isShuffle: StateFlow<Boolean> = _isShuffle.asStateFlow()

    private val _isRepeat = MutableStateFlow(false)
    val isRepeat: StateFlow<Boolean> = _isRepeat.asStateFlow()

    private val _playbackErrorMessage = MutableStateFlow<String?>(null)
    val playbackErrorMessage: StateFlow<String?> = _playbackErrorMessage.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    // Queue management
    private val originalQueue = mutableListOf<Song>()
    private val playQueue = mutableListOf<Song>()
    private var currentIndex = -1

    // Audio effects
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var presetReverb: PresetReverb? = null

    private val _isEqualizerEnabled = MutableStateFlow(false)
    val isEqualizerEnabled = _isEqualizerEnabled.asStateFlow()

    private val _bassBoostStrength = MutableStateFlow(0)
    val bassBoostStrength = _bassBoostStrength.asStateFlow()

    private val _virtualizerStrength = MutableStateFlow(0)
    val virtualizerStrength = _virtualizerStrength.asStateFlow()

    private val _loudnessGain = MutableStateFlow(0)
    val loudnessGain = _loudnessGain.asStateFlow()

    private val _reverbPreset = MutableStateFlow(0.toShort())
    val reverbPreset = _reverbPreset.asStateFlow()

    // Sleep Timer
    private var sleepTimerJob: Job? = null
    private val _sleepTimeRemaining = MutableStateFlow(0L)
    val sleepTimeRemaining = _sleepTimeRemaining.asStateFlow()

    private val _stopOnCurrentSongEnd = MutableStateFlow(false)
    val stopOnCurrentSongEnd = _stopOnCurrentSongEnd.asStateFlow()

    // Audio focus tracking
    private var pausedDueToFocusLoss = false
    private var audioFocusRequest: AudioFocusRequest? = null

    // Passive analytics origin metadata (never affects ExoPlayer queue or playback behavior)
    data class PlaybackOriginContext(
        val contextType: String = "library",
        val playlistId: String? = null,
        val playlistName: String? = null
    )

    private val _playbackOriginContext = MutableStateFlow(PlaybackOriginContext())
    val playbackOriginContext: StateFlow<PlaybackOriginContext> = _playbackOriginContext.asStateFlow()

    @Volatile
    private var wrappedPlaybackOwnerKey: String? = null

    fun setWrappedPlaybackOwner(ownerPageKey: String?) {
        wrappedPlaybackOwnerKey = ownerPageKey?.trim()?.takeIf { it.isNotBlank() }
    }

    fun getWrappedPlaybackOwner(): String? = wrappedPlaybackOwnerKey

    fun setPlaybackOriginContext(
        contextType: String = "library",
        playlistId: String? = null,
        playlistName: String? = null
    ) {
        val normalizedType = contextType.trim().ifBlank { "library" }
        if (normalizedType != "wrapped") {
            wrappedPlaybackOwnerKey = null
        }
        _playbackOriginContext.value = PlaybackOriginContext(
            contextType = normalizedType,
            playlistId = playlistId?.trim()?.takeIf { it.isNotBlank() },
            playlistName = playlistName?.trim()?.takeIf { it.isNotBlank() }
        )
    }

    // Service callback
    var onStateChangedListener: (() -> Unit)? = null
    var onSongSkipped: ((Song) -> Unit)? = null
    var onSongCompleted: ((Song) -> Unit)? = null
    var onAnalyticsTrackStarted: ((Song, Boolean) -> Unit)? = null
    var onAnalyticsTrackCompleted: ((Song) -> Unit)? = null
    var onAnalyticsSeekPerformed: ((Song?, Long, Long) -> Unit)? = null
    var onAnalyticsTrackSkipped: ((Song, Long, Long) -> Unit)? = null
    var onAnalyticsPlaybackError: ((Song?, String) -> Unit)? = null
    var onAnalyticsSessionFlush: (() -> Unit)? = null
    var onAnalyticsQueueAction: ((actionType: String, fromSong: Song?, toSong: Song?) -> Unit)? = null
    var onAnalyticsTrackReplayed: ((Song) -> Unit)? = null

    // Audio Focus Listener
    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                pausedDueToFocusLoss = false
                pause(trigger = PlaybackTrigger.AUDIO_FOCUS_LOSS, manually = false)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (_playbackIntent.value == PlaybackIntent.PLAY && _isPlaying.value) {
                    pausedDueToFocusLoss = true
                    pause(trigger = PlaybackTrigger.AUDIO_FOCUS_LOSS, manually = false)
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                player.volume = if (_isMuted.value) 0f else 1.0f
                if (pausedDueToFocusLoss && _playbackIntent.value == PlaybackIntent.PLAY) {
                    pausedDueToFocusLoss = false
                    play(trigger = PlaybackTrigger.AUDIO_FOCUS_GAIN)
                } else {
                    pausedDueToFocusLoss = false
                    // NEVER automatically play if intent is PAUSED
                }
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlayingNow: Boolean) {
            if (_playbackIntent.value == PlaybackIntent.PAUSED && isPlayingNow) {
                // CRITICAL SAFEGUARD: User intended PAUSED, prevent unsolicited playback
                Log.w(TAG, "Prevented unsolicited resume: forcing player.pause() because intent is PAUSED")
                player.pause()
                _isPlaying.value = false
                _playerState.value = PlaybackState.PAUSED
                onStateChangedListener?.invoke()
                return
            }

            _isPlaying.value = isPlayingNow
            _playerState.value = if (isPlayingNow) {
                PlaybackState.PLAYING
            } else if (_isBuffering.value) {
                PlaybackState.BUFFERING
            } else if (_currentSong.value == null) {
                PlaybackState.IDLE
            } else {
                PlaybackState.PAUSED
            }
            wakeProgressUpdater()
            onStateChangedListener?.invoke()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    _isBuffering.value = true
                    _playerState.value = PlaybackState.BUFFERING
                    if (_playbackIntent.value == PlaybackIntent.PAUSED) {
                        player.pause()
                    }
                }
                Player.STATE_READY -> {
                    _isBuffering.value = false
                    consecutiveErrorCount = 0
                    _playbackErrorMessage.value = null
                    val realDuration = player.duration
                    if (realDuration > 0 && realDuration != C.TIME_UNSET) {
                        _duration.value = realDuration
                    }

                    if (_playbackIntent.value == PlaybackIntent.PAUSED) {
                        // User intended PAUSED: enforce pause
                        player.pause()
                        _isPlaying.value = false
                        _playerState.value = PlaybackState.PAUSED
                    } else {
                        _isPlaying.value = player.isPlaying
                        _playerState.value = if (player.isPlaying) PlaybackState.PLAYING else PlaybackState.PAUSED
                    }
                    Log.d("AudioPlayback", "[AUDIO]\nselected song: ${_currentSong.value?.title}\naudio URL: ${player.currentMediaItem?.localConfiguration?.uri}\nload status: READY\nerror: none\nplay status: ${if (player.isPlaying) "PLAYING" else "READY"}")
                    onStateChangedListener?.invoke()
                }
                Player.STATE_ENDED -> {
                    _isBuffering.value = false
                    if (_playbackIntent.value == PlaybackIntent.PLAY) {
                        handleSongCompletion()
                    } else {
                        _isPlaying.value = false
                        _playerState.value = PlaybackState.ENDED
                    }
                }
                Player.STATE_IDLE -> {
                    _isBuffering.value = false
                    _playerState.value = PlaybackState.IDLE
                }
            }
            wakeProgressUpdater()
        }

        override fun onPlayerError(error: PlaybackException) {
            val currSong = _currentSong.value
            val uri = player.currentMediaItem?.localConfiguration?.uri
            Log.e("AudioPlayback", "[AUDIO]\nselected song: ${currSong?.title}\naudio URL: $uri\nload status: ERROR\nerror: ${error.message}\nplay status: FAILED", error)
            _isBuffering.value = false
            _playerState.value = PlaybackState.ERROR
            _playbackErrorMessage.value = "Playback error: ${error.message ?: "Inaccessible audio URL"}"
            try {
                onAnalyticsPlaybackError?.invoke(currSong, error.message ?: "Inaccessible audio URL")
            } catch (_: Throwable) {
            }
            consecutiveErrorCount++

            // Only attempt auto-advance if playback was actively intended to play
            // and limit consecutive errors to prevent infinite looping across broken streams
            if (_playbackIntent.value == PlaybackIntent.PLAY && consecutiveErrorCount < 3 && playQueue.size > 1) {
                managerScope.launch {
                    delay(500)
                    if (_playbackIntent.value == PlaybackIntent.PLAY) {
                        handleNext(PlaybackTrigger.AUTO_NEXT)
                    } else {
                        _isPlaying.value = false
                    }
                }
            } else {
                _isPlaying.value = false
                _playbackIntent.value = PlaybackIntent.PAUSED
                consecutiveErrorCount = 0
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            initAudioEffects(audioSessionId)
        }
    }

    private var consecutiveErrorCount = 0

    init {
        // High-performance network and streaming data source factory with standard RFC User-Agent
        val userAgent = try {
            androidx.media3.common.util.Util.getUserAgent(appContext, "GlassMusic")
        } catch (e: Exception) {
            "GlassMusic/2.0 (Android)"
        }

        val defaultHeaders = mutableMapOf<String, String>()
        defaultHeaders["Accept"] = "*/*"

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setConnectTimeoutMs(20000)
            .setReadTimeoutMs(20000)
            .setAllowCrossProtocolRedirects(true)
            .setKeepPostFor302Redirects(true)
            .setDefaultRequestProperties(defaultHeaders)

        val upstreamDataSourceFactory = DefaultDataSource.Factory(appContext, httpDataSourceFactory)
        // Direct network streaming data source with ZERO audio disk caching
        val dataSourceFactory = upstreamDataSourceFactory

        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        val optimizedLoadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                2000, // minBufferMs
                10000, // maxBufferMs
                600,  // bufferForPlaybackMs
                1200  // bufferForPlaybackAfterRebufferMs
            )
            .build()

        val audioAttributes = androidx.media3.common.AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        val renderersFactory = object : androidx.media3.exoplayer.DefaultRenderersFactory(appContext) {
            override fun buildVideoRenderers(
                context: Context,
                extensionRendererMode: Int,
                mediaCodecSelector: androidx.media3.exoplayer.mediacodec.MediaCodecSelector,
                enableDecoderFallback: Boolean,
                eventHandler: android.os.Handler,
                eventListener: androidx.media3.exoplayer.video.VideoRendererEventListener,
                allowedVideoJoiningTimeMs: Long,
                out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>
            ) {
                // GlassMusic is an audio player; omit video decoders completely
                // to prevent unnecessary CCodec/MediaCodec system interface queries on Android/emulator.
            }

            override fun buildImageRenderers(
                out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>
            ) {
                // Audio player does not render images via ExoPlayer
            }

            override fun buildCameraMotionRenderers(
                context: Context,
                extensionRendererMode: Int,
                out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>
            ) {
                // Audio player does not require camera motion renderers
            }
        }.apply {
            setExtensionRendererMode(androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
            setEnableDecoderFallback(true)
        }

        player = ExoPlayer.Builder(appContext, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(optimizedLoadControl)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus= */ false)
            .build()

        player.addListener(playerListener)

        setupProgressUpdater()
    }

    companion object {
        @Volatile
        private var INSTANCE: MusicPlaybackManager? = null

        fun getInstance(context: Context): MusicPlaybackManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: MusicPlaybackManager(context).also { INSTANCE = it }
            }
        }

        internal fun shouldStopWrappedPlayback(
            originContextType: String,
            currentOwnerKey: String?,
            activeStoryOwnerKey: String?
        ): Boolean {
            val isWrappedOwned = originContextType == "wrapped" || currentOwnerKey != null
            if (!isWrappedOwned) return false
            if (activeStoryOwnerKey == null) return true
            return currentOwnerKey == null || currentOwnerKey != activeStoryOwnerKey
        }
    }

    // Event-driven progress updater: 0Hz when paused/idle, subscriber-aware cadence while playing
    private val progressWakeSignal = Channel<Unit>(Channel.CONFLATED)

    private fun wakeProgressUpdater() {
        progressWakeSignal.trySend(Unit)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun setupProgressUpdater() {
        // Wake immediately whenever UI attaches to currentProgress (e.g., screen turns on / player opens)
        managerScope.launch {
            _currentProgress.subscriptionCount
                .map { it > 0 }
                .distinctUntilChanged()
                .collect { hasSubscribers ->
                    if (hasSubscribers) {
                        wakeProgressUpdater()
                    }
                }
        }

        managerScope.launch {
            while (isActive) {
                var isPlayingNow = false
                try {
                    isPlayingNow = player.isPlaying
                    val currentPos = player.currentPosition.coerceAtLeast(0L)
                    val realDuration = player.duration

                    if (realDuration > 0 && realDuration != C.TIME_UNSET && _duration.value != realDuration) {
                        _duration.value = realDuration
                    }

                    val effectiveDur = if (_duration.value > 0) _duration.value else Long.MAX_VALUE
                    val clampedPos = currentPos.coerceIn(0L, effectiveDur)
                    if (_currentProgress.value != clampedPos) {
                        _currentProgress.value = clampedPos
                    }

                    if (_playbackIntent.value == PlaybackIntent.PLAY && _isPlaying.value != isPlayingNow) {
                        _isPlaying.value = isPlayingNow
                    }
                } catch (_: Exception) {
                    // Safe error handling
                }

                if (!isPlayingNow) {
                    // Suspend completely while paused/idle until play/seek/track/state change wakes us
                    progressWakeSignal.receive()
                } else {
                    val hasUiObserver = _currentProgress.subscriptionCount.value > 0
                    val intervalMs = if (hasUiObserver) 50L else 1000L
                    select<Unit> {
                        progressWakeSignal.onReceive { }
                        onTimeout(intervalMs) { }
                    }
                }
            }
        }
    }

    // Set Queue and Start Playback
    fun setQueue(songs: List<Song>, startIndex: Int, autoPlay: Boolean = true) {
        originalQueue.clear()
        originalQueue.addAll(songs)

        playQueue.clear()
        playQueue.addAll(songs)

        _isShuffle.value = false
        currentIndex = startIndex.coerceIn(0, (playQueue.size - 1).coerceAtLeast(0))

        if (autoPlay) {
            _playbackIntent.value = PlaybackIntent.PLAY
            playIndex(currentIndex, trigger = PlaybackTrigger.USER_PLAY, autoPlay = true)
        } else {
            _playbackIntent.value = PlaybackIntent.PAUSED
            playIndex(currentIndex, trigger = PlaybackTrigger.QUEUE_CHANGE, autoPlay = false)
        }
    }

    private fun playIndex(
        index: Int,
        trigger: PlaybackTrigger = PlaybackTrigger.USER_PLAY,
        autoPlay: Boolean = true
    ) {
        if (index < 0 || index >= playQueue.size) {
            _isPlaying.value = false
            return
        }

        currentIndex = index
        val song = playQueue[currentIndex]
        _currentSong.value = song
        com.example.firebase.FirebaseManager.logSongPlay(song)
        try {
            onAnalyticsTrackStarted?.invoke(song, autoPlay)
        } catch (_: Throwable) {
        }
        _currentProgress.value = 0L
        _duration.value = if (song.duration > 0) song.duration else 0L
        _lastTrigger.value = trigger
        _playbackErrorMessage.value = null
        if (trigger != PlaybackTrigger.AUTO_NEXT) {
            consecutiveErrorCount = 0
        }

        if (autoPlay) {
            _playbackIntent.value = PlaybackIntent.PLAY
            pausedDueToFocusLoss = false
        } else {
            _playbackIntent.value = PlaybackIntent.PAUSED
        }

        try {
            player.stop()
            player.clearMediaItems()

            val mediaUri = AudioSourceResolver.resolveAudioUri(song)
            Log.d("AudioPlayback", "[AUDIO]\nselected song: ${song.title}\naudio URL: $mediaUri\nload status: PREPARING\nerror: none\nplay status: ${if (autoPlay) "STARTING" else "IDLE"}")

            val metadataBuilder = androidx.media3.common.MediaMetadata.Builder()
                .setTitle(song.title)
                .setArtist(song.artist)
                .setAlbumTitle(song.album)
            val artworkUriStr = AudioSourceResolver.resolveArtworkUri(song)
            if (!artworkUriStr.isNullOrBlank()) {
                metadataBuilder.setArtworkUri(android.net.Uri.parse(artworkUriStr))
            }
            val mediaItem = MediaItem.Builder()
                .setUri(mediaUri)
                .setMediaId(song.id)
                .setMediaMetadata(metadataBuilder.build())
                .build()

            player.setMediaItem(mediaItem)
            player.playbackParameters = PlaybackParameters(_playbackSpeed.value, _playbackPitch.value)
            player.prepare()

            if (autoPlay && _playbackIntent.value == PlaybackIntent.PLAY) {
                if (requestAudioFocus()) {
                    player.volume = if (_isMuted.value) 0f else 1.0f
                    player.play()
                    _isPlaying.value = true
                    _playerState.value = PlaybackState.PLAYING
                    onStateChangedListener?.invoke()
                }
            } else {
                player.pause()
                _isPlaying.value = false
                _playerState.value = PlaybackState.PAUSED
                onStateChangedListener?.invoke()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to prepare playback for song at index $index: ${song.path}", e)
        }
    }

    private fun handleSongCompletion() {
        if (_playbackIntent.value != PlaybackIntent.PLAY) {
            // Manual pause is NOT completion - do not auto-advance if paused
            return
        }

        val completedSong = _currentSong.value
        if (completedSong != null) {
            try {
                onAnalyticsTrackCompleted?.invoke(completedSong)
            } catch (_: Throwable) {
            }
            try {
                onSongCompleted?.invoke(completedSong)
            } catch (e: Exception) {
                Log.w(TAG, "onSongCompleted listener error: ${e.message}")
            }
        }

        if (_stopOnCurrentSongEnd.value) {
            _stopOnCurrentSongEnd.value = false
            pause(trigger = PlaybackTrigger.SLEEP_TIMER, manually = true)
            seekTo(0L)
        } else if (_isRepeat.value) {
            // Repeat current track seamlessly
            if (completedSong != null) {
                try {
                    onAnalyticsTrackReplayed?.invoke(completedSong)
                } catch (_: Throwable) {
                }
            }
            playIndex(currentIndex, trigger = PlaybackTrigger.AUTO_NEXT, autoPlay = true)
        } else {
            // Advance to next track in queue
            if (playQueue.isNotEmpty()) {
                var nextIdx = currentIndex + 1
                if (nextIdx >= playQueue.size) {
                    nextIdx = 0 // Loop around queue
                }
                playIndex(nextIdx, trigger = PlaybackTrigger.AUTO_NEXT, autoPlay = true)
            } else {
                _isPlaying.value = false
                _playbackIntent.value = PlaybackIntent.PAUSED
                _playerState.value = PlaybackState.ENDED
                _currentProgress.value = 0L
            }
        }
    }

    /**
     * Resumes or starts playback. Sets intended state to PLAY.
     */
    fun play(trigger: PlaybackTrigger = PlaybackTrigger.USER_PLAY) {
        _playbackIntent.value = PlaybackIntent.PLAY
        _lastTrigger.value = trigger
        pausedDueToFocusLoss = false

        if (player.playbackState == Player.STATE_IDLE && _currentSong.value != null) {
            playIndex(currentIndex, trigger = trigger, autoPlay = true)
            return
        }

        if (requestAudioFocus()) {
            player.volume = if (_isMuted.value) 0f else 1.0f
            player.play()
            _isPlaying.value = true
            _playerState.value = PlaybackState.PLAYING
            onStateChangedListener?.invoke()
        }
    }

    fun setMuted(muted: Boolean) {
        _isMuted.value = muted
        player.volume = if (muted) 0f else 1.0f
    }

    /**
     * Pauses playback unconditionally and sets intended state to PAUSED.
     * Crucial: A manual PAUSE must always win over automatic resume.
     */
    fun pause(trigger: PlaybackTrigger = PlaybackTrigger.USER_PAUSE, manually: Boolean = true) {
        _playbackIntent.value = PlaybackIntent.PAUSED
        _lastTrigger.value = trigger
        if (manually || trigger == PlaybackTrigger.USER_PAUSE) {
            pausedDueToFocusLoss = false
        }

        // Unconditionally call player.pause() to ensure playWhenReady is false
        player.pause()
        _isPlaying.value = false
        _playerState.value = PlaybackState.PAUSED
        onStateChangedListener?.invoke()
    }

    /**
     * Stops and clears temporary Wrapped playback when leaving its owning Story Page
     * or exiting Wrapped. Never interrupts playback initiated outside Wrapped.
     */
    fun stopWrappedPlayback(activeStoryOwnerKey: String? = null): Boolean {
        val currentOwner = wrappedPlaybackOwnerKey
        val originType = _playbackOriginContext.value.contextType
        if (!shouldStopWrappedPlayback(originType, currentOwner, activeStoryOwnerKey)) {
            return false
        }

        wrappedPlaybackOwnerKey = null
        pausedDueToFocusLoss = false
        consecutiveErrorCount = 0
        _stopOnCurrentSongEnd.value = false
        originalQueue.clear()
        playQueue.clear()
        currentIndex = -1

        _playbackIntent.value = PlaybackIntent.PAUSED
        _lastTrigger.value = PlaybackTrigger.LIFECYCLE
        _isBuffering.value = false
        _isPlaying.value = false
        _playerState.value = PlaybackState.IDLE
        _playbackErrorMessage.value = null
        _currentProgress.value = 0L
        _duration.value = 0L
        _currentSong.value = null
        _playbackOriginContext.value = PlaybackOriginContext()

        try {
            player.playWhenReady = false
            player.stop()
            player.clearMediaItems()
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping Wrapped playback: ${e.message}")
        }
        abandonAudioFocusIfNeeded()
        wakeProgressUpdater()
        onStateChangedListener?.invoke()
        return true
    }

    private fun abandonAudioFocusIfNeeded() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { req ->
                    audioManager.abandonAudioFocusRequest(req)
                }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(audioFocusListener)
            }
        } catch (_: Throwable) {
        }
    }

    fun handleNext(trigger: PlaybackTrigger = PlaybackTrigger.USER_PLAY) {
        if (playQueue.isEmpty()) return

        var nextIdx = currentIndex + 1
        if (nextIdx >= playQueue.size) {
            nextIdx = 0 // Loop back
        }

        // Detect skip/queue transition by user interaction
        val current = _currentSong.value
        val isUserInitiated = trigger == PlaybackTrigger.USER_PLAY || trigger == PlaybackTrigger.MEDIA_SESSION || trigger == PlaybackTrigger.NOTIFICATION
        if (isUserInitiated) {
            try {
                onAnalyticsQueueAction?.invoke("queue_next", current, playQueue.getOrNull(nextIdx))
            } catch (_: Throwable) {
            }
        }
        if (current != null && isUserInitiated) {
            val currentPos = player.currentPosition.coerceAtLeast(0L)
            val actualDur = player.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: _duration.value
            try {
                onAnalyticsTrackSkipped?.invoke(current, currentPos, actualDur)
            } catch (_: Throwable) {
            }
            val isEarlySkip = currentPos in 1..25000L || (actualDur > 0 && currentPos < actualDur * 0.35)
            if (isEarlySkip) {
                try {
                    onSongSkipped?.invoke(current)
                } catch (e: Exception) {
                    Log.w(TAG, "onSongSkipped listener error: ${e.message}")
                }
            }
        }

        val shouldAutoPlay = _playbackIntent.value == PlaybackIntent.PLAY || trigger == PlaybackTrigger.USER_PLAY
        playIndex(nextIdx, trigger = trigger, autoPlay = shouldAutoPlay)
    }

    fun handlePrevious(trigger: PlaybackTrigger = PlaybackTrigger.USER_PLAY) {
        if (playQueue.isEmpty()) return

        val currentPos = player.currentPosition
        if (currentPos > 3000L) {
            _currentSong.value?.let { current ->
                try {
                    onAnalyticsQueueAction?.invoke("replay", current, current)
                } catch (_: Throwable) {
                }
            }
            seekTo(0L)
        } else {
            var prevIdx = currentIndex - 1
            if (prevIdx < 0) {
                prevIdx = playQueue.size - 1 // Loop to end
            }
            try {
                onAnalyticsQueueAction?.invoke("queue_previous", _currentSong.value, playQueue.getOrNull(prevIdx))
            } catch (_: Throwable) {
            }
            val shouldAutoPlay = _playbackIntent.value == PlaybackIntent.PLAY || trigger == PlaybackTrigger.USER_PLAY
            playIndex(prevIdx, trigger = trigger, autoPlay = shouldAutoPlay)
        }
    }

    fun seekTo(progressMs: Long) {
        val prevPos = player.currentPosition.coerceAtLeast(0L)
        val actualDur = player.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: _duration.value
        val maxBound = if (actualDur > 0) actualDur else Long.MAX_VALUE
        val safePos = progressMs.coerceIn(0L, maxBound)
        try {
            onAnalyticsSeekPerformed?.invoke(_currentSong.value, prevPos, safePos)
        } catch (_: Throwable) {
        }
        player.seekTo(safePos)
        _currentProgress.value = safePos
        wakeProgressUpdater()
    }

    fun toggleShuffle() {
        _isShuffle.value = !_isShuffle.value
        val song = _currentSong.value

        if (_isShuffle.value) {
            val otherSongs = playQueue.filter { it != song }.shuffled()
            playQueue.clear()
            song?.let { playQueue.add(it) }
            playQueue.addAll(otherSongs)
            currentIndex = 0
        } else {
            playQueue.clear()
            playQueue.addAll(originalQueue)
            currentIndex = playQueue.indexOf(song).coerceAtLeast(0)
        }
    }

    fun toggleRepeat() {
        _isRepeat.value = !_isRepeat.value
    }

    fun setPlaybackSpeed(speed: Float) {
        _playbackSpeed.value = speed
        player.playbackParameters = PlaybackParameters(speed, _playbackPitch.value)
    }

    fun setPlaybackPitch(pitch: Float) {
        _playbackPitch.value = pitch
        player.playbackParameters = PlaybackParameters(_playbackSpeed.value, pitch)
    }

    // Sleep Timer
    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        _stopOnCurrentSongEnd.value = false
        if (minutes <= 0) {
            _sleepTimeRemaining.value = 0L
            return
        }

        val durationMs = minutes * 60 * 1000L
        val startTime = System.currentTimeMillis()

        sleepTimerJob = managerScope.launch {
            while (true) {
                val elapsed = System.currentTimeMillis() - startTime
                val remaining = durationMs - elapsed
                if (remaining <= 0) {
                    _sleepTimeRemaining.value = 0L
                    pause(trigger = PlaybackTrigger.SLEEP_TIMER, manually = true)
                    break
                }
                _sleepTimeRemaining.value = remaining
                delay(1000)
            }
        }
    }

    fun startSleepTimerAtSongEnd() {
        sleepTimerJob?.cancel()
        _sleepTimeRemaining.value = 0L
        _stopOnCurrentSongEnd.value = true
    }

    fun stopSleepTimer() {
        sleepTimerJob?.cancel()
        _sleepTimeRemaining.value = 0L
        _stopOnCurrentSongEnd.value = false
    }

    // Native Audio Equalizer & Effects Setup
    private fun initAudioEffects(audioSessionId: Int) {
        if (audioSessionId <= 0) return

        releaseAudioEffects()

        // Only instantiate audio effects when the user has actually enabled the equalizer
        if (!_isEqualizerEnabled.value) return

        try {
            equalizer = Equalizer(0, audioSessionId).apply {
                enabled = true
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Equalizer not supported on session $audioSessionId: ${e.message}")
        }

        try {
            bassBoost = BassBoost(0, audioSessionId).apply {
                if (strengthSupported) {
                    setStrength(_bassBoostStrength.value.toShort())
                }
                enabled = true
            }
        } catch (e: Throwable) {
            Log.w(TAG, "BassBoost not supported: ${e.message}")
        }

        try {
            virtualizer = Virtualizer(0, audioSessionId).apply {
                if (strengthSupported) {
                    setStrength(_virtualizerStrength.value.toShort())
                }
                enabled = true
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Virtualizer not supported: ${e.message}")
        }

        try {
            loudnessEnhancer = LoudnessEnhancer(audioSessionId).apply {
                setTargetGain(_loudnessGain.value)
                enabled = true
            }
        } catch (e: Throwable) {
            Log.w(TAG, "LoudnessEnhancer not supported: ${e.message}")
        }

        try {
            presetReverb = PresetReverb(0, audioSessionId).apply {
                preset = _reverbPreset.value
                enabled = true
            }
        } catch (e: Throwable) {
            Log.w(TAG, "PresetReverb not supported: ${e.message}")
        }
    }

    private fun releaseAudioEffects() {
        try { equalizer?.release() } catch (_: Throwable) {}
        equalizer = null
        try { bassBoost?.release() } catch (_: Throwable) {}
        bassBoost = null
        try { virtualizer?.release() } catch (_: Throwable) {}
        virtualizer = null
        try { loudnessEnhancer?.release() } catch (_: Throwable) {}
        loudnessEnhancer = null
        try { presetReverb?.release() } catch (_: Throwable) {}
        presetReverb = null
    }

    fun setEqualizerEnabled(enabled: Boolean) {
        _isEqualizerEnabled.value = enabled
        if (enabled) {
            val sessionId = player.audioSessionId
            if (sessionId > 0 && sessionId != C.AUDIO_SESSION_ID_UNSET) {
                initAudioEffects(sessionId)
            }
        } else {
            releaseAudioEffects()
        }
    }

    fun setBassBoostStrength(strength: Int) {
        _bassBoostStrength.value = strength
        try {
            bassBoost?.let { bb ->
                if (bb.strengthSupported) {
                    bb.setStrength(strength.toShort())
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed setting bass boost strength: ${e.message}")
        }
    }

    fun setVirtualizerStrength(strength: Int) {
        _virtualizerStrength.value = strength
        try {
            virtualizer?.let { v ->
                if (v.strengthSupported) {
                    v.setStrength(strength.toShort())
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed setting virtualizer strength: ${e.message}")
        }
    }

    fun setLoudnessGain(gain: Int) {
        _loudnessGain.value = gain
        try {
            loudnessEnhancer?.setTargetGain(gain)
        } catch (e: Exception) {
            Log.e(TAG, "Failed setting loudness gain: ${e.message}")
        }
    }

    fun setReverbPreset(preset: Short) {
        _reverbPreset.value = preset
        try {
            presetReverb?.preset = preset
        } catch (e: Exception) {
            Log.e(TAG, "Failed setting reverb preset: ${e.message}")
        }
    }

    // Audio Focus Request Setup
    private fun requestAudioFocus(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
            audioFocusRequest = focusRequest
            val res = audioManager.requestAudioFocus(focusRequest)
            return res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            val res = audioManager.requestAudioFocus(
                audioFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
            return res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    fun getAudioSessionId(): Int {
        return player.audioSessionId
    }

    fun getQueue(): List<Song> {
        return playQueue.toList()
    }

    fun getCurrentIndex(): Int {
        return currentIndex
    }

    fun playNext(song: Song) {
        if (playQueue.isEmpty()) {
            playQueue.add(song)
            currentIndex = 0
            playIndex(0, trigger = PlaybackTrigger.USER_PLAY, autoPlay = true)
        } else {
            val existingIndex = playQueue.indexOf(song)
            if (existingIndex != -1) {
                playQueue.removeAt(existingIndex)
                if (existingIndex < currentIndex) {
                    currentIndex--
                }
            }
            val insertIndex = (currentIndex + 1).coerceAtMost(playQueue.size)
            playQueue.add(insertIndex, song)
        }
    }

    fun addToQueue(song: Song) {
        if (playQueue.isEmpty()) {
            playQueue.add(song)
            currentIndex = 0
            playIndex(0, trigger = PlaybackTrigger.USER_PLAY, autoPlay = true)
        } else {
            val existingIndex = playQueue.indexOf(song)
            if (existingIndex != -1) {
                playQueue.removeAt(existingIndex)
                if (existingIndex < currentIndex) {
                    currentIndex--
                }
            }
            playQueue.add(song)
        }
    }

    fun updateSongInQueue(updatedSong: Song) {
        for (i in playQueue.indices) {
            if (playQueue[i].path == updatedSong.path || playQueue[i].id == updatedSong.id) {
                playQueue[i] = updatedSong
            }
        }
        for (i in originalQueue.indices) {
            if (originalQueue[i].path == updatedSong.path || originalQueue[i].id == updatedSong.id) {
                originalQueue[i] = updatedSong
            }
        }
        if (_currentSong.value?.path == updatedSong.path || _currentSong.value?.id == updatedSong.id) {
            _currentSong.value = updatedSong
        }
    }

    fun removeSongFromQueue(songPath: String) {
        val wasCurrentSong = _currentSong.value?.path == songPath || _currentSong.value?.id == songPath
        val wasPlaying = _isPlaying.value && _playbackIntent.value == PlaybackIntent.PLAY

        playQueue.removeAll { it.path == songPath || it.id == songPath }
        originalQueue.removeAll { it.path == songPath || it.id == songPath }

        if (currentIndex >= playQueue.size) {
            currentIndex = (playQueue.size - 1).coerceAtLeast(0)
        }

        if (wasCurrentSong) {
            if (playQueue.isNotEmpty()) {
                playIndex(currentIndex, trigger = PlaybackTrigger.QUEUE_CHANGE, autoPlay = wasPlaying)
            } else {
                _currentSong.value = null
                _isPlaying.value = false
                _playbackIntent.value = PlaybackIntent.PAUSED
                _playerState.value = PlaybackState.IDLE
                player.stop()
            }
        }
    }
}
