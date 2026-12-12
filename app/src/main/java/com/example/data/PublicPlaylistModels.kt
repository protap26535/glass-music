package com.example.data

import androidx.compose.runtime.Immutable
import java.io.Serializable

@Immutable
data class PublicPlaylist(
    val id: String,
    val ownerUid: String,
    val ownerName: String,
    val name: String,
    val description: String? = null,
    val coverUrl: String? = null,
    val isPublic: Boolean = true,
    val songCount: Int = 0,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val songs: List<Song> = emptyList()
) : Serializable

@Immutable
data class PublicPlaylistSong(
    val id: String,
    val playlistId: String,
    val songId: String,
    val position: Int = 0,
    val addedAt: String? = null,
    val song: Song? = null
) : Serializable
