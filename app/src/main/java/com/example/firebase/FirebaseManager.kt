package com.example.firebase

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.data.Song
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

enum class UserRole {
    ADMIN,
    NORMAL_USER
}

data class AppUser(
    val uid: String,
    val email: String?,
    val displayName: String?,
    val photoUrl: String?,
    val isEmailVerified: Boolean,
    val providerId: String,
    val creationTimestamp: Long,
    val role: UserRole = UserRole.NORMAL_USER,
    val hasAdminClaim: Boolean = false
) {
    val isAdmin: Boolean get() = role == UserRole.ADMIN
}

object FirebaseManager {
    private const val TAG = "FirebaseManager"
    const val WEB_CLIENT_ID = "133799431921-okqrraoqpiqrpe5u6i1j9lkjh1kpiev5.apps.googleusercontent.com"
    const val ADMIN_EMAIL = "protapbarmon865@gmail.com"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var isInitialized = false
    private var auth: FirebaseAuth? = null

    private val _currentUser = MutableStateFlow<AppUser?>(null)
    val currentUser: StateFlow<AppUser?> = _currentUser.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    fun init(context: Context) {
        if (isInitialized) return

        try {
            // Check if Firebase is already initialized by Google Services plugin or needs fallback
            if (FirebaseApp.getApps(context).isEmpty()) {
                try {
                    val fallbackOptions = FirebaseOptions.Builder()
                        .setApplicationId("1:133799431921:android:ad2c58f3f2582d4291e350")
                        .setApiKey("AIzaSyC4Ej4c27oxqgoWUEgor5gi9ZbZO0DkXzI")
                        .setProjectId("glass-music-online-55a68")
                        .setGcmSenderId("133799431921")
                        .setStorageBucket("glass-music-online-55a68.firebasestorage.app")
                        .build()
                    FirebaseApp.initializeApp(context, fallbackOptions)
                    Log.i(TAG, "Initialized FirebaseApp via programmatic fallback options")
                } catch (e: Throwable) {
                    Log.w(TAG, "Programmatic FirebaseApp fallback skipped: ${e.message}")
                }
            } else {
                Log.i(TAG, "FirebaseApp initialized via google-services configuration")
            }

            try {
                val fbAuth = FirebaseAuth.getInstance()
                auth = fbAuth
                // Immediately publish persistent authenticated session if available
                fbAuth.currentUser?.let { user ->
                    refreshUserWithClaims(user)
                    Log.i(TAG, "Restored persistent Firebase auth session: ${user.email ?: user.uid}")
                }
                fbAuth.addAuthStateListener { updatedAuth ->
                    val user = updatedAuth.currentUser
                    refreshUserWithClaims(user)
                }
                fbAuth.addIdTokenListener(FirebaseAuth.IdTokenListener { tokenAuth ->
                    val user = tokenAuth.currentUser
                    if (user != null) {
                        refreshUserWithClaims(user)
                    }
                })
            } catch (e: Throwable) {
                Log.w(TAG, "FirebaseAuth initialization error: ${e.message}")
            }

            // Setup App Check safely
            try {
                val appCheck = FirebaseAppCheck.getInstance()
                if (BuildConfig.DEBUG) {
                    appCheck.installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
                    Log.i(TAG, "Installed DebugAppCheckProviderFactory")
                } else {
                    appCheck.installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
                }
            } catch (e: Throwable) {
                Log.w(TAG, "App Check initialization skipped: ${e.message}")
            }

            // Configure FCM: disable auto-init and do not auto-subscribe at launch to prevent hard failures in test/emulator environments
            try {
                FirebaseMessaging.getInstance().isAutoInitEnabled = false
            } catch (e: Throwable) {
                Log.w(TAG, "FCM auto-init setup skipped: ${e.message}")
            }

            isInitialized = true
            logEvent("app_open")
            Log.i(TAG, "FirebaseManager successfully initialized")
        } catch (e: Throwable) {
            Log.e(TAG, "Firebase initialization error: ${e.message}", e)
        }
    }

    private fun FirebaseUser.toInitialAppUser(): AppUser {
        val isFixedAdmin = email?.equals(ADMIN_EMAIL, ignoreCase = true) == true
        return AppUser(
            uid = uid,
            email = email,
            displayName = displayName ?: email?.substringBefore("@") ?: "Remix Listener",
            photoUrl = photoUrl?.toString(),
            isEmailVerified = isEmailVerified,
            providerId = providerData.firstOrNull()?.providerId ?: "password",
            creationTimestamp = metadata?.creationTimestamp ?: System.currentTimeMillis(),
            role = if (isFixedAdmin) UserRole.ADMIN else UserRole.NORMAL_USER,
            hasAdminClaim = false
        )
    }

