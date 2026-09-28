package com.example.data

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import java.io.File

object StorageHelper {
    private const val TAG = "StorageHelper"
    private const val PREFS_NAME = "saf_prefs"
    private const val KEY_SAF_TREE_URI = "saf_tree_uri"

    fun isAndroid11OrAbove(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    fun isAndroid10OrAbove(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    /**
     * Retrieves the MediaStore Uri for a given absolute file path.
     */
    fun getSongUriFromPath(context: Context, path: String): Uri? {
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.Audio.Media._ID)
        val selection = "${MediaStore.Audio.Media.DATA} = ?"
        val selectionArgs = arrayOf(path)
        try {
            context.contentResolver.query(uri, projection, selection, selectionArgs, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID))
                    return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying MediaStore for path $path: ${e.message}")
        }
        return null
    }

    /**
     * Checks if the app has a valid persisted Storage Access Framework tree permission
     * that covers the specified file path.
     */
    fun getDocumentUriForFile(context: Context, absolutePath: String): Uri? {
        val documentId = when {
            absolutePath.startsWith("/storage/emulated/0/") -> {
                "primary:" + absolutePath.substring("/storage/emulated/0/".length)
            }
            absolutePath.startsWith("/sdcard/") -> {
                "primary:" + absolutePath.substring("/sdcard/".length)
            }
            else -> {
                val storagePrefix = "/storage/"
                if (absolutePath.startsWith(storagePrefix)) {
                    val subPath = absolutePath.substring(storagePrefix.length)
                    val firstSlash = subPath.indexOf('/')
                    if (firstSlash != -1) {
                        val volumeId = subPath.substring(0, firstSlash)
                        val relativePath = subPath.substring(firstSlash + 1)
                        "$volumeId:$relativePath"
                    } else {
                        null
                    }
                } else {
                    null
                }
            }
        } ?: return null

        try {
            val persistedPermissions = context.contentResolver.persistedUriPermissions
            for (perm in persistedPermissions) {
                val treeUri = perm.uri
                if (treeUri.authority == "com.android.externalstorage.documents") {
                    val treeDocId = DocumentsContract.getTreeDocumentId(treeUri) ?: continue
                    if (documentId.startsWith(treeDocId)) {
                        return DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking persisted tree permissions: ${e.message}")
        }
        return null
    }

    /**
     * Saves a newly selected SAF directory tree permission.
     */
    fun saveSafTreePermission(context: Context, treeUri: Uri) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_SAF_TREE_URI, treeUri.toString()).apply()
    }

    /**
     * Gets the saved tree URI if valid.
     */
    fun getSavedSafTreeUri(context: Context): Uri? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uriStr = prefs.getString(KEY_SAF_TREE_URI, null) ?: return null
        return try {
            val uri = Uri.parse(uriStr)
            val persisted = context.contentResolver.persistedUriPermissions
            val hasWrite = persisted.any { it.uri == uri && it.isWritePermission }
            if (hasWrite) uri else null
        } catch (e: Exception) {
            null
        }
    }
}

sealed class OperationResult {
    object Success : OperationResult()
    data class Error(val exception: Exception) : OperationResult()
    data class PermissionRequired(val uri: Uri, val isDelete: Boolean) : OperationResult()
}
