package com.example

import com.example.data.OnlineMusicRepository
import com.example.data.SupabaseConfig
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import androidx.test.core.app.ApplicationProvider
import android.content.Context

@RunWith(RobolectricTestRunner::class)
class SupabaseConfigAndFetchTest {

    @Test
    fun testSupabaseConfigAndDirectQuery() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        SupabaseConfig.init(context)

        println("\n=== [TEST] CHECKING SUPABASE CONFIGURATION ===")
        SupabaseConfig.logDiagnosticConfig()

        val isConfigured = SupabaseConfig.isConfigured()
        println("[TEST] SupabaseConfig.isConfigured() = $isConfigured")
        println("[TEST] Supabase URL = ${SupabaseConfig.getSupabaseUrl()}")
        println("[TEST] Anon Key Length = ${SupabaseConfig.getSupabaseAnonKey().length}")
        assertTrue("SupabaseConfig must be configured with URL and anon key", isConfigured)

        println("\n=== [TEST] EXECUTING DIRECT QUERY: /rest/v1/songs?select=* ===")
        val repository = OnlineMusicRepository(context)
        val (statusCode, rawResponse) = repository.testDirectSupabaseSongsQuery()

        println("[TEST] Direct Query Status Code: $statusCode")
        println("[TEST] Direct Query Response Length: ${rawResponse.length}")
        val preview = if (rawResponse.length > 500) rawResponse.substring(0, 500) + "..." else rawResponse
        println("[TEST] Direct Query Response Preview: $preview")

        assertTrue("HTTP status must be 200 OK", statusCode == 200)
        assertTrue("Response must contain songs JSON array", rawResponse.trim().startsWith("["))

        val songsResult = repository.getAllPublishedSongs(300)
        assertTrue("Repository fetch must succeed", songsResult.isSuccess)
        val songs = songsResult.getOrNull() ?: emptyList()
        println("[TEST] Total Songs Loaded into Repository: ${songs.size}")
        if (songs.isNotEmpty()) {
            println("[TEST] First Song Title: ${songs[0].title} by ${songs[0].artist}")
            println("[TEST] First Song Audio URL: ${songs[0].audioUrl}")
        }
        assertTrue("Repository must have loaded existing cloud songs", songs.isNotEmpty())
    }
}
