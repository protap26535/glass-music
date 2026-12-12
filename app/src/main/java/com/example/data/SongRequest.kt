package com.example.data

import androidx.compose.runtime.Immutable
import java.io.Serializable

@Immutable
data class SongRequest(
    val id: String = "",
    val songId: String? = null,
    val songName: String = "",
    val artistName: String = "",
    val message: String = "",
    val userId: String? = null,
    val userEmail: String? = null,
    val status: String = "pending", // "pending", "approved", "rejected"
    val createdAt: String = "",
    val coverUrl: String? = null
) : Serializable
