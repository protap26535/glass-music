package com.example.data

import java.io.Serializable

data class SongRequest(
    val id: String = "",
    val songName: String = "",
    val artistName: String = "",
    val message: String = "",
    val userId: String? = null,
    val userEmail: String? = null,
    val status: String = "pending", // "pending", "approved", "rejected"
    val createdAt: String = ""
) : Serializable
