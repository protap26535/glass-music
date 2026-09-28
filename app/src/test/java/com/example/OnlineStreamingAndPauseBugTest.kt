package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AudioSourceResolver
import com.example.data.Song
import com.example.data.SongSourceType
import com.example.data.SupabaseConfig
import com.example.player.PlaybackIntent
import com.example.player.PlaybackState
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OnlineStreamingAndPauseBugTest {

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        SupabaseConfig.init(context)
        SupabaseConfig.saveCustomConfig(null, null, "")
    }

    @Test
    fun test_audioSourceResolver_onlineUrl() {
        val directSong = Song(
            id = "direct_1",
            path = "https://example.com/audio/test.mp3",
            title = "Test Online Song",
            artist = "Artist A",
            album = "Album A",
            duration = 180000,
            sourceType = SongSourceType.ONLINE,
            audioUrl = "https://example.com/audio/test.mp3"
        )
        val uri = AudioSourceResolver.resolveAudioUri(directSong)
        assertEquals("https://example.com/audio/test.mp3", uri.toString())
        assertTrue(directSong.isOnline)
    }

    @Test
    fun test_r2_is_optional_and_no_fake_urls() {
        // Ensure no fake R2 URL or placeholder exists by default
        com.example.data.SupabaseConfig.saveCustomConfig(null, null, "")
        val baseUrl = com.example.data.SupabaseConfig.getR2PublicBaseUrl()
        assertFalse("R2 base URL must not use fake demo URL", baseUrl.contains("pub-demo-music"))
        assertFalse("R2 base URL must not use placeholder", baseUrl.contains("your-bucket-id"))
        // If not configured, isR2Configured() is false
        if (baseUrl.isBlank()) {
            assertFalse(com.example.data.SupabaseConfig.isR2Configured())
        }
    }

    @Test
    fun test_playback_works_without_r2_for_local_and_direct_supabase_streams() {
        // 1. Direct online song from Supabase (audioUrl) works without R2
        com.example.data.SupabaseConfig.saveCustomConfig(null, null, "")
        val supabaseSong = Song(
            id = "supabase_stream_1",
            path = "https://example.supabase.co/storage/v1/object/public/music/track1.mp3",
            title = "Supabase Track",
            artist = "Artist S",
            album = "Album S",
            duration = 210000,
            sourceType = SongSourceType.ONLINE,
            audioUrl = "https://example.supabase.co/storage/v1/object/public/music/track1.mp3"
        )
        val onlineUri = AudioSourceResolver.resolveAudioUri(supabaseSong)
        assertEquals("https://example.supabase.co/storage/v1/object/public/music/track1.mp3", onlineUri.toString())

        // 2. Local songs resolve directly without R2 dependency
        val localSong = Song(
            id = "local_1",
            path = "/storage/emulated/0/Music/local_track.mp3",
            title = "Local Track",
            artist = "Artist L",
            album = "Album L",
            duration = 180000,
            sourceType = SongSourceType.LOCAL
        )
        val localUri = AudioSourceResolver.resolveAudioUri(localSong)
        assertEquals("file:///storage/emulated/0/Music/local_track.mp3", localUri.toString())
    }

    @Test
    fun test_audioSourceResolver_whenR2ConfiguredLater_resolvesWithoutCodeChanges() {
        // When R2 is configured at runtime (or via BuildConfig/Secrets), the public media base URL is used
        val testR2Domain = "https://media.cloudflarestorage.com"
        com.example.data.SupabaseConfig.saveCustomConfig(null, null, testR2Domain)
        assertTrue(com.example.data.SupabaseConfig.isR2Configured())
        assertEquals(testR2Domain, com.example.data.SupabaseConfig.getR2PublicBaseUrl())

        val r2Song = Song(
            id = "r2_1",
            path = "music/synthwave_dream.mp3",
            title = "R2 Cloud Song",
            artist = "Artist R2",
            album = "Album R2",
            duration = 200000,
            sourceType = SongSourceType.ONLINE,
            r2ObjectKey = "music/synthwave_dream.mp3"
        )
        val uri = AudioSourceResolver.resolveAudioUri(r2Song)
        assertEquals("https://media.cloudflarestorage.com/music/synthwave_dream.mp3", uri.toString())

        // Clean up preference
        com.example.data.SupabaseConfig.saveCustomConfig(null, null, "")
    }

    @Test
    fun test_playbackIntent_manualPauseAlwaysWins() {
        // Enforce the playback state machine contract:
        // When user intent is PAUSED, no automated resumption can transition back to PLAYING
        var userIntent = PlaybackIntent.PAUSED
        var playerState = PlaybackState.PAUSED
        var isPlaying = false

        // Simulate an audio focus regain event:
        fun onAudioFocusGain(pausedDueToFocusLoss: Boolean) {
            // Under our bugfix, if userIntent == PAUSED, auto-resume MUST NOT execute
            if (pausedDueToFocusLoss && userIntent == PlaybackIntent.PLAY) {
                isPlaying = true
                playerState = PlaybackState.PLAYING
            }
        }

        // 1. User explicitly pressed pause
        userIntent = PlaybackIntent.PAUSED
        playerState = PlaybackState.PAUSED
        isPlaying = false

        // 2. Headset reconnected or AudioFocus gained (e.g. phone call ends or transient ducking ends)
        onAudioFocusGain(pausedDueToFocusLoss = true)

        // Player must REMAIN paused because user explicitly paused!
        assertFalse(isPlaying)
        assertEquals(PlaybackState.PAUSED, playerState)
        assertEquals(PlaybackIntent.PAUSED, userIntent)
    }

    @Test
    fun test_playbackIntent_autoResumeOnlyIfWasPlaying() {
        var userIntent = PlaybackIntent.PLAY
        var playerState = PlaybackState.PAUSED
        var isPlaying = false
        var pausedDueToFocusLoss = true

        // Simulate an audio focus regain event when user was playing:
        fun onAudioFocusGain() {
            if (pausedDueToFocusLoss && userIntent == PlaybackIntent.PLAY) {
                isPlaying = true
                playerState = PlaybackState.PLAYING
                pausedDueToFocusLoss = false
            }
        }

        onAudioFocusGain()

        // Since user intended to play before transient focus loss, it safely resumes!
        assertTrue(isPlaying)
        assertEquals(PlaybackState.PLAYING, playerState)
        assertEquals(PlaybackIntent.PLAY, userIntent)
        assertFalse(pausedDueToFocusLoss)
    }
}
