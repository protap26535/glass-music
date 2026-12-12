package com.example

import com.example.data.GeminiHttpResponse
import com.example.data.GeminiHttpTransport
import com.example.data.GeminiLyricsResult
import com.example.data.GeminiService
import com.example.data.HybridLyricsResolver
import com.example.data.LyricsCacheEntity
import com.example.data.LyricsContentValidator
import com.example.data.LyricsLookupResult
import com.example.data.LyricsSource
import com.example.data.LyricsUiState
import com.example.data.Song
import com.example.data.SongOverrideEntity
import com.example.data.SongSourceType
import com.example.ui.LyricsCoordinator
import com.example.util.EmbeddedArtworkExtractor
import com.example.util.LrcParser
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsSystemAndAiTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        GeminiService.resetTestingOverrides()
    }

    @After
    fun tearDown() {
        GeminiService.resetTestingOverrides()
        Dispatchers.resetMain()
    }

    private class InMemoryLyricsBackingStore {
        val overrides = mutableMapOf<String, SongOverrideEntity>()
        val cache = mutableMapOf<String, LyricsCacheEntity>()
        val remoteUrls = mutableMapOf<String, String?>()
        val fetchedUrlsLog = mutableListOf<String>()
        val resolveCallsCount = AtomicInteger(0)

        fun buildResolver(): HybridLyricsResolver {
            return HybridLyricsResolver(
                getOverrideByPath = { path -> overrides[path] },
                getCachedLyrics = { path -> cache[path] },
                cacheLyrics = { entity -> cache[entity.songPath] = entity },
                deleteCachedLyrics = { path -> cache.remove(path) },
                readFileText = { path ->
                    val f = File(path)
                    if (f.exists() && f.canRead()) f.readText() else null
                },
                findLocalLyricsFile = { songPath ->
                    val audioFile = File(songPath)
                    val parent = audioFile.parentFile
                    val base = audioFile.nameWithoutExtension
                    if (parent != null && parent.exists()) {
                        val lrc = File(parent, "$base.lrc")
                        val txt = File(parent, "$base.txt")
                        when {
                            lrc.exists() -> lrc.readText() to true
                            txt.exists() -> txt.readText() to false
                            else -> null
                        }
                    } else {
                        null
                    }
                },
                extractEmbeddedLyrics = { path ->
                    EmbeddedArtworkExtractor.extractEmbeddedLyrics(File(path))
                },
                fetchUrlText = { url ->
                    fetchedUrlsLog.add(url)
                    val payload = remoteUrls[url]
                    if (LyricsContentValidator.isLikelyHtmlOrJsonError(payload) ||
                        LyricsContentValidator.isPlaceholderOrErrorText(payload)
                    ) {
                        null
                    } else {
                        payload
                    }
                }
            )
        }
    }

    private fun buildCoordinator(
        scope: TestScope,
        store: InMemoryLyricsBackingStore,
        aiHandler: suspend (String, String) -> GeminiLyricsResult = { _, _ ->
            GeminiLyricsResult.NotFound("Unused")
        },
        backendSaver: (suspend (Song, String, Boolean) -> Song?)? = null,
        timeoutMs: Long = 5_000L
    ): LyricsCoordinator {
        val resolver = store.buildResolver()
        return LyricsCoordinator(
            scope = scope,
            resolveLyrics = { song ->
                store.resolveCallsCount.incrementAndGet()
                resolver.resolveLyrics(song)
            },
            aiLyricsGenerator = aiHandler,
            saveLocalLyrics = { song, text, isSynced ->
                resolver.saveGeneratedLyrics(song, text, isSynced)
            },
            clearLocalCache = { song -> resolver.clearCache(song.path, song.id) },
            saveBackendLyrics = backendSaver,
            generationTimeoutMs = timeoutMs
        )
    }

    private fun localSong(file: File, title: String = "Test Song", artist: String = "Test Artist"): Song {
        return Song(
            path = file.absolutePath,
            title = title,
            artist = artist,
            duration = 210_000L,
            album = "Test Album",
            sourceType = SongSourceType.LOCAL,
            id = file.absolutePath
        )
    }

    private fun onlineSong(
        id: String = "11111111-1111-1111-1111-111111111111",
        title: String = "Cloud Song",
        artist: String = "Cloud Artist",
        lyricsUrl: String? = null,
        lyricsLrcUrl: String? = null
    ): Song {
        return Song(
            path = "https://cdn.example.com/$id.mp3",
            title = title,
            artist = artist,
            duration = 200_000L,
            album = "Cloud Album",
            sourceType = SongSourceType.ONLINE,
            id = id,
            audioUrl = "https://cdn.example.com/$id.mp3",
            lyricsUrl = lyricsUrl,
            lyricsLrcUrl = lyricsLrcUrl
        )
    }

    @Test
    fun `1_static_text_lyrics_detected_displayed_and_protected_from_ai_overwrite`() = runTest(testDispatcher) {
        val audioFile = tempFolder.newFile("midnight_rain.mp3").apply { writeText("audio") }
        tempFolder.newFile("midnight_rain.txt").writeText(
            "Rain keeps falling down tonight\nUnderneath the neon light"
        )
        val song = localSong(audioFile, "Midnight Rain", "Glass Artist")
        val store = InMemoryLyricsBackingStore()
        val aiCalls = AtomicInteger(0)

        val coordinator = buildCoordinator(this, store, aiHandler = { _, _ ->
            aiCalls.incrementAndGet()
            GeminiLyricsResult.Success(false, "Should never run")
        })

        coordinator.onActiveSongChanged(song)
        advanceUntilIdle()

        val state = coordinator.lyricsUiState.value
        assertTrue("Expected StaticAvailable but got $state", state is LyricsUiState.StaticAvailable)
        val staticState = state as LyricsUiState.StaticAvailable
        assertEquals(LyricsSource.LOCAL_FILE, staticState.source)
        assertTrue(staticState.lyricsText.contains("Rain keeps falling down tonight"))
        assertFalse(coordinator.isLyricsSynced.value)

        // Attempting generateLyrics must refuse to call AI or overwrite existing static lyrics
        coordinator.generateLyrics(song) { song }
        advanceUntilIdle()

        assertEquals(0, aiCalls.get())
        assertTrue(coordinator.lyricsUiState.value is LyricsUiState.StaticAvailable)
    }

    @Test
    fun `2_synced_lrc_lyrics_detected_and_parsed`() = runTest(testDispatcher) {
        val audioFile = tempFolder.newFile("starlight.mp3").apply { writeText("audio") }
        tempFolder.newFile("starlight.lrc").writeText(
            """
            [ti:Starlight]
            [00:05.00]First glowing line
            [00:12.50]Second glowing line
            """.trimIndent()
        )
        val song = localSong(audioFile, "Starlight", "Nova")
        val store = InMemoryLyricsBackingStore()
        val coordinator = buildCoordinator(this, store)

        coordinator.onActiveSongChanged(song)
        advanceUntilIdle()

        val state = coordinator.lyricsUiState.value
        assertTrue(state is LyricsUiState.SyncedAvailable)
        assertTrue(coordinator.isLyricsSynced.value)
        assertEquals(2, coordinator.lrcLines.value.size)
        assertEquals("First glowing line", coordinator.lrcLines.value[0].text)
        assertEquals(5000L, coordinator.lrcLines.value[0].timestampMs)
    }

    @Test
    fun `3_online_lyrics_url_fetches_caches_and_avoids_repeat_network_calls`() = runTest(testDispatcher) {
        val url = "https://lyrics.example.com/plain.txt"
        val song = onlineSong(lyricsUrl = url, lyricsLrcUrl = null)
        val store = InMemoryLyricsBackingStore().apply {
            remoteUrls[url] = "Line one of cloud track\nLine two of cloud track"
        }
        val coordinator = buildCoordinator(this, store)

        coordinator.onActiveSongChanged(song)
        advanceUntilIdle()

        val state = coordinator.lyricsUiState.value
        assertTrue(state is LyricsUiState.StaticAvailable)
        assertEquals(1, store.fetchedUrlsLog.size)
        assertNotNull(store.cache[song.path])

        // New coordinator ("reopen" / replay) hits Room cache without refetching URL
        val coordinatorAfterReopen = buildCoordinator(this, store)
        coordinatorAfterReopen.onActiveSongChanged(song)
        advanceUntilIdle()

        assertEquals(1, store.fetchedUrlsLog.size)
        assertTrue(coordinatorAfterReopen.lyricsUiState.value is LyricsUiState.StaticAvailable)
    }

    @Test
    fun `4_online_lyrics_lrc_url_works_and_falls_back_to_lyrics_url_when_broken`() = runTest(testDispatcher) {
        val brokenLrcUrl = "https://lyrics.example.com/missing.lrc"
        val workingLyricsUrl = "https://lyrics.example.com/backup.txt"
        val song = onlineSong(lyricsUrl = workingLyricsUrl, lyricsLrcUrl = brokenLrcUrl)

        val store = InMemoryLyricsBackingStore().apply {
            remoteUrls[brokenLrcUrl] = "<!DOCTYPE html><html>404 Not Found</html>"
            remoteUrls[workingLyricsUrl] = "Fallback static lyrics line 1\nFallback static lyrics line 2"
        }

        val coordinator = buildCoordinator(this, store)
        coordinator.onActiveSongChanged(song)
        advanceUntilIdle()

        assertEquals(listOf(brokenLrcUrl, workingLyricsUrl), store.fetchedUrlsLog)
        val state = coordinator.lyricsUiState.value
        assertTrue(state is LyricsUiState.StaticAvailable)
        assertEquals(LyricsSource.REMOTE_LYRICS_URL, (state as LyricsUiState.StaticAvailable).source)

        // When only lyrics_lrc_url is present and valid synced LRC:
        val lrcUrl = "https://lyrics.example.com/valid.lrc"
        val syncedSong = onlineSong(
            id = "22222222-2222-2222-2222-222222222222",
            lyricsLrcUrl = lrcUrl
        )
        store.remoteUrls[lrcUrl] = "[00:01.00]Synced cloud lyric"
        coordinator.onActiveSongChanged(syncedSong)
        advanceUntilIdle()
        assertTrue(coordinator.lyricsUiState.value is LyricsUiState.SyncedAvailable)
    }

    @Test
    fun `5_loading_state_waits_before_empty_state_with_no_button_flash`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<LyricsLookupResult>()
        val song = onlineSong(id = "33333333-3333-3333-3333-333333333333")
        val observedStates = mutableListOf<LyricsUiState>()

        val coordinator = LyricsCoordinator(
            scope = this,
            resolveLyrics = { gate.await() },
            aiLyricsGenerator = { _, _ -> GeminiLyricsResult.NotFound("none") },
            saveLocalLyrics = { _, _, _ -> false },
            clearLocalCache = {}
        )

        coordinator.onActiveSongChanged(song)
        // Advance only enough to start the coroutine up to gate.await()
        testScheduler.runCurrent()
        observedStates.add(coordinator.lyricsUiState.value)

        // While loading is in progress, state MUST be Loading (never Empty!)
        assertTrue(coordinator.lyricsUiState.value is LyricsUiState.Loading)

        gate.complete(LyricsLookupResult.NotFound(null))
        advanceUntilIdle()
        observedStates.add(coordinator.lyricsUiState.value)

        assertTrue(observedStates[0] is LyricsUiState.Loading)
        assertTrue(observedStates[1] is LyricsUiState.Empty)
    }

    @Test
    fun `6_ai_generation_success_prevents_duplicates_saves_and_updates_ui`() = runTest(testDispatcher) {
        val song = onlineSong(
            id = "44444444-4444-4444-4444-444444444444",
            title = "Osru",
            artist = "Tanveer Evan"
        )
        val store = InMemoryLyricsBackingStore()
        val aiCalls = AtomicInteger(0)
        val aiGate = CompletableDeferred<GeminiLyricsResult>()

        val coordinator = buildCoordinator(
            scope = this,
            store = store,
            aiHandler = { _, _ ->
                aiCalls.incrementAndGet()
                aiGate.await()
            },
            backendSaver = { target, _, _ ->
                target.copy(
                    lyricsUrl = "https://cdn.example.com/ai_osru.lrc",
                    lyricsLrcUrl = "https://cdn.example.com/ai_osru.lrc"
                )
            }
        )

        coordinator.onActiveSongChanged(song)
        advanceUntilIdle()
        assertTrue(coordinator.lyricsUiState.value is LyricsUiState.Empty)

        // Rapid double click on Generate AI Lyrics
        coordinator.generateLyrics(song) { song }
        coordinator.generateLyrics(song) { song }
        testScheduler.runCurrent()

        assertTrue(coordinator.isGeneratingLyrics.value)
        assertTrue(coordinator.lyricsUiState.value is LyricsUiState.Generating)
        assertEquals(1, aiCalls.get())

        aiGate.complete(
            GeminiLyricsResult.Success(
                isSynced = true,
                lyricsText = "[00:04.00]Real verified lyric line\n[00:09.00]Second verified line"
            )
        )
        advanceUntilIdle()

        assertFalse(coordinator.isGeneratingLyrics.value)
        assertTrue(coordinator.lyricsUiState.value is LyricsUiState.SyncedAvailable)
        assertNotNull(store.cache[song.path])
        assertTrue(store.cache[song.path]!!.lyricsText.contains("Real verified lyric line"))
    }

    @Test
    fun `7_ai_failures_and_anti_fabrication_handled_gracefully_without_saving_garbage`() = runTest(testDispatcher) {
        val song = onlineSong(
            id = "55555555-5555-5555-5555-555555555555",
            title = "Unknown Demo Track",
            artist = "Indies"
        )
        val store = InMemoryLyricsBackingStore()

        // Test A: Timeout
        val slowCoordinator = buildCoordinator(
            scope = this,
            store = store,
            aiHandler = { _, _ ->
                delay(10_000L)
                GeminiLyricsResult.Success(false, "Too late")
            },
            timeoutMs = 1_000L
        )
        slowCoordinator.onActiveSongChanged(song)
        advanceUntilIdle()
        slowCoordinator.generateLyrics(song) { song }
        advanceTimeBy(1_500L)
        advanceUntilIdle()

        val timeoutState = slowCoordinator.lyricsUiState.value
        assertTrue(timeoutState is LyricsUiState.Empty)
        assertTrue((timeoutState as LyricsUiState.Empty).errorMessage?.contains("timed out") == true)
        assertNull(store.cache[song.path])

        // Test B: GeminiService HTTP 404 -> falls back cleanly, HTTP 401/network timeout/refusal -> no fabrication
        GeminiService.apiKeyProvider = { "test-valid-key" }
        GeminiService.retryDelayMsProvider = { 0L }
        val requestedModels = mutableListOf<String>()
        GeminiService.httpTransport = GeminiHttpTransport { url, _ ->
            requestedModels.add(url)
            when {
                url.contains("gemini-3.8-flash") -> GeminiHttpResponse(404, "Not found")
                else -> GeminiHttpResponse(
                    200,
                    """{"candidates":[{"content":{"parts":[{"text":"{\"found\":false,\"isSynced\":false,\"lyricsText\":\"\"}"}]}}]}"""
                )
            }
        }

        val antiFabResult = GeminiService.fetchLyricsResult("Obscure Unreleased Song", "Nobody")
        assertTrue(antiFabResult is GeminiLyricsResult.NotFound)
        assertEquals(2, requestedModels.size)

        // Test C: GeminiService network timeout error propagation
        GeminiService.httpTransport = GeminiHttpTransport { _, _ ->
            throw SocketTimeoutException("Read timed out")
        }
        val netErrResult = GeminiService.fetchLyricsResult("Osru", "Tanveer Evan")
        assertTrue(netErrResult is GeminiLyricsResult.Error)
    }

    @Test
    fun `8_switching_songs_prevents_stale_lyrics_and_skips_redundant_fetches`() = runTest(testDispatcher) {
        val songA = onlineSong(id = "aaaa1111-1111-1111-1111-111111111111", title = "Song A")
        val songB = onlineSong(id = "bbbb2222-2222-2222-2222-222222222222", title = "Song B")
        val gateA = CompletableDeferred<LyricsLookupResult>()
        val resolveCalls = AtomicInteger(0)

        var activeSong: Song? = songA
        val coordinator = LyricsCoordinator(
            scope = this,
            resolveLyrics = { target ->
                resolveCalls.incrementAndGet()
                if (target.id == songA.id) {
                    gateA.await()
                } else {
                    LyricsLookupResult.Found(
                        rawText = "Song B real static lyrics",
                        parseResult = LrcParser.parse("Song B real static lyrics"),
                        source = LyricsSource.REMOTE_LYRICS_URL
                    )
                }
            },
            aiLyricsGenerator = { _, _ -> GeminiLyricsResult.NotFound("unused") },
            saveLocalLyrics = { _, _, _ -> true },
            clearLocalCache = {}
        )

        // Start loading Song A (delayed), then immediately switch to Song B
        coordinator.onActiveSongChanged(songA)
        testScheduler.runCurrent()

        activeSong = songB
        coordinator.onActiveSongChanged(songB)
        advanceUntilIdle()

        // Complete Song A late; UI MUST keep Song B's lyrics!
        gateA.complete(
            LyricsLookupResult.Found(
                rawText = "Stale Song A lyrics",
                parseResult = LrcParser.parse("Stale Song A lyrics"),
                source = LyricsSource.REMOTE_LYRICS_URL
            )
        )
        advanceUntilIdle()

        val state = coordinator.lyricsUiState.value
        assertTrue(state is LyricsUiState.StaticAvailable)
        assertEquals("Song B real static lyrics", (state as LyricsUiState.StaticAvailable).lyricsText)

        // Emitting the exact same Song B again should NOT re-run resolveLyrics
        val callsBeforeDuplicateEmit = resolveCalls.get()
        coordinator.onActiveSongChanged(songB)
        advanceUntilIdle()
        assertEquals(callsBeforeDuplicateEmit, resolveCalls.get())
        assertNotNull(activeSong)
    }

    @Test
    fun `9_persistence_across_reopen_embedded_uslt_and_online_override`() = runTest(testDispatcher) {
        // Part A: Persisted AI lyrics survive full coordinator + resolver recreation
        val store = InMemoryLyricsBackingStore()
        val song = onlineSong(
            id = "99999999-9999-9999-9999-999999999999",
            title = "Persisted Song",
            artist = "Glass Artist"
        )
        val aiCallsAfterReopen = AtomicInteger(0)

        val firstSession = buildCoordinator(this, store, aiHandler = { _, _ ->
            GeminiLyricsResult.Success(false, "Saved line one\nSaved line two")
        })
        firstSession.onActiveSongChanged(song)
        advanceUntilIdle()
        firstSession.generateLyrics(song) { song }
        advanceUntilIdle()
        assertTrue(firstSession.lyricsUiState.value is LyricsUiState.StaticAvailable)

        // Simulate app closed and reopened with brand-new instances sharing DB backing store
        val reopenedSession = buildCoordinator(this, store, aiHandler = { _, _ ->
            aiCallsAfterReopen.incrementAndGet()
            GeminiLyricsResult.NotFound("Should not be called")
        })
        reopenedSession.onActiveSongChanged(song)
        advanceUntilIdle()

        val reopenedState = reopenedSession.lyricsUiState.value
        assertTrue(reopenedState is LyricsUiState.StaticAvailable)
        assertEquals("Saved line one\nSaved line two", (reopenedState as LyricsUiState.StaticAvailable).lyricsText)
        assertEquals(0, aiCallsAfterReopen.get())

        // Part B: Pure-Kotlin ID3v2 USLT embedded lyrics detection
        val mp3WithUslt = tempFolder.newFile("embedded_track.mp3")
        mp3WithUslt.writeBytes(buildMinimalMp3WithUslt("[00:02.00]Embedded USLT lyric"))
        val embeddedSong = localSong(mp3WithUslt, "Embedded", "Artist")
        val embeddedResult = store.buildResolver().resolveLyrics(embeddedSong)
        assertTrue(embeddedResult is LyricsLookupResult.Found)
        assertEquals(LyricsSource.EMBEDDED, (embeddedResult as LyricsLookupResult.Found).source)

        // Part C: Local imported override on an online song works
        val customLrcFile = tempFolder.newFile("imported_online.lrc").apply {
            writeText("[00:10.00]Imported online lyric line")
        }
        val onlineNoUrl = onlineSong(id = "77777777-7777-7777-7777-777777777777")
        store.overrides[onlineNoUrl.path] = SongOverrideEntity(
            uniqueId = "${onlineNoUrl.path}|0|0",
            filePath = onlineNoUrl.path,
            fileSize = 0L,
            duration = 0L,
            customLrcPath = customLrcFile.absolutePath
        )
        val overrideResult = store.buildResolver().resolveLyrics(onlineNoUrl)
        assertTrue(overrideResult is LyricsLookupResult.Found)
        assertEquals(LyricsSource.LOCAL_OVERRIDE, (overrideResult as LyricsLookupResult.Found).source)
    }

    private fun buildMinimalMp3WithUslt(lyrics: String): ByteArray {
        val textBytes = lyrics.toByteArray(Charsets.UTF_8)
        // USLT payload: encoding(3=UTF-8), lang("eng"), desc(\0), text
        val payload = ByteArrayOutputStream().apply {
            write(3)
            write("eng".toByteArray(Charsets.US_ASCII))
            write(0)
            write(textBytes)
        }.toByteArray()

        val frameSize = payload.size
        val frame = ByteArrayOutputStream().apply {
            write("USLT".toByteArray(Charsets.US_ASCII))
            write((frameSize shr 24) and 0xFF)
            write((frameSize shr 16) and 0xFF)
            write((frameSize shr 8) and 0xFF)
            write(frameSize and 0xFF)
            write(0)
            write(0)
            write(payload)
        }.toByteArray()

        val tagSize = frame.size
        val header = byteArrayOf(
            'I'.code.toByte(),
            'D'.code.toByte(),
            '3'.code.toByte(),
            3, // ID3v2.3
            0,
            0,
            ((tagSize shr 21) and 0x7F).toByte(),
            ((tagSize shr 14) and 0x7F).toByte(),
            ((tagSize shr 7) and 0x7F).toByte(),
            (tagSize and 0x7F).toByte()
        )
        return header + frame
    }
}
