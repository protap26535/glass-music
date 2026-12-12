package com.example

import com.example.data.SupabaseStorageRouter
import org.junit.Assert.*
import org.junit.Test

class SupabaseStorageRouterTest {

    @Test
    fun testMediaProjectsConfiguration() {
        val projects = SupabaseStorageRouter.MEDIA_PROJECTS
        assertEquals(4, projects.size)

        assertEquals(2, projects[0].id)
        assertEquals("https://kbczjhwbfbnjejesrxye.supabase.co", projects[0].baseUrl)
        assertEquals("sb_publishable_fT3iXr4wW3gRrrcRCUdhiA_RuahRgkP", projects[0].publishableKey)

        assertEquals(3, projects[1].id)
        assertEquals("https://rhblciegkyrewzmsjqji.supabase.co", projects[1].baseUrl)
        assertEquals("sb_publishable_e0-IZteXaBSrSOpZ4fG7hA_L29fxqon", projects[1].publishableKey)

        assertEquals(4, projects[2].id)
        assertEquals("https://jfveyjyybzhsjfmyciiz.supabase.co", projects[2].baseUrl)
        assertEquals("sb_publishable_kwHwt2InVtu_BYpzuzSxQQ_p3FizQ83", projects[2].publishableKey)

        assertEquals(5, projects[3].id)
        assertEquals("https://xaznsjmntchzolguloqo.supabase.co", projects[3].baseUrl)
        assertEquals("sb_publishable_K79uwaRwrMjiQZ9jOnotVw_20XWbbWc", projects[3].publishableKey)
    }

    @Test
    fun testDeterministicBucketRouting() {
        // Project 2: Music storage
        val musicProject = SupabaseStorageRouter.getStorageProjectForBucket("music")
        assertEquals(2, musicProject.id)
        assertEquals("https://kbczjhwbfbnjejesrxye.supabase.co", musicProject.baseUrl)
        assertEquals(2, SupabaseStorageRouter.getAudioStorageProject().id)

        // Project 3: Covers storage
        val coversProject = SupabaseStorageRouter.getStorageProjectForBucket("covers")
        assertEquals(3, coversProject.id)
        assertEquals("https://rhblciegkyrewzmsjqji.supabase.co", coversProject.baseUrl)
        assertEquals(3, SupabaseStorageRouter.getCoverStorageProject().id)

        // Project 4: Lyrics storage
        val lyricsProject = SupabaseStorageRouter.getStorageProjectForBucket("lyrics")
        assertEquals(4, lyricsProject.id)
        assertEquals("https://jfveyjyybzhsjfmyciiz.supabase.co", lyricsProject.baseUrl)
        assertEquals(4, SupabaseStorageRouter.getLyricsStorageProject().id)

        // Project 5: Artist images storage
        val artistImagesProject = SupabaseStorageRouter.getStorageProjectForBucket("artist-images")
        assertEquals(5, artistImagesProject.id)
        assertEquals("https://xaznsjmntchzolguloqo.supabase.co", artistImagesProject.baseUrl)
        assertEquals(5, SupabaseStorageRouter.getArtistImageStorageProject().id)
    }

    @Test
    fun testSelectStorageProjectByBucketOrKey() {
        assertEquals(2, SupabaseStorageRouter.selectStorageProject("track_123", "music").id)
        assertEquals(3, SupabaseStorageRouter.selectStorageProject("track_123", "covers").id)
        assertEquals(4, SupabaseStorageRouter.selectStorageProject("track_123", "lyrics").id)
        assertEquals(5, SupabaseStorageRouter.selectStorageProject("artist_123", "artist-images").id)

        // By keyword
        assertEquals(3, SupabaseStorageRouter.selectStorageProject("cover_art").id)
        assertEquals(4, SupabaseStorageRouter.selectStorageProject("song_lyrics").id)
        assertEquals(5, SupabaseStorageRouter.selectStorageProject("artist_photo").id)
    }

    @Test
    fun testFindProjectForUrl() {
        val url2 = "https://kbczjhwbfbnjejesrxye.supabase.co/storage/v1/object/public/music/track_1.mp3"
        val url3 = "https://rhblciegkyrewzmsjqji.supabase.co/storage/v1/object/public/covers/cover_1.jpg"
        val url4 = "https://jfveyjyybzhsjfmyciiz.supabase.co/storage/v1/object/public/lyrics/lyrics_1.lrc"
        val url5 = "https://xaznsjmntchzolguloqo.supabase.co/storage/v1/object/public/artist-images/artist_1.jpg"

        assertEquals(2, SupabaseStorageRouter.findProjectForUrl(url2).id)
        assertEquals(3, SupabaseStorageRouter.findProjectForUrl(url3).id)
        assertEquals(4, SupabaseStorageRouter.findProjectForUrl(url4).id)
        assertEquals(5, SupabaseStorageRouter.findProjectForUrl(url5).id)
    }

    @Test
    fun testGetHeadersForUrl() {
        val url2 = "https://kbczjhwbfbnjejesrxye.supabase.co/storage/v1/object/public/music/track_1.mp3"
        val headers2 = SupabaseStorageRouter.getHeadersForUrl(url2)
        assertEquals("sb_publishable_fT3iXr4wW3gRrrcRCUdhiA_RuahRgkP", headers2["apikey"])
        assertEquals("Bearer sb_publishable_fT3iXr4wW3gRrrcRCUdhiA_RuahRgkP", headers2["Authorization"])

        val url3 = "https://rhblciegkyrewzmsjqji.supabase.co/storage/v1/object/public/covers/cover_1.jpg"
        val headers3 = SupabaseStorageRouter.getHeadersForUrl(url3)
        assertEquals("sb_publishable_e0-IZteXaBSrSOpZ4fG7hA_L29fxqon", headers3["apikey"])

        val externalUrl = "https://example.com/audio.mp3"
        val headersExt = SupabaseStorageRouter.getHeadersForUrl(externalUrl)
        assertTrue(headersExt.isEmpty())
    }

    @Test
    fun testBuildPublicUrl() {
        val project2 = SupabaseStorageRouter.PROJECT_2
        val publicUrl = SupabaseStorageRouter.buildPublicUrl(project2, "music", "songs/audio_123.mp3")
        assertEquals(
            "https://kbczjhwbfbnjejesrxye.supabase.co/storage/v1/object/public/music/songs/audio_123.mp3",
            publicUrl
        )
    }
}

