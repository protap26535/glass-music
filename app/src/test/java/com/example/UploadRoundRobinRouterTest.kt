package com.example

import com.example.data.AudioSourceResolver
import com.example.data.Song
import com.example.data.SongSourceType
import com.example.data.SupabaseStorageRouter
import com.example.data.UploadRoundRobinRouter
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class UploadRoundRobinRouterTest {

    @Before
    fun setUp() {
        UploadRoundRobinRouter.resetForTesting()
    }

    @Test
    fun testAudioRoundRobinSequenceAndWraparound() {
        // Song 1 -> Project 2
        val res1 = UploadRoundRobinRouter.reserveAudioSlot()
        assertEquals(2, res1.targetProject.id)
        assertEquals(0, res1.slotIndex)
        UploadRoundRobinRouter.commitSuccess(res1)

        // Song 2 -> Project 3
        val res2 = UploadRoundRobinRouter.reserveAudioSlot()
        assertEquals(3, res2.targetProject.id)
        assertEquals(1, res2.slotIndex)
        UploadRoundRobinRouter.commitSuccess(res2)

        // Song 3 -> Project 4
        val res3 = UploadRoundRobinRouter.reserveAudioSlot()
        assertEquals(4, res3.targetProject.id)
        assertEquals(2, res3.slotIndex)
        UploadRoundRobinRouter.commitSuccess(res3)

        // Song 4 -> Project 5
        val res4 = UploadRoundRobinRouter.reserveAudioSlot()
        assertEquals(5, res4.targetProject.id)
        assertEquals(3, res4.slotIndex)
        UploadRoundRobinRouter.commitSuccess(res4)

        // Song 5 -> Project 2 (Wraps around)
        val res5 = UploadRoundRobinRouter.reserveAudioSlot()
        assertEquals(2, res5.targetProject.id)
        assertEquals(0, res5.slotIndex)
        UploadRoundRobinRouter.commitSuccess(res5)

        // Song 6 -> Project 3
        val res6 = UploadRoundRobinRouter.reserveAudioSlot()
        assertEquals(3, res6.targetProject.id)
        assertEquals(1, res6.slotIndex)
        UploadRoundRobinRouter.commitSuccess(res6)
    }

    @Test
    fun testArtistImageRoundRobinSequenceAndWraparound() {
        // Artist 1 -> Project 2
        val res1 = UploadRoundRobinRouter.reserveArtistSlot()
        assertEquals(2, res1.targetProject.id)
        assertEquals(0, res1.slotIndex)
        UploadRoundRobinRouter.commitSuccess(res1)

        // Artist 2 -> Project 3
        val res2 = UploadRoundRobinRouter.reserveArtistSlot()
        assertEquals(3, res2.targetProject.id)
        assertEquals(1, res2.slotIndex)
        UploadRoundRobinRouter.commitSuccess(res2)

        // Artist 3 -> Project 4
        val res3 = UploadRoundRobinRouter.reserveArtistSlot()
        assertEquals(4, res3.targetProject.id)
        assertEquals(2, res3.slotIndex)
        UploadRoundRobinRouter.commitSuccess(res3)

        // Artist 4 -> Project 5
        val res4 = UploadRoundRobinRouter.reserveArtistSlot()
        assertEquals(5, res4.targetProject.id)
        assertEquals(3, res4.slotIndex)
        UploadRoundRobinRouter.commitSuccess(res4)

        // Artist 5 -> Project 2 (Wraps around)
        val res5 = UploadRoundRobinRouter.reserveArtistSlot()
        assertEquals(2, res5.targetProject.id)
        assertEquals(0, res5.slotIndex)
        UploadRoundRobinRouter.commitSuccess(res5)
    }

    @Test
    fun testIndependentCounters() {
        // Audio upload 1 -> Project 2
        val audio1 = UploadRoundRobinRouter.reserveAudioSlot()
        assertEquals(2, audio1.targetProject.id)
        UploadRoundRobinRouter.commitSuccess(audio1)

        // Audio upload 2 -> Project 3
        val audio2 = UploadRoundRobinRouter.reserveAudioSlot()
        assertEquals(3, audio2.targetProject.id)
        UploadRoundRobinRouter.commitSuccess(audio2)

        // Artist upload 1 should still start at Project 2 (unaffected by audio uploads)
        val artist1 = UploadRoundRobinRouter.reserveArtistSlot()
        assertEquals(2, artist1.targetProject.id)
        assertEquals(0, artist1.slotIndex)
        UploadRoundRobinRouter.commitSuccess(artist1)

        // Next audio is Project 4
        val audio3 = UploadRoundRobinRouter.reserveAudioSlot()
        assertEquals(4, audio3.targetProject.id)

        // Next artist is Project 3
        val artist2 = UploadRoundRobinRouter.reserveArtistSlot()
        assertEquals(3, artist2.targetProject.id)
    }

    @Test
    fun testFailureDoesNotAdvanceSequence() {
        // First reservation for audio -> Project 2
        val res1 = UploadRoundRobinRouter.reserveAudioSlot()
        assertEquals(2, res1.targetProject.id)

        // Simulate failure on upload attempt
        UploadRoundRobinRouter.reportFailure(res1, RuntimeException("Network timeout"))

        // Retry should get the same project (Project 2)
        val retryRes = UploadRoundRobinRouter.reserveAudioSlot()
        assertEquals(2, retryRes.targetProject.id)
        assertEquals(0, retryRes.slotIndex)

        // Now succeed
        UploadRoundRobinRouter.commitSuccess(retryRes)

        // Next reservation should advance to Project 3
        val res2 = UploadRoundRobinRouter.reserveAudioSlot()
        assertEquals(3, res2.targetProject.id)
        assertEquals(1, res2.slotIndex)
    }

    @Test
    fun testPlaybackResolutionAcrossAllFourStorageProjects() {
        val projects = listOf(
            SupabaseStorageRouter.PROJECT_2,
            SupabaseStorageRouter.PROJECT_3,
            SupabaseStorageRouter.PROJECT_4,
            SupabaseStorageRouter.PROJECT_5
        )

        for (project in projects) {
            val audioUrl = "${project.baseUrl}/storage/v1/object/public/music/song_track.mp3"
            val song = Song(
                path = audioUrl,
                title = "Track on Project ${project.id}",
                artist = "Test Artist",
                duration = 180000L,
                album = "Single",
                id = "song-${project.id}",
                audioUrl = audioUrl,
                sourceType = SongSourceType.ONLINE
            )

            val resolved = AudioSourceResolver.resolveOnlineAudioUrl(song)
            assertEquals(audioUrl, resolved)

            // Test header generation
            val headers = SupabaseStorageRouter.getHeadersForUrl(resolved)
            assertEquals(project.publishableKey, headers["apikey"])
            assertEquals("Bearer ${project.publishableKey}", headers["Authorization"])
        }
    }
}
