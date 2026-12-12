package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import com.example.ui.GlassLevel
import com.example.ui.liquidGlass
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.firebase.FirebaseManager
import com.example.ui.MusicViewModel
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthSheet(
    viewModel: MusicViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val authError by viewModel.authError.collectAsState()

    var isSignUp by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var isPasswordVisible by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var showForgotPasswordDialog by remember { mutableStateOf(false) }
    var resetEmail by remember { mutableStateOf("") }

    val credentialManager = remember(context) { CredentialManager.create(context) }
    val webClientId = remember(context) { AuthDiagnostic.getWebClientId(context) }

    val gso = remember(webClientId) {
        GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(webClientId)
            .requestEmail()
            .build()
    }
    val googleSignInClient = remember(context, gso) { GoogleSignIn.getClient(context, gso) }

    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        Log.d(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Account selection result received (resultCode=${result.resultCode})")
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(ApiException::class.java)
            val idToken = account?.idToken
            if (!idToken.isNullOrBlank()) {
                isLoading = true
                Log.d(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Callback/deep-link received")
                Log.d(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Credential received (Google ID Token via GoogleSignIn API)")
                Log.d(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Session creation started")
                viewModel.signInWithGoogle(idToken) { success, msg ->
                    isLoading = false
                    if (success) {
                        Log.d(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Authentication success")
                        val name = account.displayName ?: account.email ?: "User"
                        Toast.makeText(context, "Welcome, $name!", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    } else {
                        Log.e(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Authentication failed")
                        Log.e(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Error type = FirebaseSessionError")
                        Log.e(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Error message = $msg")
                        Toast.makeText(context, msg ?: "Google Sign-In failed", Toast.LENGTH_LONG).show()
                    }
                }
            } else {
                isLoading = false
                Log.e(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Authentication failed")
                Log.e(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Error type = NoIdToken")
                Log.e(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Error message = Google account selected but no ID token returned.")
                Toast.makeText(context, "No ID token received from Google Sign-In", Toast.LENGTH_SHORT).show()
            }
        } catch (e: ApiException) {
            isLoading = false
            val isUserCancelled = e.statusCode == GoogleSignInStatusCodes.SIGN_IN_CANCELLED || // 12501
                    e.statusCode == CommonStatusCodes.CANCELED || // 16
                    e.statusCode == CommonStatusCodes.SIGN_IN_REQUIRED // 4

            if (isUserCancelled) {
                Log.d(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Account selection result: Cancelled by user (statusCode=${e.statusCode})")
            } else {
                Log.e(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Authentication failed")
                Log.e(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Error type = ApiException (${e.statusCode})")
                Log.e(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Error message = ${e.message}")
                AuthDiagnostic.logEnvironmentDiagnostics(context)
                val message = when (e.statusCode) {
                    CommonStatusCodes.NETWORK_ERROR -> "Network error during Google Sign-In. Please check your connection."
                    GoogleSignInStatusCodes.SIGN_IN_FAILED -> "Google Play Services error (12500). Register SHA-1 certificate in Firebase Console."
                    GoogleSignInStatusCodes.SIGN_IN_CURRENTLY_IN_PROGRESS -> "Google Sign-In is already in progress."
                    GoogleSignInStatusCodes.DEVELOPER_ERROR -> {
                        val sigInfo = AuthDiagnostic.getAppSignatureInfo(context)
                        Log.e(AuthDiagnostic.TAG, "[GOOGLE_AUTH] DEVELOPER_ERROR (Status 10): Mismatch between APK signing certificate (${sigInfo.sha1}) and Firebase Console registered SHA-1!")
                        "Configuration error (Status 10). Add SHA-1 (${sigInfo.sha1}) to Firebase Console."
                    }
                    else -> "Google Sign-In failed (code ${e.statusCode})"
                }
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        } catch (e: Throwable) {
            isLoading = false
            Log.e(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Authentication failed")
            Log.e(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Error type = ${e.javaClass.simpleName}")
            Log.e(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Error message = ${e.message}")
            Toast.makeText(context, "Google Sign-In failed: ${e.message ?: "Please try again."}", Toast.LENGTH_SHORT).show()
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            FirebaseManager.clearAuthError()
            onDismiss()
        },
        containerColor = Color.Transparent,
        contentColor = Color.White,
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.4f))
        },
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(cornerRadius = 28.dp, alpha = 0.20f, level = GlassLevel.FLOATING, refractBackdrop = false)
                .padding(horizontal = 24.dp)
                .padding(top = 12.dp, bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header
            Text(
                text = if (isSignUp) "Join Remix Glass Music" else "Welcome Back",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = if (isSignUp) "Create an account to share playlists and sync favorites" else "Sign in to access your cloud music profile",
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.65f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp, bottom = 20.dp)
            )

            // Segmented Switch (Sign In / Sign Up)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (!isSignUp) Color(0xFF7C3AED) else Color.Transparent)
                        .clickable {
                            isSignUp = false
                            FirebaseManager.clearAuthError()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Sign In",
                        fontWeight = if (!isSignUp) FontWeight.Bold else FontWeight.Normal,
                        color = Color.White,
                        fontSize = 14.sp
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSignUp) Color(0xFF7C3AED) else Color.Transparent)
                        .clickable {
                            isSignUp = true
                            FirebaseManager.clearAuthError()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Sign Up",
                        fontWeight = if (isSignUp) FontWeight.Bold else FontWeight.Normal,
                        color = Color.White,
                        fontSize = 14.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Error Message Banner
            if (authError != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFEF4444).copy(alpha = 0.15f))
                        .padding(12.dp)
                ) {
                    Text(
                        text = authError ?: "",
                        color = Color(0xFFFCA5A5),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
            }

            // Display Name field for Sign Up
            AnimatedVisibility(visible = isSignUp) {
                Column {
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text("Display Name / Artist Handle", color = Color.White.copy(alpha = 0.7f)) },
                        leadingIcon = {
                            Icon(Icons.Default.Person, contentDescription = null, tint = Color(0xFFA78BFA))
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF8B5CF6),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                            focusedContainerColor = Color.White.copy(alpha = 0.05f),
                            unfocusedContainerColor = Color.White.copy(alpha = 0.03f)
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }

            // Email Field
            OutlinedTextField(
                value = email,
                onValueChange = {
                    email = it
                    FirebaseManager.clearAuthError()
                },
                label = { Text("Email Address", color = Color.White.copy(alpha = 0.7f)) },
                leadingIcon = {
                    Icon(Icons.Default.Email, contentDescription = null, tint = Color(0xFFA78BFA))
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next
                ),
                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color(0xFF8B5CF6),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                    focusedContainerColor = Color.White.copy(alpha = 0.05f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.03f)
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Password Field
            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    FirebaseManager.clearAuthError()
                },
                label = { Text("Password (min 6 chars)", color = Color.White.copy(alpha = 0.7f)) },
                leadingIcon = {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFFA78BFA))
                },
                trailingIcon = {
                    IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                        Icon(
                            imageVector = if (isPasswordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = "Toggle password visibility",
                            tint = Color.White.copy(alpha = 0.6f)
                        )
                    }
                },
                visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color(0xFF8B5CF6),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                    focusedContainerColor = Color.White.copy(alpha = 0.05f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.03f)
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Forgot password link (Sign In mode only)
            if (!isSignUp) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Text(
                        text = "Forgot Password?",
                        color = Color(0xFFA78BFA),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable {
                            resetEmail = email
                            showForgotPasswordDialog = true
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Submit Button
            Button(
                onClick = {
                    focusManager.clearFocus()
                    isLoading = true
                    if (isSignUp) {
                        viewModel.signUp(email, password, displayName) { success, errMsg ->
                            isLoading = false
                            if (success) {
                                Toast.makeText(context, "Account created successfully!", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            } else if (!errMsg.isNullOrBlank()) {
                                Toast.makeText(context, errMsg, Toast.LENGTH_LONG).show()
                            }
                        }
                    } else {
                        viewModel.signIn(email, password) { success, errMsg ->
                            isLoading = false
                            if (success) {
                                Toast.makeText(context, "Signed in successfully!", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            } else if (!errMsg.isNullOrBlank()) {
                                Toast.makeText(context, errMsg, Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                },
                enabled = !isLoading && email.isNotBlank() && password.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                } else {
                    Text(
                        text = if (isSignUp) "Create Account" else "Sign In",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Divider "OR"
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HorizontalDivider(modifier = Modifier.weight(1f), color = Color.White.copy(alpha = 0.18f))
                Text(
                    text = "OR",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                HorizontalDivider(modifier = Modifier.weight(1f), color = Color.White.copy(alpha = 0.18f))
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Google Sign-In Button
            OutlinedButton(
                onClick = {
                    Log.d(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Button clicked")
                    focusManager.clearFocus()
                    coroutineScope.launch {
                        isLoading = true
                        AuthDiagnostic.executeGoogleCredentialRequest(
                            context = context,
                            credentialManager = credentialManager,
                            onSuccess = { idToken, displayName ->
                                viewModel.signInWithGoogle(idToken) { success, msg ->
                                    isLoading = false
                                    if (success) {
                                        Log.d(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Final sign-in result: SUCCESS. Session active.")
                                        Toast.makeText(context, "Welcome, ${displayName ?: "User"}!", Toast.LENGTH_SHORT).show()
                                        onDismiss()
                                    } else {
                                        Log.e(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Final sign-in result: FAILURE - $msg")
                                        Toast.makeText(context, msg ?: "Google Sign-In failed", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            onCancelled = {
                                isLoading = false
                            },
                            onFallbackNeeded = { reason ->
                                Log.d(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Launching Play Services account chooser fallback (Reason: $reason)...")
                                try {
                                    googleSignInLauncher.launch(googleSignInClient.signInIntent)
                                } catch (e: Throwable) {
                                    isLoading = false
                                    Log.e(AuthDiagnostic.TAG, "[GOOGLE_AUTH] Failed to launch GoogleSignIn fallback: ${e.message}", e)
                                    Toast.makeText(context, "Could not open Google Sign-In: ${e.message}", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onError = { userMessage ->
                                isLoading = false
                                Toast.makeText(context, userMessage, Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                },
                enabled = !isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = Color.White.copy(alpha = 0.07f),
                    contentColor = Color.White
                ),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.AccountCircle,
                        contentDescription = "Google",
                        tint = Color(0xFF60A5FA),
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Continue with Google",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
        }
    }

    // Forgot Password Dialog
    if (showForgotPasswordDialog) {
        AlertDialog(
            onDismissRequest = { showForgotPasswordDialog = false },
            containerColor = Color(0xFF1E293B),
            title = {
                Text("Reset Password", color = Color.White, fontWeight = FontWeight.Bold)
            },
            text = {
                Column {
                    Text(
                        "Enter your account email address and we'll send a password reset link.",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedTextField(
                        value = resetEmail,
                        onValueChange = { resetEmail = it },
                        label = { Text("Email", color = Color.White.copy(alpha = 0.7f)) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF8B5CF6),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.sendPasswordReset(resetEmail) { success, msg ->
                            Toast.makeText(context, msg ?: if (success) "Sent!" else "Failed", Toast.LENGTH_SHORT).show()
                            if (success) showForgotPasswordDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED))
                ) {
                    Text("Send Reset Link")
                }
            },
            dismissButton = {
                TextButton(onClick = { showForgotPasswordDialog = false }) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.7f))
                }
            }
        )
    }
}
