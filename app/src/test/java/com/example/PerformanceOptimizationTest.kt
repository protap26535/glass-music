package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.CommunityPlaylistRepository
import com.example.data.DownloadIdentity
import com.example.data.DownloadRegistryBacking
import com.example.data.DownloadRegistryStore
import com.example.data.MusicDatabase
import com.example.data.OnlineMusicRepository
import com.example.data.PlaylistEntity
import com.example.data.PlaylistSongEntity
import com.example.data.Song
import com.example.data.SongSourceType
import com.example.data.SupabaseApiClient
import com.example.data.SupabaseConfig
import com.example.player.MusicPlaybackManager
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PerformanceOptimizationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var db: MusicDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SupabaseConfig.init(context)
        db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        SupabaseConfig.clearCustomConfig()
    }

    private fun sampleSongsJson(): String = """
        [
          {
            "id": "11111111-1111-1111-1111-111111111111",
            "title": "Neon Horizon",
            "artist": "Synth Collective",
            "album": "Night Drive",
            "duration_ms": 215000,
            "genre": "Synthwave",
            "audio_url": "https://cdn.example.com/neon.mp3",
            "is_published": true
          },
          {
            "id": "22222222-2222-2222-2222-222222222222",
            "title": "Glass Rain",
            "artist": "Ambient Echo",
            "album": "Raindrops",
            "duration_ms": 190000,
            "genre": "Ambient",
            "audio_url": "https://cdn.example.com/rain.mp3",
            "is_published": true
          }
        ]
    """.trimIndent()

    @Test
    fun `onlineMusicRepository coalesces concurrent catalog fetches and uses TTL cache and invalidation`(): Unit = runBlocking {
        SupabaseConfig.saveCustomConfig("https://unit-test.supabase.co", "unit-test-anon-key", "")

        val networkHits = AtomicInteger(0)
        val jsonMedia = "application/json; charset=utf-8".toMediaType()
        val payload = sampleSongsJson()

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                networkHits.incrementAndGet()
                Thread.sleep(60L)
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(payload.toResponseBody(jsonMedia))
                    .build()
            }
            .build()

        val apiClient = SupabaseApiClient(fakeClient)
        val repo = OnlineMusicRepository(context, apiClient)

        // 4 concurrent callers hit while uncached -> coalesced into 1 network request
        val results = (1..4).map {
            async { repo.getAllPublishedSongs(limit = 300) }
        }.awaitAll()

        assertTrue(results.all { it.isSuccess && it.getOrNull()?.size == 2 })
        assertEquals("Concurrent catalog calls should share one HTTP request", 1, networkHits.get())

        // Subsequent warm call within TTL window uses in-memory cache (still 1 HTTP request)
        val warmResult = repo.getAllPublishedSongs(limit = 300)
        assertTrue(warmResult.isSuccess)
        assertEquals(2, warmResult.getOrNull()?.size)
        assertEquals("Warm TTL hit should avoid extra HTTP request", 1, networkHits.get())

        // Invalidating cache forces fresh fetch on next read
        repo.invalidateCatalogCache()
        val refreshed = repo.getAllPublishedSongs(limit = 300)
        assertTrue(refreshed.isSuccess)
        assertEquals(2, refreshed.getOrNull()?.size)
        assertEquals("Cache invalidation must trigger a fresh HTTP request", 2, networkHits.get())
    }

    @Test
    fun `communityPlaylistRepository skips 300-row catalog refetch when knownSongs resolve all playlist tracks`(): Unit = runBlocking {
        SupabaseConfig.saveCustomConfig("https://unit-test.supabase.co", "unit-test-anon-key", "")

        val playlistSongsHits = AtomicInteger(0)
        val fullCatalogHits = AtomicInteger(0)
        val jsonMedia = "application/json; charset=utf-8".toMediaType()

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                val bodyStr = if (url.contains("playlist_songs")) {
                    playlistSongsHits.incrementAndGet()
                    """[{"song_id":"s-2"},{"song_id":"s-1"}]"""
                } else {
                    fullCatalogHits.incrementAndGet()
                    "[]"
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(bodyStr.toResponseBody(jsonMedia))
                    .build()
            }
            .build()

        val apiClient = SupabaseApiClient(fakeClient)
        val communityRepo = CommunityPlaylistRepository(context, apiClient)

        val known1 = Song(
            path = "https://cdn.example.com/1.mp3",
            title = "Track One",
            artist = "Artist One",
            album = "Online Album",
            duration = 180_000L,
            sourceType = SongSourceType.ONLINE,
            id = "s-1",
            audioUrl = "https://cdn.example.com/1.mp3"
        )
        val known2 = Song(
            path = "https://cdn.example.com/2.mp3",
            title = "Track Two",
            artist = "Artist Two",
            album = "Online Album",
            duration = 200_000L,
            sourceType = SongSourceType.ONLINE,
            id = "s-2",
            audioUrl = "https://cdn.example.com/2.mp3"
        )

        val resolved = communityRepo.fetchPlaylistSongs(
            playlistId = "pl-123",
            knownSongs = listOf(known1, known2)
        )

        assertEquals(listOf("s-2", "s-1"), resolved.map { it.id })
        assertEquals(1, playlistSongsHits.get())
        assertEquals("Must not refetch 300-row songs catalog when knownSongs cover all IDs", 0, fullCatalogHits.get())
    }

    @Test
    fun `musicDao transactional batch order updates reorder playlists and playlist songs atomically`(): Unit = runBlocking {
        val dao = db.musicDao()

        val p1 = dao.insertPlaylist(PlaylistEntity(name = "Alpha", order = 0))
        val p2 = dao.insertPlaylist(PlaylistEntity(name = "Beta", order = 1))
        val p3 = dao.insertPlaylist(PlaylistEntity(name = "Gamma", order = 2))

        dao.updatePlaylistOrdersBatch(listOf(p3, p1, p2))
        val reorderedPlaylists = dao.getAllPlaylists().first()
        assertEquals(listOf(p3, p1, p2), reorderedPlaylists.map { it.id })

        dao.insertPlaylistSong(
            PlaylistSongEntity(playlistId = p1, songPath = "/a.mp3", title = "A", artist = "X", album = "Al", duration = 1000L, order = 0)
        )
        dao.insertPlaylistSong(
            PlaylistSongEntity(playlistId = p1, songPath = "/b.mp3", title = "B", artist = "X", album = "Al", duration = 1000L, order = 1)
        )
        dao.insertPlaylistSong(
            PlaylistSongEntity(playlistId = p1, songPath = "/c.mp3", title = "C", artist = "X", album = "Al", duration = 1000L, order = 2)
        )

        val inserted = dao.getSongsForPlaylist(p1).first()
        assertEquals(3, inserted.size)
        val reorderedIds = listOf(inserted[2].id, inserted[0].id, inserted[1].id)

        dao.updatePlaylistSongOrdersBatch(reorderedIds)
        val afterBatch = dao.getSongsForPlaylist(p1).first()
        assertEquals(listOf("/c.mp3", "/a.mp3", "/b.mp3"), afterBatch.map { it.songPath })
    }

    @Test
    fun `downloadRegistryStore hasKeyRegistered tracks completed downloads without deleting files`() {
        val backingMap = mutableMapOf<String, String>()
        val backing = object : DownloadRegistryBacking {
            override fun getString(key: String): String? = backingMap[key]
            override fun putString(key: String, value: String) { backingMap[key] = value }
            override fun remove(key: String) { backingMap.remove(key) }
            override fun allEntries(): Map<String, String> = backingMap.toMap()
        }
        val registry = DownloadRegistryStore(backing)
        val musicDir = tempFolder.newFolder("Music")

        val song = Song(
            path = "https://cdn.example.com/midnight.mp3",
            title = "Midnight",
            artist = "Glass",
            album = "Online Album",
            duration = 200_000L,
            sourceType = SongSourceType.ONLINE,
            id = "song-midnight-1",
            audioUrl = "https://cdn.example.com/midnight.mp3"
        )
        val key = DownloadIdentity.buildDownloadKey(song)

        assertFalse(registry.hasKeyRegistered(key))
        val target = registry.resolveTargetFile(musicDir, song, key, "mp3")
        target.writeBytes(ByteArray(1024) { 5 })
        registry.registerCompletedDownload(key, target.absolutePath)

        assertTrue(registry.hasKeyRegistered(key))
        assertNotNull(registry.getExistingFileForKey(key))
        assertTrue(target.exists())
    }

    @Test
    fun `playbackManager preserves paused state across seek when idle`() {
        val manager = MusicPlaybackManager.getInstance(context)
        manager.seekTo(4500L)
        assertFalse(manager.isPlaying.value)
        assertEquals(4500L, manager.currentProgress.value)
    }

    @Test
    fun `onlineMusicRepository coalesces concurrent artist and featured artist fetches into single HTTP call`(): Unit = runBlocking {
        SupabaseConfig.saveCustomConfig("https://unit-test.supabase.co", "unit-test-anon-key", "")

        val artistHits = AtomicInteger(0)
        val jsonMedia = "application/json; charset=utf-8".toMediaType()
        val artistsPayload = """
            [
              {"id":"aaaa1111-1111-1111-1111-111111111111","name":"Featured One","is_featured":true,"featured_order":1},
              {"id":"bbbb2222-2222-2222-2222-222222222222","name":"Regular Two","is_featured":false,"featured_order":2}
            ]
        """.trimIndent()

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                artistHits.incrementAndGet()
                Thread.sleep(50L)
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(artistsPayload.toResponseBody(jsonMedia))
                    .build()
            }
            .build()

        val apiClient = SupabaseApiClient(fakeClient)
        val repo = OnlineMusicRepository(context, apiClient)

        val allDeferred = async { repo.getArtists() }
        val featuredDeferred = async { repo.getFeaturedArtists() }
        val secondAllDeferred = async { repo.getArtists() }

        val allArtists = allDeferred.await()
        val featuredArtists = featuredDeferred.await()
        val secondAll = secondAllDeferred.await()

        assertEquals(2, allArtists.size)
        assertEquals(1, featuredArtists.size)
        assertEquals("Featured One", featuredArtists.first().name)
        assertEquals(2, secondAll.size)
        assertEquals("getArtists and getFeaturedArtists must share one coalesced HTTP request", 1, artistHits.get())

        val warmFeatured = repo.getFeaturedArtists()
        assertEquals(1, warmFeatured.size)
        assertEquals("Warm TTL hit for artists must not issue extra HTTP call", 1, artistHits.get())
    }

    @Test
    fun `cacheManager embedded artwork LRU eviction never deletes Coil cache subdirectory or journal`(): Unit = runBlocking {
        val artDir = com.example.cache.CacheManager.getArtworkCacheDir(context)
        val coilDir = com.example.cache.CacheManager.getCoilArtworkCacheDir(context)
        val coilJournal = java.io.File(coilDir, "journal")
        coilJournal.writeText("coil-journal-sentinel")
        val coilEntry = java.io.File(coilDir, "remote_cover_1.0")
        coilEntry.writeBytes(ByteArray(4096) { 9 })

        // Create 8 x 1 MB .bin files (> 7 MB soft threshold and 8 MB max) with staggered timestamps
        val oneMb = ByteArray(1024 * 1024) { 3 }
        val baseTime = System.currentTimeMillis() - 100_000L
        val binFiles = (0 until 8).map { i ->
            java.io.File(artDir, "art_test_$i.bin").also { f ->
                f.writeBytes(oneMb)
                f.setLastModified(baseTime + i * 1000L)
            }
        }

        com.example.cache.CacheManager.enforceArtworkCacheLimit(context)

        assertTrue("Coil journal inside artwork_cache/coil must remain untouched", coilJournal.exists())
        assertTrue("Coil cache entry inside artwork_cache/coil must remain untouched", coilEntry.exists())

        val remainingBins = binFiles.filter { it.exists() }
        val remainingBytes = remainingBins.sumOf { it.length() }
        assertTrue(
            "Embedded .bin cache should rotate down to <= target watermark",
            remainingBytes <= com.example.cache.CacheManager.ARTWORK_CACHE_TARGET_WATERMARK_BYTES
        )
        assertFalse("Oldest .bin file should be evicted first", binFiles.first().exists())
        assertTrue("Newest .bin file should be retained", binFiles.last().exists())

        com.example.cache.CacheManager.clearArtworkCache(context)
    }

    @Test
    fun `communityPlaylistRepository caches discovered table name to avoid repeated 404 probes`(): Unit = runBlocking {
        SupabaseConfig.saveCustomConfig("https://unit-test.supabase.co", "unit-test-anon-key", "")

        val playlistsTable404Hits = AtomicInteger(0)
        val publicPlaylistsHits = AtomicInteger(0)
        val jsonMedia = "application/json; charset=utf-8".toMediaType()

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                if (url.contains("/rest/v1/playlists?")) {
                    playlistsTable404Hits.incrementAndGet()
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(404)
                        .message("Not Found")
                        .body("""{"message":"relation public.playlists does not exist"}""".toResponseBody(jsonMedia))
                        .build()
                } else {
                    publicPlaylistsHits.incrementAndGet()
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("""[{"id":"pl-1","title":"Chill Mix","is_published":true}]""".toResponseBody(jsonMedia))
                        .build()
                }
            }
            .build()

        val apiClient = SupabaseApiClient(fakeClient)
        val repo = CommunityPlaylistRepository(context, apiClient)

        val firstFetch = repo.fetchPublicPlaylists()
        val secondFetch = repo.fetchPublicPlaylists()

        assertEquals(1, firstFetch.size)
        assertEquals(1, secondFetch.size)
        assertEquals("playlists 404 probe should happen only once", 1, playlistsTable404Hits.get())
        assertEquals("Both fetches should resolve via public_playlists", 2, publicPlaylistsHits.get())
    }

    @Test
    fun `musicDatabase declares performance indices on favorites playback_history and song_overrides`() {
        val sqliteDb = db.openHelper.writableDatabase
        val indexNames = mutableSetOf<String>()
        listOf("favorites", "playback_history", "song_overrides").forEach { table ->
            sqliteDb.query("PRAGMA index_list(`$table`)").use { cursor ->
                val nameCol = cursor.getColumnIndexOrThrow("name")
                while (cursor.moveToNext()) {
                    indexNames.add(cursor.getString(nameCol))
                }
            }
        }
        assertTrue("Missing index_favorites_addedAt: $indexNames", "index_favorites_addedAt" in indexNames)
        assertTrue("Missing index_playback_history_lastPlayed: $indexNames", "index_playback_history_lastPlayed" in indexNames)
        assertTrue("Missing index_playback_history_playCount: $indexNames", "index_playback_history_playCount" in indexNames)
        assertTrue("Missing index_song_overrides_filePath: $indexNames", "index_song_overrides_filePath" in indexNames)
    }
}
