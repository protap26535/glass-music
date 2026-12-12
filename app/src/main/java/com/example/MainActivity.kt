package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.firebase.AdminNotificationManager
import com.example.firebase.NewMusicNotificationHelper
import com.example.ui.MusicAppUI
import com.example.ui.MusicViewModel
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: MusicViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Full Edge-to-Edge display support
        enableEdgeToEdge()

        // Instantiate the centralized Music ViewModel
        viewModel = ViewModelProvider(this)[MusicViewModel::class.java]

        if (savedInstanceState == null) {
            handleDeepLinkIntent(intent)
        }

        setContent {
            MyApplicationTheme {
                MusicAppUI(viewModel = viewModel)
            }
        }

        // Defer FCM topic sync until after initial layout; topic registration does not depend on notification permission
        window.decorView.post {
            AdminNotificationManager.cleanupInvalidTopicQueueIfUnsupported(this@MainActivity)
            AdminNotificationManager.subscribeToUpdatesTopic(this@MainActivity)
        }
    }

    override fun onResume() {
        super.onResume()
        // Keep topic subscription active if Play Services became ready or user enabled notifications in Settings
        AdminNotificationManager.subscribeToUpdatesTopic(this)
        viewModel.onAppResumed()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val dataString = intent?.dataString.orEmpty()
        if (dataString.contains("wrapped", ignoreCase = true) && !viewModel.wrappedCoordinator.isWrappedCurrentlyAvailable()) {
            android.util.Log.i("WRAPPED_PIPELINE", "Blocked Wrapped deep link outside active availability window")
            viewModel.clearWrappedFromBackStack()
            return
        }
        val songId = NewMusicNotificationHelper.extractSongIdFromIntent(intent)
        if (!songId.isNullOrBlank()) {
            android.util.Log.i("GlassMusicFCM", "Deep-link song_id detected from intent: songId=$songId")
            NewMusicNotificationHelper.consumeDeepLinkExtras(intent)
            viewModel.playSongById(songId)
        }
    }
}
