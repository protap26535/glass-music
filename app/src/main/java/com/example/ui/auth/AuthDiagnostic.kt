package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.firebase.FirebaseManager
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import java.security.MessageDigest

/**
 * Diagnostic and execution helper for Google Authentication via Android Credential Manager.
 * Provides detailed telemetry under the 'GoogleAuth' tag for developer errors (Status 10)
 * and signing fingerprint mismatches without exposing secrets or raw credentials.
 */
object AuthDiagnostic {
    const val TAG = "GoogleAuth"

    data class AppSignatureInfo(
        val packageName: String,
        val sha1: String,
        val sha256: String,
        val isPlayServicesAvailable: Boolean,
        val playServicesStatusCode: Int
    )

    fun findActivity(context: Context): Activity? {
        var currentContext = context
        while (currentContext is ContextWrapper) {
            if (currentContext is Activity) return currentContext
            currentContext = currentContext.baseContext
        }
        return null
    }

    /**
     * Resolves the Web OAuth Client ID from generated resources (R.string.default_web_client_id)
     * or falls back to FirebaseManager.WEB_CLIENT_ID.
     */
    fun getWebClientId(context: Context): String {
        return try {
            val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
            if (resId != 0) context.getString(resId) else FirebaseManager.WEB_CLIENT_ID
        } catch (_: Throwable) {
            FirebaseManager.WEB_CLIENT_ID
        }
    }

    /**
     * Extracts SHA-1 and SHA-256 signing fingerprints from the running application package.
     */
    fun getAppSignatureInfo(context: Context): AppSignatureInfo {
        var sha1 = "Unknown"
        var sha256 = "Unknown"
        val packageName = context.packageName

        try {
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val packageInfo = context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                packageInfo.signingInfo?.apkContentsSigners
            } else {
                @Suppress("DEPRECATION")
                val packageInfo = context.packageManager.getPackageInfo(
                    packageName,
                    @Suppress("DEPRECATION")
                    PackageManager.GET_SIGNATURES
                )
                @Suppress("DEPRECATION")
                packageInfo.signatures
            }

            val cert = signatures?.firstOrNull()?.toByteArray()
            if (cert != null) {
                val md1 = MessageDigest.getInstance("SHA-1")
                sha1 = md1.digest(cert).joinToString(":") { String.format("%02X", it) }

                val md256 = MessageDigest.getInstance("SHA-256")
                sha256 = md256.digest(cert).joinToString(":") { String.format("%02X", it) }
            }
        } catch (e: Throwable) {
            sha1 = "Error: ${e.message}"
            sha256 = "Error: ${e.message}"
        }

        val playServicesCode = try {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
        } catch (_: Throwable) {
            -1
        }
        val isPlayServicesAvailable = playServicesCode == ConnectionResult.SUCCESS