    private fun refreshUserWithClaims(fbUser: FirebaseUser?) {
        if (fbUser == null) {
            _currentUser.value = null
            return
        }
        val isFixedAdmin = fbUser.email?.equals(ADMIN_EMAIL, ignoreCase = true) == true
        val initialUser = fbUser.toInitialAppUser()
        _currentUser.value = initialUser

        // Inspect ID token claims asynchronously to verify custom claim admin: true
        scope.launch {
            try {
                val tokenResult = fbUser.getIdToken(false).await()
                var hasAdminClaim = (tokenResult.claims["admin"] as? Boolean) == true
                if (isFixedAdmin && !hasAdminClaim) {
                    try {
                        val refreshed = fbUser.getIdToken(true).await()
                        hasAdminClaim = (refreshed.claims["admin"] as? Boolean) == true
                    } catch (_: Throwable) {}
                }

                val finalRole = if (isFixedAdmin) UserRole.ADMIN else UserRole.NORMAL_USER
                val resolvedUser = AppUser(
                    uid = fbUser.uid,
                    email = fbUser.email,
                    displayName = fbUser.displayName ?: fbUser.email?.substringBefore("@") ?: "Remix Listener",
                    photoUrl = fbUser.photoUrl?.toString(),
                    isEmailVerified = fbUser.isEmailVerified,
                    providerId = fbUser.providerData.firstOrNull()?.providerId ?: "password",
                    creationTimestamp = fbUser.metadata?.creationTimestamp ?: System.currentTimeMillis(),
                    role = finalRole,
                    hasAdminClaim = hasAdminClaim
                )
                _currentUser.value = resolvedUser
                Log.i(TAG, "Auth state updated: user=${fbUser.email}, role=$finalRole, hasAdminClaim=$hasAdminClaim")
            } catch (e: Throwable) {
                Log.w(TAG, "Error resolving user claims: ${e.message}")
            }
        }
    }

    fun isAdmin(): Boolean {
        val user = _currentUser.value ?: return false
        return user.isAdmin && user.email.equals(ADMIN_EMAIL, ignoreCase = true)
    }

    suspend fun verifyAdminAuthorization(): Result<String> {
        val fbUser = auth?.currentUser
            ?: return Result.failure(SecurityException("Admin access required: No active authenticated session."))
        val email = fbUser.email
        if (email == null || !email.equals(ADMIN_EMAIL, ignoreCase = true)) {
            return Result.failure(SecurityException("Admin access required: User '$email' is not authorized as administrator."))
        }
        return try {
            val tokenResult = fbUser.getIdToken(false).await()
            val token = tokenResult.token
                ?: return Result.failure(SecurityException("Admin access required: Failed to retrieve Firebase ID token."))
            val hasAdminClaim = (tokenResult.claims["admin"] as? Boolean) == true
            Log.i(TAG, "Admin credentials verified for $email (hasAdminClaim=$hasAdminClaim)")
            Result.success(token)
        } catch (e: Throwable) {
            recordException(e)
            Result.failure(SecurityException("Admin authorization verification failed: ${e.message}", e))
        }
    }

    fun clearAuthError() {
        _authError.value = null
    }

    // --- Authentication Actions ---

    suspend fun signUpWithEmail(email: String, pass: String, displayName: String): Result<AppUser> {
        return try {
            val authInstance = auth ?: throw IllegalStateException("Firebase Auth not initialized")
            val cleanEmail = email.trim()
            val cleanPass = pass.trim()
            if (cleanEmail.isEmpty() || !cleanEmail.contains("@")) {
                throw IllegalArgumentException("Please enter a valid email address.")
            }
            if (cleanPass.length < 6) {
                throw IllegalArgumentException("Password must be at least 6 characters.")
            }

            val result = authInstance.createUserWithEmailAndPassword(cleanEmail, cleanPass).await()
            val user = result.user ?: throw IllegalStateException("Failed to create user account.")

            if (displayName.isNotBlank()) {
                user.updateProfile(
                    UserProfileChangeRequest.Builder()
                        .setDisplayName(displayName.trim())
                        .build()
                ).await()
            }

            // Send verification email
            try {
                user.sendEmailVerification()
            } catch (_: Throwable) {}

            val appUser = user.toInitialAppUser()
            _currentUser.value = appUser
            refreshUserWithClaims(user)
            logEvent("sign_up", mapOf("method" to "email"))
            Result.success(appUser)
        } catch (e: Throwable) {
            val userFriendlyMsg = parseAuthException(e)
            _authError.value = userFriendlyMsg
            recordException(e)
            Result.failure(Exception(userFriendlyMsg))
        }
    }

