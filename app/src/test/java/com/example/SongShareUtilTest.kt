package com.example

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.Song
import com.example.data.SupabaseConfig
import com.example.firebase.NewMusicNotificationHelper
import com.example.util.SongShareUtil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SongShareUtilTest {

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        SupabaseConfig.init(context)
        SupabaseConfig.saveShareBaseUrl(null)
    }

    @After
    fun tearDown() {
        SupabaseConfig.saveShareBaseUrl(null)
    }

    @Test
    fun testGetShareableSongUrl_defaultsToCleanSupabasePath() {
        val song = Song(
            id = "c3f8e5c1-9d2a-4f51-b018-971a9e88bf92",
            title = "Midnight City",
            artist = "M83",
            path = "/storage/emulated/0/Music/song.mp3",
            duration = 240000L,
            album = "Hurry Up, We're Dreaming",
            genre = "Synthwave"
        )

        val url = SongShareUtil.getShareableSongUrl(song)
        assertTrue("URL must use HTTPS", url.startsWith("https://"))
        assertTrue(
            "URL must use clean path /functions/v1/song/<id>",
            url.endsWith("/functions/v1/song/c3f8e5c1-9d2a-4f51-b018-971a9e88bf92")
        )
        assertFalse("URL must not use legacy ?id= query parameter", url.contains("?id="))
    }

    @Test
    fun testGetShareableSongUrl_usesCustomDomainWhenConfigured() {
        SupabaseConfig.saveShareBaseUrl("https://glassmusic.app/")
        val song = Song(
            id = "c3f8e5c1-9d2a-4f51-b018-971a9e88bf92",
            title = "Midnight City",
            artist = "M83",
            path = "https://cdn.example.com/audio.mp3",
            duration = 240000L,
            album = "Hurry Up, We're Dreaming"
        )

        val url = SongShareUtil.getShareableSongUrl(song)
        assertEquals(
            "https://glassmusic.app/song/c3f8e5c1-9d2a-4f51-b018-971a9e88bf92",
            url
        )
    }

    @Test
    fun testFormatShareText_isCleanSpotifyStyleWithoutEmojis() {
        val song = Song(
            id = "test-track-123",
            title = "Starboy",
            artist = "The Weeknd",
            path = "https://cdn.example.com/audio.mp3",
            duration = 230000L,
            album = "Starboy"
        )

        val shareText = SongShareUtil.formatShareText(song)
        val expectedUrl = SongShareUtil.getShareableSongUrl(song)
        assertEquals(
            "Listen to Starboy by The Weeknd on Glass Music:\n$expectedUrl",
            shareText
        )
        assertFalse("Share text must not contain music note emoji", shareText.contains("🎵"))
    }

    @Test
    fun testFormatShareText_handlesUnknownArtistGracefully() {
        val song = Song(
            id = "track-456",
            title = "Instrumental Track",
            artist = "<unknown>",
            path = "https://cdn.example.com/audio.mp3",
            duration = 180000L,
            album = "Instrumentals"
        )

        val shareText = SongShareUtil.formatShareText(song)
        val expectedUrl = SongShareUtil.getShareableSongUrl(song)
        assertEquals(
            "Listen to Instrumental Track on Glass Music:\n$expectedUrl",
            shareText
        )
        assertFalse("Share text should not print <unknown>", shareText.contains("<unknown>"))
    }

    @Test
    fun testUrlEncodingSpecialCharactersRoundTripsViaDeepLinkExtractor() {
        val song = Song(
            id = "rock & roll/track#1",
            title = "Rock & Roll",
            artist = "Led Zeppelin",
            path = "/music/rock.mp3",
            duration = 210000L,
            album = "Led Zeppelin IV"
        )

        val url = SongShareUtil.getShareableSongUrl(song)
        val extractedId = NewMusicNotificationHelper.extractSongIdFromIntent(
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
        )
        assertEquals("rock & roll/track#1", extractedId)
    }

    @Test
    fun testDeepLinkUriParsing_allSupportedSchemesAndEdgeCases() {
        val uuid = "c3f8e5c1-9d2a-4f51-b018-971a9e88bf92"

        // 1. Custom scheme
        assertEquals(
            uuid,
            NewMusicNotificationHelper.extractSongIdFromIntent(
                Intent(Intent.ACTION_VIEW, Uri.parse("remixglass://song/$uuid"))
            )
        )

        // 2. Custom domain App Link clean path
        assertEquals(
            uuid,
            NewMusicNotificationHelper.extractSongIdFromIntent(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://glassmusic.app/song/$uuid"))
            )
        )

        // 3. Supabase Edge Function clean path
        assertEquals(
            uuid,
            NewMusicNotificationHelper.extractSongIdFromIntent(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://oobzfsnjhpbcfhmubvgn.supabase.co/functions/v1/song/$uuid"))
            )
        )

        // 4. Legacy Supabase query parameter link
        assertEquals(
            uuid,
            NewMusicNotificationHelper.extractSongIdFromIntent(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://oobzfsnjhpbcfhmubvgn.supabase.co/functions/v1/song?id=$uuid"))
            )
        )

        // 5. Bare /song paths without a track ID must return null (not "song")
        assertNull(
            NewMusicNotificationHelper.extractSongIdFromIntent(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://glassmusic.app/song"))
            )
        )
        assertNull(
            NewMusicNotificationHelper.extractSongIdFromIntent(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://oobzfsnjhpbcfhmubvgn.supabase.co/functions/v1/song"))
            )
        )
        assertNull(
            NewMusicNotificationHelper.extractSongIdFromIntent(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://oobzfsnjhpbcfhmubvgn.supabase.co/functions/v1/song/default-cover.png"))
            )
        )
        assertNull(
            NewMusicNotificationHelper.extractSongIdFromIntent(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://oobzfsnjhpbcfhmubvgn.supabase.co/functions/v1/song/.well-known/assetlinks.json"))
            )
        )

        // 6. www custom domain App Link
        assertEquals(
            uuid,
            NewMusicNotificationHelper.extractSongIdFromIntent(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.glassmusic.app/song/$uuid"))
            )
        )
    }

    @Test
    fun testDifferentSongsProduceDistinctShareUrlsAndDescriptions() {
        val songA = Song(
            id = "aaaaaaaa-1111-4111-8111-111111111111",
            title = "Blinding Lights",
            artist = "The Weeknd",
            path = "https://cdn.example.com/a.mp3",
            duration = 200000L,
            album = "After Hours"
        )
        val songB = Song(
            id = "bbbbbbbb-2222-4222-8222-222222222222",
            title = "Levitating",
            artist = "Dua Lipa",
            path = "https://cdn.example.com/b.mp3",
            duration = 203000L,
            album = "Future Nostalgia"
        )

        val urlA = SongShareUtil.getShareableSongUrl(songA)
        val urlB = SongShareUtil.getShareableSongUrl(songB)
        assertTrue(urlA != urlB)
        assertTrue(urlA.endsWith("/${songA.id}"))
        assertTrue(urlB.endsWith("/${songB.id}"))

        val textA = SongShareUtil.formatShareText(songA)
        val textB = SongShareUtil.formatShareText(songB)
        assertTrue(textA.contains("Blinding Lights") && textA.contains("The Weeknd") && textA.contains(urlA))
        assertTrue(textB.contains("Levitating") && textB.contains("Dua Lipa") && textB.contains(urlB))
    }
}
