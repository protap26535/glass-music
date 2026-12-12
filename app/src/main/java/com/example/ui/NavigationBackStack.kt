package com.example.ui

/**
 * Pure, deterministic navigation back stack for Glass Music.
 *
 * Keeps [ROOT_ROUTE] ("home") anchored at index 0, preserves actual screen navigation
 * history, and prevents duplicate consecutive entries or cyclic navigation loops.
 */
class NavigationBackStack(
    initialRoute: String = ROOT_ROUTE
) {
    private val stack = ArrayDeque<String>().apply {
        addLast(ROOT_ROUTE)
        val normalized = initialRoute.trim()
        if (normalized.isNotEmpty() && normalized != ROOT_ROUTE) {
            addLast(normalized)
        }
    }

    val current: String
        get() = stack.last()

    val canGoBack: Boolean
        get() = stack.size > 1

    fun asList(): List<String> = stack.toList()

    fun navigateTo(route: String): Boolean {
        val target = route.trim()
        if (target.isEmpty() || target == current) return false

        if (target == ROOT_ROUTE) {
            stack.clear()
            stack.addLast(ROOT_ROUTE)
            return true
        }

        // Remove any prior occurrence above root to avoid duplicate entries and loops
        val iterator = stack.iterator()
        var isRoot = true
        while (iterator.hasNext()) {
            val item = iterator.next()
            if (isRoot) {
                isRoot = false
                continue
            }
            if (item == target) {
                iterator.remove()
            }
        }
        stack.addLast(target)
        return true
    }

    fun pop(): Boolean {
        if (stack.size <= 1) return false
        stack.removeLast()
        return true
    }

    fun removeRoute(route: String): Boolean {
        val target = route.trim()
        if (target.isEmpty() || target == ROOT_ROUTE) return false
        var removed = false
        val iterator = stack.iterator()
        var isRoot = true
        while (iterator.hasNext()) {
            val item = iterator.next()
            if (isRoot) {
                isRoot = false
                continue
            }
            if (item == target) {
                iterator.remove()
                removed = true
            }
        }
        if (stack.isEmpty()) {
            stack.addLast(ROOT_ROUTE)
        }
        return removed
    }

    fun resetToRoot() {
        stack.clear()
        stack.addLast(ROOT_ROUTE)
    }

    companion object {
        const val ROOT_ROUTE = "home"
    }
}

/**
 * Tracks double-back-to-exit timing on the root Home screen.
 */
class DoubleBackExitTracker(
    private val windowMs: Long = EXIT_CONFIRM_WINDOW_MS,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    private var lastBackPressAtMs: Long? = null

    fun onBackPressed(): Boolean {
        val now = nowMs()
        val prev = lastBackPressAtMs
        return if (prev != null && (now - prev) in 0L..windowMs) {
            lastBackPressAtMs = null
            true
        } else {
            lastBackPressAtMs = now
            false
        }
    }

    fun isArmed(): Boolean {
        val prev = lastBackPressAtMs ?: return false
        return (nowMs() - prev) in 0L..windowMs
    }

    fun reset() {
        lastBackPressAtMs = null
    }

    companion object {
        const val EXIT_CONFIRM_WINDOW_MS = 2000L
    }
}
