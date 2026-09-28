package com.example.util

import android.content.Context
import android.net.Uri

/**
 * Convenience alias for [AppDownloadManager].
 */
typealias DownloadManagerUtil = AppDownloadManager

/**
 * File Downloader interface & helper for downloading online assets and audio files.
 */
object FileDownloader {
    fun download(
        context: Context,
        url: String,
        title: String,
        artist: String = "",
        onResult: ((Boolean, String, Uri?) -> Unit)? = null
    ): Long {
        return AppDownloadManager.downloadFile(
            context = context,
            url = url,
            title = title,
            artist = artist,
            onResult = onResult
        )
    }

    fun sanitize(fileName: String, extension: String = "mp3"): String {
        return AppDownloadManager.sanitizeFileName(fileName, extension)
    }
}
