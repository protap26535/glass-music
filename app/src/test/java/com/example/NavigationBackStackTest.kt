package com.example

import com.example.ui.DoubleBackExitTracker
import com.example.ui.NavigationBackStack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationBackStackTest {

    @Test
    fun `initial state starts at home and cannot pop past root`() {
        val backStack = NavigationBackStack()

        assertEquals(NavigationBackStack.ROOT_ROUTE, backStack.current)
        assertFalse(backStack.canGoBack)
        assertEquals(listOf("home"), backStack.asList())
        assertFalse(backStack.pop())
        assertEquals("home", backStack.current)
    }

    @Test
    fun `navigating through screens records history and pops in reverse order`() {
        val backStack = NavigationBackStack()

        assertTrue(backStack.navigateTo("settings"))
        assertTrue(backStack.navigateTo("hidden_songs"))
        assertEquals(listOf("home", "settings", "hidden_songs"), backStack.asList())
        assertEquals("hidden_songs", backStack.current)
        assertTrue(backStack.canGoBack)

        assertTrue(backStack.pop())
        assertEquals("settings", backStack.current)

        assertTrue(backStack.pop())
        assertEquals("home", backStack.current)
        assertFalse(backStack.canGoBack)
        assertFalse(backStack.pop())
    }

    @Test
    fun `navigating to current or blank screen is ignored without duplicates`() {
        val backStack = NavigationBackStack()
        assertFalse(backStack.navigateTo("home"))
        assertFalse(backStack.navigateTo(""))
        assertFalse(backStack.navigateTo("   "))

        assertTrue(backStack.navigateTo("songs"))
        assertFalse(backStack.navigateTo("songs"))
        assertEquals(listOf("home", "songs"), backStack.asList())
    }

    @Test
    fun `revisiting a previous screen deduplicates history and prevents navigation loops`() {
        val backStack = NavigationBackStack()

        backStack.navigateTo("songs")
        backStack.navigateTo("albums")
        backStack.navigateTo("artists")
        // Revisit "songs" — should promote to top instead of creating [home, songs, albums, artists, songs]
        assertTrue(backStack.navigateTo("songs"))
        assertEquals(listOf("home", "albums", "artists", "songs"), backStack.asList())

        // Popping never hits "songs" twice or loops between albums/songs
        assertTrue(backStack.pop())
        assertEquals("artists", backStack.current)
        assertTrue(backStack.pop())
        assertEquals("albums", backStack.current)
        assertTrue(backStack.pop())
        assertEquals("home", backStack.current)
        assertFalse(backStack.pop())
    }

    @Test
    fun `navigating to home resets stack to root`() {
        val backStack = NavigationBackStack()
        backStack.navigateTo("songs")
        backStack.navigateTo("playlists")

        assertTrue(backStack.navigateTo("home"))
        assertEquals("home", backStack.current)
        assertEquals(listOf("home"), backStack.asList())
        assertFalse(backStack.canGoBack)
    }

    @Test
    fun `double back exit tracker confirms exit within 2 seconds and cancels after timeout`() {
        var nowMs = 1_000L
        val tracker = DoubleBackExitTracker(windowMs = 2_000L) { nowMs }

        // First back press on Home arms exit without exiting
        assertFalse(tracker.onBackPressed())
        assertTrue(tracker.isArmed())

        // Press again after 1.5s -> confirms exit
        nowMs = 2_500L
        assertTrue(tracker.onBackPressed())
        assertFalse(tracker.isArmed())

        // New first press -> arms exit
        nowMs = 5_000L
        assertFalse(tracker.onBackPressed())
        assertTrue(tracker.isArmed())

        // Timeout elapsed (> 2000ms) -> cancelled; pressing back again re-arms instead of exiting
        nowMs = 7_001L
        assertFalse(tracker.isArmed())
        assertFalse(tracker.onBackPressed())
        assertTrue(tracker.isArmed())

        // Explicit reset disarms immediately
        tracker.reset()
        assertFalse(tracker.isArmed())
    }
}
