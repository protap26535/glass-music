package com.example.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.InputStream
import java.text.Normalizer
import java.util.Locale

data class ExtractedAudioMetadata(
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val durationMs: Long,
    val embeddedPicture: ByteArray? = null,
    val fileName: String,
    val sizeBytes: Long
)

data class StreamOpenResult(
    val stream: InputStream? = null,
    val method: String = "unknown",
    val error: Throwable? = null
)

object AdminMediaHelper {
    private const val TAG = "AdminMediaHelper"
    private const val UPLOAD_LOG_TAG = "GlassMusicUpload"

    fun logDiagnostic(eventTag: String, message: String) {
        Log.d(UPLOAD_LOG_TAG, "[$eventTag] $message")
    }

    fun getFileName(context: Context, uri: Uri): String {
        var result: String? = null
        if (uri.scheme == "content") {
            try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx != -1) {
                            result = cursor.getString(idx)
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Error resolving display name for uri: ${t.message}")
            }
        }
        if (result == null) {
            result = uri.lastPathSegment ?: uri.path
            val cut = result?.lastIndexOf('/') ?: -1
            if (cut != -1) {
                result = result?.substring(cut + 1)
            }
        }
        return result ?: "audio_track.mp3"
    }

    fun getFileSize(context: Context, uri: Uri): Long {
        val scheme = uri.scheme?.lowercase()
        try {
            if (scheme == "content") {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (idx != -1 && !cursor.isNull(idx)) {
                            val size = cursor.getLong(idx)
                            if (size > 0L) return size
                        }
                    }
                }
            } else if (scheme == "file") {
                val f = File(uri.path ?: "")
                if (f.exists()) return f.length()
            } else if (scheme.isNullOrEmpty()) {
                val f = File(uri.toString())
                if (f.exists()) return f.length()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Error resolving file size from cursor/file: ${t.message}")
        }

        // Secondary fallback for content URIs or document providers where query doesn't return SIZE
        try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                val len = afd.length
                if (len > 0L) return len
            }
        } catch (_: Throwable) {}

        try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val len = pfd.statSize
                if (len > 0L) return len
            }
        } catch (_: Throwable) {}

        return 0L
    }

    fun getMimeType(context: Context, uri: Uri): String? {
        return try {
            if (uri.scheme == "content") {
                context.contentResolver.getType(uri)
            } else {
                null
            }
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * Safely opens an input stream for any Android URI, with full support for:
     * - content:// (Storage Access Framework, MediaStore, DocumentsProvider)
     * - file://
     * - Raw filesystem paths
     *
     * Never converts a content:// URI into a fake local filesystem path.
     */
    fun openStreamWithDetails(context: Context, uri: Uri): StreamOpenResult {
        val scheme = uri.scheme?.lowercase()
        return when (scheme) {
            "content" -> {
                // Method 1: ContentResolver openInputStream
                try {
                    val stream = context.contentResolver.openInputStream(uri)
                    if (stream != null) {
                        return StreamOpenResult(
                            stream = stream,
                            method = "ContentResolver.openInputStream"
                        )
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "ContentResolver.openInputStream failed for $uri: ${t.message}")
                }

                // Method 2: Open FileDescriptor directly
                try {
                    val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                    if (pfd != null) {
                        return StreamOpenResult(
                            stream = FileInputStream(pfd.fileDescriptor),
                            method = "ContentResolver.openFileDescriptor"
                        )
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "ContentResolver.openFileDescriptor failed for $uri: ${t.message}")
                }

                // Method 3: Open AssetFileDescriptor
                try {
                    val afd = context.contentResolver.openAssetFileDescriptor(uri, "r")
                    if (afd != null) {
                        return StreamOpenResult(
                            stream = afd.createInputStream(),
                            method = "ContentResolver.openAssetFileDescriptor"
                        )
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "ContentResolver.openAssetFileDescriptor failed for $uri: ${t.message}")
                }

                StreamOpenResult(
                    stream = null,
                    method = "ContentResolver",
                    error = Exception("Unable to open content URI via stream or file descriptor: $uri")
                )
            }
            "file" -> {
                val filePath = uri.path ?: uri.schemeSpecificPart
                val file = File(filePath)
                if (file.exists() && file.canRead()) {
                    try {
                        StreamOpenResult(stream = FileInputStream(file), method = "FileInputStream")
                    } catch (t: Throwable) {
                        StreamOpenResult(stream = null, method = "FileInputStream", error = t)
                    }
                } else {
                    try {
                        val stream = context.contentResolver.openInputStream(uri)
                        if (stream != null) {
                            StreamOpenResult(stream = stream, method = "ContentResolver.openInputStream(file)")
                        } else {
                            StreamOpenResult(stream = null, method = "file", error = FileNotFoundException("File does not exist or cannot be read: $filePath"))
                        }
                    } catch (t: Throwable) {
                        StreamOpenResult(stream = null, method = "file", error = t)
                    }
                }
            }
            null, "" -> {
                val rawPath = uri.toString()
                val file = File(rawPath)
                if (file.exists() && file.canRead()) {
                    try {
                        StreamOpenResult(stream = FileInputStream(file), method = "FileInputStream(raw)")
                    } catch (t: Throwable) {
                        StreamOpenResult(stream = null, method = "rawPath", error = t)
                    }
                } else {
                    StreamOpenResult(stream = null, method = "rawPath", error = FileNotFoundException("Raw file does not exist or cannot be read: $rawPath"))
                }
            }
            else -> {
                try {
                    val stream = context.contentResolver.openInputStream(uri)
                    if (stream != null) {
                        StreamOpenResult(stream = stream, method = "ContentResolver.openInputStream($scheme)")
                    } else {
                        StreamOpenResult(stream = null, method = scheme, error = Exception("Cannot open stream for URI scheme: $scheme"))
                    }
                } catch (t: Throwable) {
                    StreamOpenResult(stream = null, method = scheme, error = t)
                }
            }
        }
    }

    fun openStreamSafely(context: Context, uri: Uri): InputStream? {
        return openStreamWithDetails(context, uri).stream
    }

    fun verifyUriReadable(context: Context, uri: Uri): Boolean {
        return try {
            val result = openStreamWithDetails(context, uri)
            val s = result.stream
            if (s != null) {
                s.close()
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Streams the URI content into a temporary cache file using 32KB buffers.
     * Prevents OutOfMemoryError and ensures a valid file descriptor is available for upload.
     * Logs structured [FILE READ] diagnostic telemetry.
     */
    fun copyUriToTempFileWithResult(
        context: Context,
        uri: Uri,
        prefix: String = "upload",
        ext: String = "tmp"
    ): Result<File> {
        val streamResult = openStreamWithDetails(context, uri)
        val stream = streamResult.stream
        if (stream == null) {
            val errMsg = streamResult.error?.message ?: "Failed to open stream for URI: $uri"
            Log.e("FileRead", "[FILE READ]\nread method: ${streamResult.method}\nread success/failure: failure\nactual byte size: 0\nerror: $errMsg")
            return Result.failure(streamResult.error ?: Exception(errMsg))
        }

        var tempFile: File? = null
        return try {
            tempFile = File(context.cacheDir, "${prefix}_${System.currentTimeMillis()}.$ext")
            var bytesWritten = 0L
            stream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(32768)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        bytesWritten += read
                    }
                    output.flush()
                }
            }

            if (tempFile.length() == 0L || bytesWritten == 0L) {
                tempFile.delete()
                val errMsg = "Selected file read yielded 0 bytes"
                Log.e("FileRead", "[FILE READ]\nread method: ${streamResult.method}\nread success/failure: failure\nactual byte size: 0\nerror: $errMsg")
                return Result.failure(Exception(errMsg))
            }

            Log.d("FileRead", "[FILE READ]\nread method: ${streamResult.method}\nread success/failure: success\nactual byte size: ${tempFile.length()}")
            Result.success(tempFile)
        } catch (t: Throwable) {
            Log.e("FileRead", "[FILE READ]\nread method: ${streamResult.method}\nread success/failure: failure\nactual byte size: 0\nerror: ${t.message}", t)
            tempFile?.delete()
            Result.failure(t)
        }
    }

    fun copyUriToTempFile(context: Context, uri: Uri, prefix: String = "upload", ext: String = "tmp"): File? {
        return copyUriToTempFileWithResult(context, uri, prefix, ext).getOrNull()
    }

    /**
     * Safe bounded reading for small text or image files (limits memory consumption to 5MB max).
     */
    fun readBytesFromUri(context: Context, uri: Uri, maxBytes: Int = 5 * 1024 * 1024): ByteArray? {
        return try {
            openStreamSafely(context, uri)?.use { inputStream: InputStream ->
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var read: Int
                var total = 0
                while (inputStream.read(chunk).also { read = it } != -1) {
                    total += read
                    if (total > maxBytes) {
                        Log.w(TAG, "File exceeds max allowed bytes ($maxBytes)")
                        return null
                    }
                    buffer.write(chunk, 0, read)
                }
                buffer.toByteArray()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to read bytes from uri safely: ${t.message}", t)
            null
        }
    }

    fun extractAudioMetadata(context: Context, uri: Uri): ExtractedAudioMetadata {
        val fileName = getFileName(context, uri)
        val sizeBytes = getFileSize(context, uri)
        val retriever = MediaMetadataRetriever()
        var pfd: android.os.ParcelFileDescriptor? = null

        var title = ""
        var artist = ""
        var album = ""
        var genre = "Acoustic"
        var durationMs = 0L
        var embeddedPic: ByteArray? = null

        try {
            // First attempt: use ParcelFileDescriptor for native safety across Android versions
            var dataSourceSet = false
            try {
                pfd = context.contentResolver.openFileDescriptor(uri, "r")
                if (pfd != null) {
                    retriever.setDataSource(pfd.fileDescriptor)
                    dataSourceSet = true
                }
            } catch (t: Throwable) {
                Log.w(TAG, "openFileDescriptor setDataSource failed, falling back: ${t.message}")
            }

            if (!dataSourceSet) {
                try {
                    retriever.setDataSource(context, uri)
                } catch (t: Throwable) {
                    Log.w(TAG, "setDataSource(context, uri) failed: ${t.message}")
                }
            }

            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: ""
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: ""
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: ""
            val g = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
            if (!g.isNullOrBlank()) {
                genre = g
            }
            val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            durationMs = durStr?.toLongOrNull() ?: 0L
            try {
                embeddedPic = retriever.embeddedPicture
            } catch (t: Throwable) {
                Log.w(TAG, "Could not extract embedded picture: ${t.message}")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "MediaMetadataRetriever failed: ${t.message}")
        } finally {
            try { retriever.release() } catch (_: Throwable) {}
            try { pfd?.close() } catch (_: Throwable) {}
        }

        // Fallback title from file name if empty
        if (title.isBlank()) {
            title = fileName.substringBeforeLast(".")
                .replace("_", " ")
                .replace("-", " ")
                .trim()
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
        }
        if (artist.isBlank()) {
            artist = "Unknown Artist"
        }
        if (album.isBlank()) {
            album = "Single"
        }

        return ExtractedAudioMetadata(
            title = title,
            artist = artist,
            album = album,
            genre = genre,
            durationMs = durationMs,
            embeddedPicture = embeddedPic,
            fileName = fileName,
            sizeBytes = sizeBytes
        )
    }

    fun isMp3File(fileName: String, mimeType: String?): Boolean {
        val lowerName = fileName.lowercase()
        if (lowerName.endsWith(".mp3") || lowerName.endsWith(".m4a") || lowerName.endsWith(".flac") || lowerName.endsWith(".wav") || lowerName.endsWith(".ogg") || lowerName.endsWith(".aac")) {
            return true
        }
        if (mimeType != null) {
            val lowerMime = mimeType.lowercase()
            return lowerMime.startsWith("audio/") || lowerMime.contains("mpeg") || lowerMime.contains("mp3") || lowerMime.contains("aac") || lowerMime.contains("flac") || lowerMime.contains("wav")
        }
        return false
    }

    fun isImageFile(fileName: String, mimeType: String?): Boolean {
        val lowerName = fileName.lowercase()
        if (lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") || lowerName.endsWith(".png") || lowerName.endsWith(".webp") || lowerName.endsWith(".gif")) {
            return true
        }
        if (mimeType != null) {
            return mimeType.lowercase().startsWith("image/")
        }
        return false
    }

    fun isLrcFile(fileName: String, mimeType: String?): Boolean {
        val lowerName = fileName.lowercase()
        if (lowerName.endsWith(".lrc") || lowerName.endsWith(".txt")) {
            return true
        }
        if (mimeType != null) {
            val lowerMime = mimeType.lowercase()
            return lowerMime.startsWith("text/") || lowerMime.contains("lrc")
        }
        return false
    }

    fun previewLyricsSnippet(context: Context, uri: Uri, maxLines: Int = 3): String? {
        return try {
            openStreamSafely(context, uri)?.bufferedReader()?.useLines { lines ->
                lines.take(maxLines).joinToString("\n")
            }
        } catch (t: Throwable) {
            null
        }
    }

    fun sanitizeStorageFileName(originalName: String, fallbackExt: String = "bin"): String {
        val base = originalName.substringBeforeLast(".")
        val ext = originalName.substringAfterLast(".", fallbackExt)
        val normalized = Normalizer.normalize(base, Normalizer.Form.NFD)
            .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
            .replace("[^a-zA-Z0-9_\\-]".toRegex(), "_")
            .replace("_+".toRegex(), "_")
            .take(40)
            .trim('_')

        val timestamp = System.currentTimeMillis()
        val randomSuffix = (1000..9999).random()
        val cleanBase = if (normalized.isNotBlank()) normalized else "file"
        return "${cleanBase}_${timestamp}_$randomSuffix.$ext"
    }

    fun savePictureBytesToTempFile(context: Context, bytes: ByteArray, baseName: String = "cover"): Uri? {
        return try {
            val cleanBase = sanitizeStorageFileName(baseName, "jpg").substringBeforeLast(".")
            val file = File(context.cacheDir, "${cleanBase}_${System.currentTimeMillis()}.jpg")
            file.writeBytes(bytes)
            Uri.fromFile(file)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to save picture bytes to temp cache: ${t.message}", t)
            null
        }
    }
}
