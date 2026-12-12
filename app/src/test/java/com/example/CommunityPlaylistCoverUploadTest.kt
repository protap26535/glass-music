package com.example

import com.example.data.CommunityPlaylistRepository
import com.example.data.SupabaseStorageRouter
import com.example.data.UploadRoundRobinRouter
import com.example.firebase.FirebaseManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CommunityPlaylistCoverUploadTest {

    private lateinit var repository: CommunityPlaylistRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        UploadRoundRobinRouter.init(context)
        UploadRoundRobinRouter.resetForTesting()
        repository = CommunityPlaylistRepository(context)
    }

    @Test
    fun testCoverSlotReservation_RoundRobinRotation() {
        // First cover reservation -> Project 2 (Slot 0)
        val res1 = UploadRoundRobinRouter.reserveCoverSlot()
        assertEquals(2, res1.targetProject.id)
        assertEquals(0, res1.slotIndex)
        UploadRoundRobinRouter.commitSuccess(res1)

        // Second cover reservation -> Project 3 (Slot 1)
        val res2 = UploadRoundRobinRouter.reserveCoverSlot()
        assertEquals(3, res2.targetProject.id)
        assertEquals(1, res2.slotIndex)
        UploadRoundRobinRouter.commitSuccess(res2)

        // Third cover reservation -> Project 4 (Slot 2)
        val res3 = UploadRoundRobinRouter.reserveCoverSlot()
        assertEquals(4, res3.targetProject.id)
        assertEquals(2, res3.slotIndex)
        UploadRoundRobinRouter.commitSuccess(res3)

        // Fourth cover reservation -> Project 5 (Slot 3)
        val res4 = UploadRoundRobinRouter.reserveCoverSlot()
        assertEquals(5, res4.targetProject.id)
        assertEquals(3, res4.slotIndex)
        UploadRoundRobinRouter.commitSuccess(res4)

        // Fifth cover reservation -> Wraps back to Project 2 (Slot 0)
        val res5 = UploadRoundRobinRouter.reserveCoverSlot()
        assertEquals(2, res5.targetProject.id)
        assertEquals(0, res5.slotIndex)
        UploadRoundRobinRouter.commitSuccess(res5)
    }

    @Test
    fun testUnauthorizedUploadCover_BlockedWithoutSession() = runBlocking {
        // When unauthenticated, uploadPlaylistCover must fail with SecurityException immediately
        val dummyBytes = byteArrayOf(1, 2, 3, 4)
        val result = repository.uploadPlaylistCover(dummyBytes, "my_custom_cover.jpg", "image/jpeg")

        assertTrue("Upload must fail when user is not authenticated", result.isFailure)
        val exception = result.exceptionOrNull()
        assertNotNull(exception)
        assertTrue(
            "Exception should indicate authentication required, got: ${exception?.message}",
            exception is SecurityException || exception?.message?.contains("Authentication required", ignoreCase = true) == true
        )
    }

    @Test
    fun testPublicUrlResolution_AllProjects() {
        val path = "playlists/cover_12345_art.jpg"
        val urlP2 = SupabaseStorageRouter.buildPublicUrl(SupabaseStorageRouter.PROJECT_2, "covers", path)
        val urlP3 = SupabaseStorageRouter.buildPublicUrl(SupabaseStorageRouter.PROJECT_3, "covers", path)
        val urlP4 = SupabaseStorageRouter.buildPublicUrl(SupabaseStorageRouter.PROJECT_4, "covers", path)
        val urlP5 = SupabaseStorageRouter.buildPublicUrl(SupabaseStorageRouter.PROJECT_5, "covers", path)

        assertTrue(urlP2.startsWith("https://kbczjhwbfbnjejesrxye.supabase.co/storage/v1/object/public/covers/"))
        assertTrue(urlP3.startsWith("https://rhblciegkyrewzmsjqji.supabase.co/storage/v1/object/public/covers/"))
        assertTrue(urlP4.startsWith("https://jfveyjyybzhsjfmyciiz.supabase.co/storage/v1/object/public/covers/"))
        assertTrue(urlP5.startsWith("https://xaznsjmntchzolguloqo.supabase.co/storage/v1/object/public/covers/"))
    }
}