    suspend fun signInWithEmail(email: String, pass: String): Result<AppUser> {
        return try {
            val authInstance = auth ?: throw IllegalStateException("Firebase Auth not initialized")
            val cleanEmail = email.trim()
            val cleanPass = pass.trim()
            if (cleanEmail.isEmpty()) {
                throw IllegalArgumentException("Please enter your email.")
            }
            if (cleanPass.isEmpty()) {
                throw IllegalArgumentException("Please enter your password.")
            }

            val result = authInstance.signInWithEmailAndPassword(cleanEmail, cleanPass).await()
            val user = result.user ?: throw IllegalStateException("Failed to sign in.")
            val appUser = user.toInitialAppUser()
            _currentUser.value = appUser
            refreshUserWithClaims(user)
            logEvent("login", mapOf("method" to "email"))
            Result.success(appUser)
        } catch (e: Throwable) {
            val userFriendlyMsg = parseAuthException(e)
            _authError.value = userFriendlyMsg
            recordException(e)
            Result.failure(Exception(userFriendlyMsg))
        }
    }

    suspend fun signInWithCredential(credential: com.google.firebase.auth.AuthCredential): Result<AppUser> {
        return try {
            val authInstance = auth ?: throw IllegalStateException("Firebase Auth not initialized")
            Log.d("GoogleAuth", "[GOOGLE_AUTH] Session creation started")
            val result = authInstance.signInWithCredential(credential).await()
            val user = result.user ?: throw IllegalStateException("Google Sign-In failed - no Firebase user returned.")
            val appUser = user.toInitialAppUser()
            _currentUser.value = appUser
            refreshUserWithClaims(user)
            logEvent("login", mapOf("method" to "google"))
            Log.d("GoogleAuth", "[GOOGLE_AUTH] Authentication success")
            Log.d("GoogleAuth", "[GOOGLE_AUTH] Session active (uidAvailable=${user.uid.isNotBlank()})")
            Result.success(appUser)
        } catch (e: Throwable) {
            val userFriendlyMsg = parseAuthException(e)
            Log.e("GoogleAuth", "[GOOGLE_AUTH] Authentication failed")
            Log.e("GoogleAuth", "[GOOGLE_AUTH] Error type = ${e.javaClass.simpleName}")
            Log.e("GoogleAuth", "[GOOGLE_AUTH] Error message = $userFriendlyMsg")
            _authError.value = userFriendlyMsg
            recordException(e)
            Result.failure(Exception(userFriendlyMsg))
        }
    }

    suspend fun signInWithGoogleIdToken(idToken: String): Result<AppUser> {
        return try {
            Log.d("GoogleAuth", "[GOOGLE_AUTH] Creating GoogleAuthProvider credential from ID token")
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            signInWithCredential(credential)
        } catch (e: Throwable) {
            val userFriendlyMsg = parseAuthException(e)
            Log.e("GoogleAuth", "[GOOGLE_AUTH] Authentication failed")
            Log.e("GoogleAuth", "[GOOGLE_AUTH] Error type = ${e.javaClass.simpleName}")
            Log.e("GoogleAuth", "[GOOGLE_AUTH] Error message = $userFriendlyMsg")
            _authError.value = userFriendlyMsg
            recordException(e)
            Result.failure(Exception(userFriendlyMsg))
        }
    }

    suspend fun sendPasswordReset(email: String): Result<Unit> {
        return try {
            val authInstance = auth ?: throw IllegalStateException("Firebase Auth not initialized")
            val cleanEmail = email.trim()
            if (cleanEmail.isEmpty() || !cleanEmail.contains("@")) {
                throw IllegalArgumentException("Please enter a valid email address.")
            }
            authInstance.sendPasswordResetEmail(cleanEmail).await()
            Result.success(Unit)
        } catch (e: Throwable) {
            val userFriendlyMsg = parseAuthException(e)
            _authError.value = userFriendlyMsg
            Result.failure(Exception(userFriendlyMsg))
        }
    }

    suspend fun sendEmailVerification(): Result<Unit> {
        return try {
            val user = auth?.currentUser ?: throw IllegalStateException("No authenticated user.")
            user.sendEmailVerification().await()
            Result.success(Unit)
        } catch (e: Throwable) {
            Result.failure(Exception(parseAuthException(e)))
        }
    }

