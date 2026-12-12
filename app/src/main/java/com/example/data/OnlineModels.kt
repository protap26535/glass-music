package com.example.data

import androidx.compose.runtime.Immutable
import java.io.Serializable

@Immutable
data class OnlineArtist(
    val id: String,
    val name: String,
    val imageUrl: String? = null,
    val bio: String? = null,
    val isFeatured: Boolean = true,
    val displayOrder: Int = 0,
    val createdAt: String? = null,
    val updatedAt: String? = null
) : Serializable

@Immutable
data class OnlineAlbum(
    val id: String,
    val title: String,
    val artistId: String? = null,
    val artistName: String? = null,
    val coverUrl: String? = null,
    val releaseDate: String? = null
) : Serializable

@Immutable
data class SupabaseConnectionStatus(
    val isConnected: Boolean,
    val projectUrl: String,
    val message: String
)

enum class UploadStep {
    IDLE,
    VALIDATING,
    UPLOADING_AUDIO,
    UPLOADING_COVER,
    UPLOADING_LYRICS,
    SAVING_DATABASE,
    SUCCESS,
    ERROR
}

@Immutable
data class AdminUploadState(
    val status: UploadStep = UploadStep.IDLE,
    val isUploading: Boolean = false,
    val progress: Float = 0f,
    val currentStep: String = "",
    val error: String? = null,
    val successMessage: String? = null,
    val uploadedSong: Song? = null
)