        return AppSignatureInfo(
            packageName = packageName,
            sha1 = sha1,
            sha256 = sha256,
            isPlayServicesAvailable = isPlayServicesAvailable,
            playServicesStatusCode = playServicesCode
        )
    }

    /**
     * Logs non-sensitive environment diagnostics to Logcat under the 'GoogleAuth' tag.
     */
    fun logEnvironmentDiagnostics(context: Context) {
        val info = getAppSignatureInfo(context)
        val webClientId = getWebClientId(context)
        val isWebClientConfigured = webClientId.isNotBlank() && webClientId.contains(".apps.googleusercontent.com")

        Log.i(TAG, "==================== [GOOGLE_AUTH_DIAGNOSTICS] ====================")
        Log.i(TAG, "[DIAG] Application Package : ${info.packageName}")
        Log.i(TAG, "[DIAG] Play Services Status: ${if (info.isPlayServicesAvailable) "AVAILABLE (SUCCESS)" else "UNAVAILABLE (Code ${info.playServicesStatusCode})"}")
        Log.i(TAG, "[DIAG] Web Client ID Config: ${if (isWebClientConfigured) "VALID (len=${webClientId.length})" else "MISSING/INVALID"}")
        Log.i(TAG, "[DIAG] Running APK SHA-1   : ${info.sha1}")
        Log.i(TAG, "[DIAG] Running APK SHA-256 : ${info.sha256}")
        Log.i(TAG, "===================================================================")
    }

    /**
     * Executes the CredentialManager 'getCredential' request with comprehensive error logging
     * and Status 10 / DeveloperError detection.
     */
    suspend fun executeGoogleCredentialRequest(
        context: Context,
        credentialManager: CredentialManager,
        onSuccess: (idToken: String, displayName: String?) -> Unit,
        onCancelled: () -> Unit,
        onFallbackNeeded: (reason: String) -> Unit,
        onError: (userMessage: String) -> Unit
    ) {
        val webClientId = getWebClientId(context)
        logEnvironmentDiagnostics(context)

        Log.d(TAG, "[GOOGLE_AUTH] Starting Google authentication")
        Log.d(TAG, "[GOOGLE_AUTH] Authentication provider = Firebase Auth (GoogleAuthProvider)")
        Log.d(TAG, "[GOOGLE_AUTH] OAuth request started with Web Client ID (length=${webClientId.length})")

        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(webClientId)
            .setAutoSelectEnabled(false)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        val activity = findActivity(context)

        Log.d(TAG, "[GOOGLE_AUTH] Invoking CredentialManager.getCredential...")

        try {
            val result = credentialManager.getCredential(
                request = request,
                context = activity ?: context
            )

            Log.d(TAG, "[GOOGLE_AUTH] Account selection result: Credential received")
            Log.d(TAG, "[GOOGLE_AUTH] Credential received (type=${result.credential.type})")
            val credential = result.credential

            if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                try {
                    val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                    val idToken = googleIdTokenCredential.idToken
                    val displayName = googleIdTokenCredential.displayName ?: googleIdTokenCredential.id
                    Log.d(TAG, "[GOOGLE_AUTH] Callback/deep-link received (ID Token length: ${idToken.length})")
                    onSuccess(idToken, displayName)
                } catch (e: GoogleIdTokenParsingException) {
                    Log.e(TAG, "[GOOGLE_AUTH] Authentication failed")
                    Log.e(TAG, "[GOOGLE_AUTH] Error type = GoogleIdTokenParsingException")
                    Log.e(TAG, "[GOOGLE_AUTH] Error message = ${e.message}")
                    onError("Invalid Google credential format received. Please try again.")
                }
            } else {
                Log.w(TAG, "[GOOGLE_AUTH] Account selection result: Unexpected credential type (${credential.type}). Requesting fallback...")
                onFallbackNeeded("Unexpected credential type: ${credential.type}")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.d(TAG, "[GOOGLE_AUTH] Account selection result: Cancelled by user")
            onCancelled()
        } catch (e: NoCredentialException) {
            Log.d(TAG, "[GOOGLE_AUTH] Account selection result: No saved credential in CredentialManager. Launching GoogleSignIn fallback...")
            onFallbackNeeded("No credentials available on device")
        } catch (e: GetCredentialProviderConfigurationException) {
            val sigInfo = getAppSignatureInfo(context)
            Log.e(TAG, "[GOOGLE_AUTH] Authentication failed")
            Log.e(TAG, "[GOOGLE_AUTH] Error type = GetCredentialProviderConfigurationException (Status 10)")
            Log.e(TAG, "[GOOGLE_AUTH] Error message = Provider configuration mismatch. Register SHA-1 (${sigInfo.sha1}) in Firebase Console.")
            onFallbackNeeded("Provider configuration mismatch")
        } catch (e: GetCredentialException) {
            val msg = e.message ?: ""
            val isDeveloperError = msg.contains("10", ignoreCase = true) ||
                    msg.contains("developer", ignoreCase = true) ||
                    e.type.contains("DEVELOPER_ERROR", ignoreCase = true)

            Log.e(TAG, "[GOOGLE_AUTH] Authentication failed")
            Log.e(TAG, "[GOOGLE_AUTH] Error type = GetCredentialException (${e.type})")
            Log.e(TAG, "[GOOGLE_AUTH] Error message = $msg")

            if (isDeveloperError) {
                val sigInfo = getAppSignatureInfo(context)
                Log.e(TAG, "==================== [DEVELOPER_ERROR STATUS 10] ====================")
                Log.e(TAG, "[GOOGLE_AUTH] Status 10 / DEVELOPER_ERROR detected.")
                Log.e(TAG, "[GOOGLE_AUTH] Reason: SHA-1 fingerprint mismatch between APK and Firebase Console.")
                Log.e(TAG, "[GOOGLE_AUTH] Required Action: Add SHA-1 '${sigInfo.sha1}' in Firebase Console -> Project Settings -> Your apps.")
                Log.e(TAG, "====================================================================")
            }
            onFallbackNeeded("CredentialManager exception: ${e.type}")
        } catch (e: Throwable) {
            Log.e(TAG, "[GOOGLE_AUTH] Authentication failed")
            Log.e(TAG, "[GOOGLE_AUTH] Error type = ${e.javaClass.simpleName}")
            Log.e(TAG, "[GOOGLE_AUTH] Error message = ${e.message}")
            onFallbackNeeded("Unexpected error: ${e.message}")
        }
    }
}
