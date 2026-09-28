package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import com.example.firebase.AdminNotificationManager
import com.example.ui.MusicAppUI
import com.example.ui.MusicViewModel
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: MusicViewModel

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            AdminNotificationManager.subscribeToUpdatesTopic(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Full Edge-to-Edge display support
        enableEdgeToEdge()

        // Instantiate the centralized Music ViewModel
        viewModel = ViewModelProvider(this)[MusicViewModel::class.java]

        handleDeepLinkIntent(intent)

        setContent {
            MyApplicationTheme {
                MusicAppUI(viewModel = viewModel)
            }
        }

        // Defer background housekeeping and notification registration until after initial layout
        window.decorView.post {
            AdminNotificationManager.cleanupInvalidTopicQueueIfUnsupported(this@MainActivity)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                    AdminNotificationManager.subscribeToUpdatesTopic(this@MainActivity)
                } else {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            } else {
                AdminNotificationManager.subscribeToUpdatesTopic(this@MainActivity)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        if (intent == null) return
        val songId = intent.getStringExtra("DEEP_LINK_SONG_ID")
            ?: intent.data?.getQueryParameter("song_id")
            ?: intent.data?.lastPathSegment?.takeIf { intent.data?.host == "song" }
        if (!songId.isNullOrBlank()) {
            viewModel.playSongById(songId)
        }
    }
}