    suspend fun updateDisplayName(name: String): Result<Unit> {
        return try {
            val user = auth?.currentUser ?: throw IllegalStateException("No authenticated user.")
            user.updateProfile(
                UserProfileChangeRequest.Builder()
                    .setDisplayName(name.trim())
                    .build()
            ).await()
            _currentUser.value = user.toInitialAppUser()
            refreshUserWithClaims(user)
            Result.success(Unit)
        } catch (e: Throwable) {
            Result.failure(Exception(parseAuthException(e)))
        }
    }

    suspend fun updatePassword(newPass: String): Result<Unit> {
        return try {
            val user = auth?.currentUser ?: throw IllegalStateException("No authenticated user.")
            if (newPass.length < 6) {
                throw IllegalArgumentException("Password must be at least 6 characters.")
            }
            user.updatePassword(newPass).await()
            Result.success(Unit)
        } catch (e: Throwable) {
            Result.failure(Exception(parseAuthException(e)))
        }
    }

    suspend fun deleteAccount(): Result<Unit> {
        return try {
            val user = auth?.currentUser ?: throw IllegalStateException("No authenticated user.")
            user.delete().await()
            _currentUser.value = null
            Result.success(Unit)
        } catch (e: Throwable) {
            Result.failure(Exception(parseAuthException(e)))
        }
    }

    fun signOut() {
        try {
            auth?.signOut()
            _currentUser.value = null
            logEvent("logout")
        } catch (e: Throwable) {
            Log.e(TAG, "Error signing out: ${e.message}")
        }
    }

    // --- Event & Diagnostics Logging ---

    fun logEvent(name: String, params: Map<String, Any?> = emptyMap()) {
        try {
            Log.d(TAG, "Event: $name params: $params")
        } catch (_: Throwable) {}
    }

    fun logSongPlay(song: Song) {
        logEvent("song_play", mapOf(
            "song_id" to song.id,
            "song_title" to song.title,
            "artist" to song.artist,
            "is_online" to song.isOnline
        ))
    }

    fun logSongFavorite(song: Song, isFav: Boolean) {
        logEvent("song_favorite", mapOf(
            "song_id" to song.id,
            "song_title" to song.title,
            "favorited" to isFav
        ))
    }

    fun logPlaylistCreate(name: String, isPublic: Boolean) {
        logEvent("playlist_create", mapOf(
            "name" to name,
            "is_public" to isPublic
        ))
    }

    fun logShare(type: String, id: String) {
        logEvent("playlist_share", mapOf(
            "type" to type,
            "id" to id
        ))
    }

    fun recordException(throwable: Throwable) {
        try {
            Log.e(TAG, "Exception: ${throwable.message}", throwable)
        } catch (_: Throwable) {}
    }

    fun log(message: String) {
        try {
            Log.d(TAG, message)
        } catch (_: Throwable) {}
    }

    private fun parseAuthException(e: Throwable): String {
        val msg = e.message ?: return "An unexpected error occurred. Please try again."
        return when {
            msg.contains("account-exists-with-different-credential", ignoreCase = true) ||
            msg.contains("different credential", ignoreCase = true) ->
                "An account already exists with this email using a different sign-in method (e.g. Email/Password)."
            msg.contains("invalid-credential", ignoreCase = true) ||
            msg.contains("ERROR_INVALID_CREDENTIAL", ignoreCase = true) ->
                "Invalid Google credentials. Please try signing in again."
            msg.contains("The email address is badly formatted", ignoreCase = true) ->
                "Invalid email format. Please check your email address."
            msg.contains("The password is invalid", ignoreCase = true) || msg.contains("wrong password", ignoreCase = true) ->
                "Incorrect password. Please verify and try again."
            msg.contains("no user record", ignoreCase = true) || msg.contains("user-not-found", ignoreCase = true) ->
                "No account found with this email. Please sign up."
            msg.contains("email address is already in use", ignoreCase = true) || msg.contains("email-already-in-use", ignoreCase = true) ->
                "An account with this email already exists. Please sign in instead."
            msg.contains("weak-password", ignoreCase = true) ->
                "Password is too weak. Please use at least 6 characters with letters and numbers."
            msg.contains("network error", ignoreCase = true) || msg.contains("timeout", ignoreCase = true) ->
                "Network connection error. Please check your internet and try again."
            msg.contains("user has been disabled", ignoreCase = true) ->
                "This account has been disabled. Please contact support."
            msg.contains("too many requests", ignoreCase = true) ->
                "Too many attempts. Please wait a few moments and try again."
            msg.contains("API key not valid", ignoreCase = true) ->
                "Firebase configuration error. Please check project settings."
            else -> msg
        }
    }
}
