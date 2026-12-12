package com.example.data

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

enum class BulkItemStatus {
    PENDING,
    PREPARING,
    UPLOADING_AUDIO,
    UPLOADING_COVER,
    UPLOADING_LYRICS,
    INSERTING_DATABASE,
    COMPLETED,
    FAILED,
    SKIPPED
}

data class BulkTrackItem(
    val id: String = UUID.randomUUID().toString(),
    val audioUri: Uri,
    val audioFileName: String,
    val audioSizeBytes: Long,
    val audioDurationMs: Long,
    val audioMimeType: String?,
    // Editable metadata fields
    var title: String,
    var artist: String,
    var album: String,
    var genre: String,
    // Companion files
    var coverUri: Uri? = null,
    var coverFileName: String? = null,
    var lyricsUri: Uri? = null,
    var lyricsFileName: String? = null,
    // Detection flags & state
    var isDuplicate: Boolean = false,
    var isSelected: Boolean = true,
    var status: BulkItemStatus = BulkItemStatus.PENDING,
    var progressMessage: String = "",
    var errorMessage: String? = null,
    var uploadedSongId: String? = null
)

object BulkUploadEngine {
    private const val TAG = "BulkUploadEngine"

    /**
     * Scans an Android Storage Access Framework folder tree for all audio tracks,
     * extracts ID3 / container metadata, detects companion artwork/lyrics, and checks for duplicates.
     */
    suspend fun scanDirectoryForTracks(
        context: Context,
        treeUri: Uri,
        repository: OnlineMusicRepository,
        onProgress: ((foundCount: Int, statusText: String) -> Unit)? = null
    ): List<BulkTrackItem> = withContext(Dispatchers.IO) {
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            ?: return@withContext emptyList()

        onProgress?.invoke(0, "Scanning directory...")
        AdminMediaHelper.logDiagnostic("BULK SCAN", "Scanning folder tree: ${rootDoc.name ?: treeUri.toString()}")

        val allFiles = mutableListOf<DocumentFile>()
        collectFilesRecursively(rootDoc, allFiles, maxDepth = 6)

        val audioFiles = mutableListOf<DocumentFile>()
        val imageFiles = mutableListOf<DocumentFile>()
        val lyricsFiles = mutableListOf<DocumentFile>()

        for (file in allFiles) {
            val name = file.name ?: continue
            val mime = file.type
            if (AdminMediaHelper.isMp3File(name, mime)) {
                audioFiles.add(file)
                onProgress?.invoke(audioFiles.size, "Scanning... found ${audioFiles.size} tracks")
            } else if (AdminMediaHelper.isImageFile(name, mime)) {
                imageFiles.add(file)
            } else if (AdminMediaHelper.isLrcFile(name, mime)) {
                lyricsFiles.add(file)
            }
        }

        AdminMediaHelper.logDiagnostic(
            "BULK SCAN",
            "Discovered: ${audioFiles.size} audio tracks, ${imageFiles.size} images, ${lyricsFiles.size} lyrics files"
        )

        val folderLevelCover = imageFiles.firstOrNull { doc ->
            val n = (doc.name ?: "").lowercase(Locale.ROOT)
            n.startsWith("cover") || n.startsWith("folder") || n.startsWith("album") || n.startsWith("front")
        }

        // Fast batch duplicate detection: prefetch existing catalog
        val existingSongsSet = mutableSetOf<String>()
        try {
            val adminSongs = repository.fetchAllAdminSongs().getOrNull()
            if (!adminSongs.isNullOrEmpty()) {
                for (s in adminSongs) {
                    val key = "${s.title.trim().lowercase(Locale.ROOT)}___${s.artist.trim().lowercase(Locale.ROOT)}"
                    existingSongsSet.add(key)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Batch catalog prefetch skipped: ${t.message}")
        }

        val trackItems = mutableListOf<BulkTrackItem>()

        for ((index, audioDoc) in audioFiles.withIndex()) {
            val audioName = audioDoc.name ?: "audio_track.mp3"
            val baseName = audioName.substringBeforeLast(".")

            onProgress?.invoke(audioFiles.size, "Reading metadata (${index + 1}/${audioFiles.size}): $audioName")

            // 1. Extract audio tag metadata
            val meta = AdminMediaHelper.extractAudioMetadata(context, audioDoc.uri)

            // 2. Resolve companion cover art (Exact base name > Folder-level > Embedded picture tag)
            var companionCoverUri: Uri? = null
            var companionCoverName: String? = null

            val exactImage = imageFiles.firstOrNull {
                val n = (it.name ?: "").substringBeforeLast(".")
                n.equals(baseName, ignoreCase = true)
            }

            if (exactImage != null) {
                companionCoverUri = exactImage.uri
                companionCoverName = exactImage.name
            } else if (folderLevelCover != null) {
                companionCoverUri = folderLevelCover.uri
                companionCoverName = folderLevelCover.name
            } else if (meta.embeddedPicture != null && meta.embeddedPicture.isNotEmpty()) {
                val tempUri = AdminMediaHelper.savePictureBytesToTempFile(context, meta.embeddedPicture, "${baseName}_art")
                if (tempUri != null) {
                    companionCoverUri = tempUri
                    companionCoverName = "${baseName}_art.jpg"
                }
            }

            // 3. Resolve companion lyrics (.lrc / .txt)
            val exactLyrics = lyricsFiles.firstOrNull {
                val n = (it.name ?: "").substringBeforeLast(".")
                n.equals(baseName, ignoreCase = true)
            }
            val companionLyricsUri = exactLyrics?.uri
            val companionLyricsName = exactLyrics?.name

            // 4. Duplicate song check in Supabase database
            val checkKey = "${meta.title.trim().lowercase(Locale.ROOT)}___${meta.artist.trim().lowercase(Locale.ROOT)}"
            val isDup = if (existingSongsSet.isNotEmpty()) {
                existingSongsSet.contains(checkKey)
            } else {
                val duplicateResult = repository.checkDuplicateSong(meta.title, meta.artist)
                duplicateResult.getOrDefault(false)
            }

            trackItems.add(
                BulkTrackItem(
                    audioUri = audioDoc.uri,
                    audioFileName = audioName,
                    audioSizeBytes = if (meta.sizeBytes > 0) meta.sizeBytes else audioDoc.length(),
                    audioDurationMs = meta.durationMs,
                    audioMimeType = audioDoc.type ?: "audio/mpeg",
                    title = meta.title,
                    artist = meta.artist,
                    album = meta.album,
                    genre = meta.genre,
                    coverUri = companionCoverUri,
                    coverFileName = companionCoverName,
                    lyricsUri = companionLyricsUri,
                    lyricsFileName = companionLyricsName,
                    isDuplicate = isDup,
                    isSelected = !isDup // Unselect by default if already in catalog
                )
            )
        }

        onProgress?.invoke(trackItems.size, "Found ${trackItems.size} tracks")
        trackItems
    }

    private fun collectFilesRecursively(doc: DocumentFile, collector: MutableList<DocumentFile>, maxDepth: Int, currentDepth: Int = 0) {
        if (currentDepth > maxDepth) return
        val children = try { doc.listFiles() } catch (t: Throwable) { emptyArray() }
        for (child in children) {
            if (child.isDirectory) {
                collectFilesRecursively(child, collector, maxDepth, currentDepth + 1)
            } else if (child.isFile) {
                collector.add(child)
            }
        }
    }

    /**
     * Executes the sequential upload pipeline for a single track item:
     * - Step 1: Upload audio file
     * - Step 2: Upload cover file (if available)
     * - Step 3: Upload lyrics file (if available)
     * - Step 4: Insert metadata row in Supabase songs table
     */
    suspend fun uploadTrack(
        context: Context,
        item: BulkTrackItem,
        repository: OnlineMusicRepository,
        onProgressUpdate: (status: BulkItemStatus, message: String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        // Enforce Admin Verification
        val adminAuth = com.example.firebase.FirebaseManager.verifyAdminAuthorization()
        if (adminAuth.isFailure) {
            val err = "Admin privileges required (protapbarmon865@gmail.com). Please verify admin credentials."
            onProgressUpdate(BulkItemStatus.FAILED, err)
            return@withContext Result.failure(SecurityException(err))
        }

        var tempAudioFile: File? = null
        var tempCoverFile: File? = null
        var tempLyricsFile: File? = null

        try {
            // STEP 1: Process and Upload Audio
            onProgressUpdate(BulkItemStatus.PREPARING, "Reading audio file...")
            val audioExt = item.audioFileName.substringAfterLast(".", "mp3")
            val audioCopyRes = AdminMediaHelper.copyUriToTempFileWithResult(context, item.audioUri, "bulk_audio", audioExt)
            if (audioCopyRes.isFailure) {
                val err = "Failed to read audio stream: ${audioCopyRes.exceptionOrNull()?.message}"
                onProgressUpdate(BulkItemStatus.FAILED, err)
                return@withContext Result.failure(Exception(err))
            }
            tempAudioFile = audioCopyRes.getOrThrow()

            val sanitizedAudioName = AdminMediaHelper.sanitizeStorageFileName(item.audioFileName, "mp3")
            val audioReservation = UploadRoundRobinRouter.reserveAudioSlot()
            val audioProject = audioReservation.targetProject

            onProgressUpdate(BulkItemStatus.UPLOADING_AUDIO, "Uploading audio track (Slot ${audioReservation.slotIndex}, Seq ${audioReservation.sequenceNumber}) to ${audioProject.name} (${tempAudioFile.length() / 1024 / 1024} MB)...")
            val audioUploadRes = repository.uploadStorageFile(
                bucket = "music",
                path = sanitizedAudioName,
                file = tempAudioFile,
                mimeType = item.audioMimeType ?: "audio/mpeg",
                targetProject = audioProject
            )
            if (audioUploadRes.isFailure) {
                val ex = audioUploadRes.exceptionOrNull()
                val err = "Audio storage upload failed on ${audioProject.name}: ${ex?.message}"
                UploadRoundRobinRouter.reportFailure(audioReservation, ex)
                onProgressUpdate(BulkItemStatus.FAILED, err)
                return@withContext Result.failure(Exception(err))
            }
            val audioPublicUrl = audioUploadRes.getOrThrow()
            // Commit round-robin advance on successful audio upload
            UploadRoundRobinRouter.commitSuccess(audioReservation)

            // STEP 2: Optional Cover Upload using independent Round Robin distribution
            var coverPublicUrl: String? = null
            if (item.coverUri != null) {
                val coverReservation = UploadRoundRobinRouter.reserveCoverSlot()
                val coverProject = coverReservation.targetProject
                try {
                    onProgressUpdate(BulkItemStatus.UPLOADING_COVER, "Uploading companion artwork (Slot ${coverReservation.slotIndex}) to ${coverProject.name}...")
                    val coverExt = (item.coverFileName ?: "cover.jpg").substringAfterLast(".", "jpg")
                    val coverCopyRes = AdminMediaHelper.copyUriToTempFileWithResult(context, item.coverUri!!, "bulk_cover", coverExt)
                    if (coverCopyRes.isSuccess) {
                        tempCoverFile = coverCopyRes.getOrThrow()
                        val sanitizedCoverName = AdminMediaHelper.sanitizeStorageFileName(item.coverFileName ?: "cover.jpg", "jpg")
                        val coverUploadRes = repository.uploadStorageFile(
                            bucket = "covers",
                            path = sanitizedCoverName,
                            file = tempCoverFile,
                            mimeType = "image/jpeg",
                            targetProject = coverProject
                        )
                        if (coverUploadRes.isSuccess) {
                            coverPublicUrl = coverUploadRes.getOrThrow()
                            UploadRoundRobinRouter.commitSuccess(coverReservation)
                        } else {
                            UploadRoundRobinRouter.reportFailure(coverReservation, coverUploadRes.exceptionOrNull())
                        }
                    } else {
                        UploadRoundRobinRouter.reportFailure(coverReservation, coverCopyRes.exceptionOrNull())
                    }
                } catch (t: Throwable) {
                    UploadRoundRobinRouter.reportFailure(coverReservation, t)
                    Log.w(TAG, "Optional cover upload skipped: ${t.message}")
                }
            }

            // STEP 3: Optional Lyrics Upload using independent Round Robin distribution
            var lyricsPublicUrl: String? = null
            if (item.lyricsUri != null) {
                val lyricsReservation = UploadRoundRobinRouter.reserveLyricsSlot()
                val lyricsProject = lyricsReservation.targetProject
                try {
                    onProgressUpdate(BulkItemStatus.UPLOADING_LYRICS, "Uploading synchronized lyrics (Slot ${lyricsReservation.slotIndex}) to ${lyricsProject.name} (.lrc)...")
                    val lyricsExt = (item.lyricsFileName ?: "lyrics.lrc").substringAfterLast(".", "lrc")
                    val lyricsCopyRes = AdminMediaHelper.copyUriToTempFileWithResult(context, item.lyricsUri!!, "bulk_lyrics", lyricsExt)
                    if (lyricsCopyRes.isSuccess) {
                        tempLyricsFile = lyricsCopyRes.getOrThrow()
                        val sanitizedLrcName = AdminMediaHelper.sanitizeStorageFileName(item.lyricsFileName ?: "lyrics.lrc", "lrc")
                        val lyricsUploadRes = repository.uploadStorageFile(
                            bucket = "lyrics",
                            path = sanitizedLrcName,
                            file = tempLyricsFile,
                            mimeType = "text/plain",
                            targetProject = lyricsProject
                        )
                        if (lyricsUploadRes.isSuccess) {
                            lyricsPublicUrl = lyricsUploadRes.getOrThrow()
                            UploadRoundRobinRouter.commitSuccess(lyricsReservation)
                        } else {
                            UploadRoundRobinRouter.reportFailure(lyricsReservation, lyricsUploadRes.exceptionOrNull())
                        }
                    } else {
                        UploadRoundRobinRouter.reportFailure(lyricsReservation, lyricsCopyRes.exceptionOrNull())
                    }
                } catch (t: Throwable) {
                    UploadRoundRobinRouter.reportFailure(lyricsReservation, t)
                    Log.w(TAG, "Optional lyrics upload skipped: ${t.message}")
                }
            }

            // STEP 4: Insert Metadata Row in Supabase Database
            onProgressUpdate(BulkItemStatus.INSERTING_DATABASE, "Registering song in Supabase catalog...")
            val metadata = mutableMapOf<String, Any?>(
                "title" to item.title.trim().ifBlank { item.audioFileName.substringBeforeLast(".") },
                "artist" to item.artist.trim().ifBlank { "Unknown Artist" },
                "album" to item.album.trim().ifBlank { "Single" },
                "genre" to item.genre.trim().ifBlank { "Acoustic" },
                "audio_url" to audioPublicUrl,
                "duration" to (item.audioDurationMs / 1000).coerceAtLeast(1L).toInt(),
                "duration_ms" to item.audioDurationMs,
                "is_published" to true,
                "is_featured" to false
            )
            if (!coverPublicUrl.isNullOrBlank()) {
                metadata["cover_url"] = coverPublicUrl
            }
            if (!lyricsPublicUrl.isNullOrBlank()) {
                metadata["lyrics_url"] = lyricsPublicUrl
                metadata["lyrics_lrc_url"] = lyricsPublicUrl
            }

            val insertRes = repository.insertSong(metadata)
            if (insertRes.isFailure) {
                val err = "Database record creation failed: ${insertRes.exceptionOrNull()?.message}"
                Log.e(TAG, "Failed inserting song ${item.title}: $err")
                onProgressUpdate(BulkItemStatus.FAILED, err)
                return@withContext Result.failure(Exception(err))
            }

            val newSongId = insertRes.getOrThrow()
            Log.i(TAG, "Registered song in Supabase: id=$newSongId, title=${item.title}")
            onProgressUpdate(BulkItemStatus.COMPLETED, "Published successfully!")
            Result.success(newSongId)
        } catch (t: Throwable) {
            val err = t.message ?: "Bulk track upload error"
            onProgressUpdate(BulkItemStatus.FAILED, err)
            Result.failure(t)
        } finally {
            // Clean up temporary local cache files
            tempAudioFile?.delete()
            tempCoverFile?.delete()
            tempLyricsFile?.delete()
        }
    }
}
