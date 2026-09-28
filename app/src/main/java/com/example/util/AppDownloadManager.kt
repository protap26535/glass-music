package com.example.util

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.core.content.ContextCompat
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Utility for downloading audio and media files using Android's system DownloadManager API.
 * Automatically handles destination mapping to the device's public Music directory,
 * file name sanitization, duplicate prevention, and completion/error callbacks.
 */
object AppDownloadManager {
    private const val TAG = "AppDownloadManager"

    // Map to hold pending completion listeners keyed by Download ID
    private val pendingCallbacks = ConcurrentHashMap<Long, (Boolean, String, Uri?) -> Unit>()

    private var isReceiverRegistered = false

    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (context == null || intent == null) return
            val action = intent.action
            if (DownloadManager.ACTION_DOWNLOAD_COMPLETE == action) {
                val downloadId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                if (downloadId != -1L) {
                    handleDownloadCompleted(context, downloadId)
                }
            }
        }
    }

    /**
     * Ensures the broadcast receiver for download completion is registered.
     */
    private fun ensureReceiverRegistered(context: Context) {
        if (!isReceiverRegistered) {
            synchronized(this) {
                if (!isReceiverRegistered) {
                    val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        context.applicationContext.registerReceiver(
                            downloadReceiver,
                            filter,
                            Context.RECEIVER_EXPORTED
                        )
                    } else {
                        context.applicationContext.registerReceiver(downloadReceiver, filter)
                    }
                    isReceiverRegistered = true
                }
            }
        }
    }

    /**
     * Sanitizes a string to make it safe for file system use across Android versions.
     */
    fun sanitizeFileName(rawName: String, fallbackExtension: String = "mp3"): String {
        // Strip illegal path / file system characters
        var cleaned = rawName.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
        if (cleaned.isBlank()) {
            cleaned = "download_${System.currentTimeMillis()}"
        }
        // Ensure proper extension
        val ext = cleaned.substringAfterLast('.', "")
        val hasValidExt = ext.lowercase() in listOf("mp3", "m4a", "flac", "wav", "aac", "ogg")
        return if (hasValidExt) cleaned else "$cleaned.$fallbackExtension"
    }

    /**
     * Enqueues a file download with the Android system DownloadManager to the public Music directory.
     *
     * @param context Application context
     * @param url The online audio / file URL to download
     * @param title Title displayed in notifications and used for file naming
     * @param artist Optional artist descriptor
     * @param onResult Callback invoked when the download completes or fails (success, message, localUri)
     * @return Download ID assigned by Android DownloadManager, or -1 if enqueue failed
     */
    fun downloadFile(
        context: Context,
        url: String,
        title: String,
        artist: String = "",
        customFileName: String? = null,
        onResult: ((Boolean, String, Uri?) -> Unit)? = null
    ): Long {
        try {
            ensureReceiverRegistered(context)

            val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            if (downloadManager == null) {
                onResult?.invoke(false, "DownloadManager service unavailable on this device", null)
                return -1L
            }

            val rawUri = Uri.parse(url.trim())
            val rawExt = url.substringBefore("?").substringAfterLast('.', "mp3").lowercase()
            val validExt = if (listOf("mp3", "m4a", "flac", "wav", "aac", "ogg").contains(rawExt)) rawExt else "mp3"

            val fileName = customFileName?.let { sanitizeFileName(it, validExt) } ?: run {
                val displayName = if (artist.isNotBlank() && !title.contains(artist, ignoreCase = true)) {
                    "$title - $artist"
                } else {
                    title
                }
                sanitizeFileName(displayName, validExt)
            }

            val request = DownloadManager.Request(rawUri).apply {
                setTitle(title)
                setDescription(if (artist.isNotBlank()) artist else "Downloading song...")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(true)
                // Save directly to the device's public Music folder
                setDestinationInExternalPublicDir(Environment.DIRECTORY_MUSIC, fileName)
            }

            val downloadId = downloadManager.enqueue(request)
            if (downloadId != -1L && onResult != null) {
                pendingCallbacks[downloadId] = onResult
            }
            Log.d(TAG, "Download enqueued successfully with ID: $downloadId for $fileName")
            return downloadId
        } catch (e: Exception) {
            Log.e(TAG, "Failed to enqueue download: ${e.message}", e)
            onResult?.invoke(false, "Download failed: ${e.message ?: "Unknown error"}", null)
            return -1L
        }
    }

    /**
     * Queries the DownloadManager for the status of a completed download and notifies the listener.
     */
    private fun handleDownloadCompleted(context: Context, downloadId: Long) {
        val callback = pendingCallbacks.remove(downloadId)
        val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return

        val query = DownloadManager.Query().setFilterById(downloadId)
        var cursor: Cursor? = null
        try {
            cursor = downloadManager.query(query)
            if (cursor != null && cursor.moveToFirst()) {
                val statusCol = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                val reasonCol = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)
                val uriCol = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)

                val status = if (statusCol != -1) cursor.getInt(statusCol) else -1
                val reason = if (reasonCol != -1) cursor.getInt(reasonCol) else 0
                val localUriStr = if (uriCol != -1) cursor.getString(uriCol) else null
                val localUri = localUriStr?.let { Uri.parse(it) }

                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        Log.i(TAG, "Download #$downloadId completed successfully: $localUri")
                        callback?.invoke(true, "Downloaded successfully", localUri)
                    }
                    DownloadManager.STATUS_FAILED -> {
                        val errorMessage = getErrorMessage(reason)
                        Log.e(TAG, "Download #$downloadId failed with reason code: $reason ($errorMessage)")
                        callback?.invoke(false, "Download failed: $errorMessage", null)
                    }
                    else -> {
                        Log.d(TAG, "Download #$downloadId in status: $status")
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying download status for #$downloadId: ${e.message}", e)
            callback?.invoke(false, "Error verifying download status: ${e.message}", null)
        } finally {
            cursor?.close()
        }
    }

    private fun getErrorMessage(reason: Int): String {
        return when (reason) {
            DownloadManager.ERROR_CANNOT_RESUME -> "Cannot resume download"
            DownloadManager.ERROR_DEVICE_NOT_FOUND -> "External storage device not found"
            DownloadManager.ERROR_FILE_ALREADY_EXISTS -> "File already exists"
            DownloadManager.ERROR_FILE_ERROR -> "Storage file error"
            DownloadManager.ERROR_HTTP_DATA_ERROR -> "HTTP data transfer error"
            DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Insufficient storage space"
            DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "Too many HTTP redirects"
            DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> "Unhandled HTTP response code"
            DownloadManager.ERROR_UNKNOWN -> "Unknown download error"
            else -> "Error code: $reason"
        }
    }
}
