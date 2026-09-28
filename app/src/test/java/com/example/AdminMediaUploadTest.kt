package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AdminMediaHelper
import com.example.data.AdminUploadState
import com.example.data.SupabaseConfig
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdminMediaUploadTest {

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        SupabaseConfig.init(context)
    }

    @Test
    fun test_fileValidation_mp3_image_lrc() {
        // Audio formats
        assertTrue(AdminMediaHelper.isMp3File("song.mp3", "audio/mpeg"))
        assertTrue(AdminMediaHelper.isMp3File("track.flac", "audio/flac"))
        assertTrue(AdminMediaHelper.isMp3File("recording.m4a", null))
        assertFalse(AdminMediaHelper.isMp3File("document.pdf", "application/pdf"))

        // Image formats
        assertTrue(AdminMediaHelper.isImageFile("cover.jpg", "image/jpeg"))
        assertTrue(AdminMediaHelper.isImageFile("artwork.png", "image/png"))
        assertTrue(AdminMediaHelper.isImageFile("photo.webp", null))
        assertFalse(AdminMediaHelper.isImageFile("song.mp3", "audio/mpeg"))

        // LRC formats
        assertTrue(AdminMediaHelper.isLrcFile("lyrics.lrc", null))
        assertTrue(AdminMediaHelper.isLrcFile("timed_lyrics.txt", "text/plain"))
        assertFalse(AdminMediaHelper.isLrcFile("cover.jpg", "image/jpeg"))
    }

    @Test
    fun test_sanitizeStorageFileName() {
        val clean = AdminMediaHelper.sanitizeStorageFileName("My Cool Song! (Remix) 2026.mp3")
        assertTrue("Sanitized filename should contain base name", clean.startsWith("My_Cool_Song_Remix_2026"))
        assertTrue("Sanitized filename should retain extension", clean.endsWith(".mp3"))
        assertFalse("Sanitized filename should not contain exclamation marks", clean.contains("!"))
        assertFalse("Sanitized filename should not contain spaces", clean.contains(" "))
    }

    @Test
    fun test_storagePublicUrl_generation() {
        val url = SupabaseConfig.buildStoragePublicUrl("music", "chill_track_123.mp3")
        assertTrue("Storage URL should contain Supabase URL", url.contains(SupabaseConfig.getSupabaseUrl()))
        assertTrue("Storage URL should point to storage bucket", url.contains("/storage/v1/object/public/music/chill_track_123.mp3"))
    }

    @Test
    fun test_adminUploadState_flow() {
        val initial = AdminUploadState()
        assertFalse(initial.isUploading)
        assertNull(initial.error)
        assertNull(initial.successMessage)

        val progressState = AdminUploadState(
            isUploading = true,
            progress = 0.5f,
            currentStep = "Uploading audio..."
        )
        assertTrue(progressState.isUploading)
        assertEquals(0.5f, progressState.progress, 0.01f)

        val successState = AdminUploadState(
            isUploading = false,
            progress = 1.0f,
            successMessage = "Song published successfully!"
        )
        assertFalse(successState.isUploading)
        assertNotNull(successState.successMessage)
    }

    @Test
    fun test_realAudioFile_sahiba_5_65MB_contentUri_read_and_copy() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        
        // Create a 5.65 MB file simulating Sahiba.mp3 (approx 5.65 MB = 5,924,454 bytes)
        val sahibaFile = java.io.File(context.cacheDir, "Sahiba.mp3")
        val fiveAndHalfMB = 5 * 1024 * 1024 + 650 * 1024 // ~5.65 MB
        java.io.FileOutputStream(sahibaFile).use { fos ->
            val chunk = ByteArray(64 * 1024) { (it % 128).toByte() }
            var written = 0
            while (written < fiveAndHalfMB) {
                val toWrite = minOf(chunk.size, fiveAndHalfMB - written)
                fos.write(chunk, 0, toWrite)
                written += toWrite
            }
            fos.flush()
        }
        assertEquals(fiveAndHalfMB.toLong(), sahibaFile.length())

        // Obtain content:// URI via FileProvider
        val contentUri = androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            sahibaFile
        )
        assertTrue("URI should be a content:// scheme", contentUri.scheme == "content")
        assertTrue("URI path starts with slash like normal Android content URIs", contentUri.path?.startsWith("/") == true)

        // Verify openStreamWithDetails uses ContentResolver and does NOT treat content URI as a fake local path
        val streamResult = AdminMediaHelper.openStreamWithDetails(context, contentUri)
        assertNotNull("Stream should successfully open for content:// URI", streamResult.stream)
        assertTrue("Stream method should be ContentResolver", streamResult.method.startsWith("ContentResolver"))
        streamResult.stream?.close()

        // Verify copyUriToTempFileWithResult reads all 5.65MB safely via streaming buffer
        val copyResult = AdminMediaHelper.copyUriToTempFileWithResult(context, contentUri, "audio_test", "mp3")
        assertTrue("copyUriToTempFileWithResult should succeed", copyResult.isSuccess)
        val tempFile = copyResult.getOrNull()
        assertNotNull(tempFile)
        assertTrue(tempFile!!.exists())
        assertEquals("Temp file must contain the full 5.65 MB byte count", fiveAndHalfMB.toLong(), tempFile.length())

        // Clean up
        sahibaFile.delete()
        tempFile.delete()
    }
}
