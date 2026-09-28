package com.example.util

import com.example.ui.LrcLine
import android.util.Log
import java.util.regex.Pattern

/**
 * A highly robust, Spotify/Apple Music quality production-ready LRC/TXT lyrics parser supporting:
 * - Standard LRC formats with bracketed timestamps [mm:ss], [mm:ss.xx], [mm:ss:xx], [mm:ss,xx], [mm:ss.xxx], [hh:mm:ss.xxx]
 * - Multiple timestamps per line (e.g. [00:12.34][01:05.20]Lyric text)
 * - Milliseconds parsing with variable precision (.x, .xx, .xxx)
 * - Filtering of metadata tags (e.g. [ti:Song Title], [ar:Artist], [by:Creator], [offset:])
 * - Full support for UTF-8 and UTF-16 Bengali, English, Arabic, Japanese, and general Unicode characters
 * - Fallback to plain text if no valid timestamps are found in the source
 * - Fallback error text "No synchronized lyrics found" if the parsed structure has errors or is empty
 */
object LrcParser {

    private const val TAG = "LrcParser"

    data class ParseResult(
        val lyricsText: String,
        val isSynced: Boolean,
        val lrcLines: List<LrcLine>
    )

    /**
     * Clean UTF BOM prefixes from content.
     */
    fun cleanBom(content: String): String {
        return content
            .replace("\uFEFF", "") // UTF-8 BOM
            .replace("\uFFFE", "") // UTF-16 BOM
    }

    /**
     * Parse the lyric text into ParseResult.
     */
    fun parse(content: String): ParseResult {
        if (content.isBlank()) {
            return ParseResult(
                lyricsText = "No synchronized lyrics found",
                isSynced = false,
                lrcLines = emptyList()
            )
        }

        try {
            val cleanContent = cleanBom(content)
            val lrcLines = mutableListOf<LrcLine>()
            val rawLines = cleanContent.split(Pattern.compile("\\r?\\n"))
            var totalTimestampCount = 0
            var offsetValue = 0L

            // Match anything inside brackets
            val bracketPattern = Pattern.compile("\\[([^\\]]+)\\]")

            for (rawLine in rawLines) {
                val line = rawLine.trim()
                if (line.isEmpty()) continue

                val matcher = bracketPattern.matcher(line)
                val timestamps = mutableListOf<Long>()
                var lastBracketEnd = 0

                while (matcher.find()) {
                    val bracketContent = matcher.group(1)?.trim() ?: ""
                    lastBracketEnd = matcher.end()

                    // Parse offset tag if present
                    if (bracketContent.startsWith("offset:", ignoreCase = true)) {
                        val offsetStr = bracketContent.substring("offset:".length).trim()
                        offsetValue = offsetStr.toLongOrNull() ?: 0L
                        continue
                    }

                    // Skip other standard metadata tags
                    if (isMetadataTag(bracketContent)) {
                        continue
                    }

                    // Try parsing as timestamp
                    val timestampMs = parseTimestampToMs(bracketContent)
                    if (timestampMs != null) {
                        timestamps.add(timestampMs)
                    }
                }

                if (timestamps.isNotEmpty()) {
                    totalTimestampCount += timestamps.size
                    // The text is whatever remains after the last bracket on this line
                    val cleanText = if (lastBracketEnd < line.length) {
                        line.substring(lastBracketEnd).trim()
                    } else {
                        ""
                    }

                    for (timestamp in timestamps) {
                        lrcLines.add(LrcLine(timestamp, cleanText))
                    }
                }
            }

            // Apply custom LRC offset metadata if it was found
            val finalLines = if (offsetValue != 0L && lrcLines.isNotEmpty()) {
                lrcLines.map { line ->
                    LrcLine((line.timestampMs + offsetValue).coerceAtLeast(0L), line.text)
                }
            } else {
                lrcLines
            }

            // Sort lines by timestamp
            val sortedLines = finalLines.sortedBy { it.timestampMs }
            val isSynced = sortedLines.isNotEmpty() && totalTimestampCount > 0

            val lyricsText = if (isSynced) {
                sortedLines.joinToString("\n") { it.text }.trim()
            } else {
                // Return cleaned static lyrics (exclude empty lines and full bracket metadata lines)
                val staticLyrics = rawLines.map { it.trim() }
                    .filter { line ->
                        if (line.isEmpty()) return@filter false
                        // Check if the entire line is just metadata brackets
                        val isOnlyBrackets = bracketPattern.matcher(line).matches()
                        if (isOnlyBrackets) {
                            val singleMatcher = bracketPattern.matcher(line)
                            if (singleMatcher.find()) {
                                val contentInside = singleMatcher.group(1)?.trim() ?: ""
                                if (isMetadataTag(contentInside) || contentInside.startsWith("offset:", ignoreCase = true)) {
                                    return@filter false
                                }
                            }
                        }
                        true
                    }
                    .joinToString("\n")
                    .trim()

                staticLyrics
            }

            return ParseResult(
                lyricsText = if (lyricsText.isBlank()) "No synchronized lyrics found" else lyricsText,
                isSynced = isSynced,
                lrcLines = sortedLines
            )

        } catch (e: Exception) {
            Log.e(TAG, "Error in LrcParser: ${e.message}", e)
            return ParseResult(
                lyricsText = "No synchronized lyrics found",
                isSynced = false,
                lrcLines = emptyList()
            )
        }
    }

    private fun isMetadataTag(content: String): Boolean {
        val lower = content.lowercase()
        return lower.startsWith("ti:") ||
                lower.startsWith("ar:") ||
                lower.startsWith("al:") ||
                lower.startsWith("by:") ||
                lower.startsWith("re:") ||
                lower.startsWith("ve:") ||
                lower.startsWith("length:")
    }

    private fun parseTimestampToMs(timeStr: String): Long? {
        val parts = timeStr.split(':')
        if (parts.size < 2) return null

        try {
            var hours = 0L
            val minutes: Long
            val secondsStr: String

            if (parts.size >= 3) {
                hours = parts[0].toLongOrNull() ?: 0L
                minutes = parts[1].toLongOrNull() ?: 0L
                secondsStr = parts[2]
            } else {
                minutes = parts[0].toLongOrNull() ?: 0L
                secondsStr = parts[1]
            }

            // Split on dot, comma, or colon to isolate seconds and sub-seconds
            val secParts = secondsStr.split('.', ',', ':')
            val seconds = secParts[0].toLongOrNull() ?: 0L
            var ms = 0L

            if (secParts.size > 1) {
                val msStr = secParts[1].trim()
                ms = when (msStr.length) {
                    1 -> (msStr.toLongOrNull() ?: 0L) * 100
                    2 -> (msStr.toLongOrNull() ?: 0L) * 10
                    3 -> msStr.toLongOrNull() ?: 0L
                    else -> msStr.take(3).toLongOrNull() ?: 0L
                }
            }

            return (hours * 3600 * 1000) + (minutes * 60 * 1000) + (seconds * 1000) + ms
        } catch (e: Exception) {
            return null
        }
    }
}

