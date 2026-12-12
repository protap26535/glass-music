package com.example.wrapped

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.core.content.FileProvider
import androidx.palette.graphics.Palette
import coil.Coil
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

data class SanitizedPosterHeader(
    val displayTitle: String,
    val listenerLabel: String,
    val brandingFooter: String
)

/**
 * Generates high-resolution 1080x1920 vertical posters across 6 layouts and 4 themes
 * for Glass Music Wrapped, exporting safely via FileProvider + Android Share Sheet.
 *
 * Privacy guarantee: never writes email addresses, Firebase UIDs, or private device
 * paths onto exported posters or captions.
 */
object WrappedShareManager {
    private const val WIDTH = 1080
    private const val HEIGHT = 1920

    fun sanitizeListenerDisplayName(rawName: String?): String {
        val trimmed = rawName?.trim().orEmpty()
        if (trimmed.isBlank()) return "Glass Listener"
        if (trimmed.contains("@")) {
            val prefix = trimmed.substringBefore("@").trim()
            return if (prefix.length in 2..24) prefix else "Glass Listener"
        }
        if (trimmed.length >= 20 && !trimmed.contains(" ")) {
            return "Glass Listener"
        }
        return trimmed.take(28)
    }

    fun buildSanitizedPosterHeader(personal: PersonalWrappedData): SanitizedPosterHeader {
        val listener = sanitizeListenerDisplayName(personal.displayName)
        return SanitizedPosterHeader(
            displayTitle = personal.displayTitle,
            listenerLabel = "$listener's Soundprint",
            brandingFooter = "Glass Music • Wrapped"
        )
    }

    fun buildShareCard(
        personal: PersonalWrappedData,
        posterType: WrappedPosterType,
        theme: WrappedPosterTheme = WrappedPosterTheme.AURORA
    ): WrappedShareCard = WrappedShareCard(
        posterType = posterType,
        theme = theme,
        title = personal.displayTitle,
        subtitle = "${posterType.label} • ${theme.label}",
        caption = formatShareCaption(personal, posterType)
    )

    fun formatShareCaption(personal: PersonalWrappedData, posterType: WrappedPosterType): String {
        val topSong = personal.topSongs.firstOrNull()
        val topArtist = personal.topArtists.firstOrNull()
        return when (posterType) {
            WrappedPosterType.TOP_SONGS -> buildString {
                append("${personal.displayTitle} — Top Songs")
                if (topSong != null) append(" • #1 ${topSong.title} by ${topSong.artistName}")
                append(" • Glass Music")
            }
            WrappedPosterType.TOP_ARTISTS -> buildString {
                append("${personal.displayTitle} — Top Artists")
                if (topArtist != null) append(" • #1 ${topArtist.artistName}")
                append(" • Glass Music")
            }
            WrappedPosterType.PERSONALITY ->
                "${personal.displayTitle}: ${personal.personality.title} • Glass Music"
            WrappedPosterType.PERSONAL_VS_GLOBAL ->
                "${personal.displayTitle}: Me vs. Glass Music Community"
            WrappedPosterType.QUARTERLY_SUMMARY,
            WrappedPosterType.MONTHLY_SUMMARY,
            WrappedPosterType.YEAR_SUMMARY -> buildString {
                append("${personal.displayTitle} on Glass Music")
                if (topSong != null) append(" • Top Track: ${topSong.title}")
            }
        }
    }

    fun formatDurationPretty(ms: Long): String {
        val totalMinutes = (ms / 60_000L).coerceAtLeast(0L)
        val hours = totalMinutes / 60L
        val mins = totalMinutes % 60L
        return when {
            hours >= 10L -> String.format(Locale.US, "%,d hrs", hours)
            hours >= 1L -> String.format(Locale.US, "%dh %dm", hours, mins)
            totalMinutes >= 1L -> String.format(Locale.US, "%d mins", totalMinutes)
            else -> String.format(Locale.US, "%d secs", (ms / 1000L).coerceAtLeast(0L))
        }
    }

    suspend fun generateAndSharePoster(
        context: Context,
        recap: WrappedCombinedRecap,
        posterType: WrappedPosterType,
        theme: WrappedPosterTheme = WrappedPosterTheme.AURORA
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val heroUrl = recap.personal.topSongs.firstNotNullOfOrNull { it.artworkUri?.takeIf(String::isNotBlank) }
                ?: recap.personal.topArtists.firstNotNullOfOrNull { it.imageUrl?.takeIf(String::isNotBlank) }
            val heroBitmap = loadBitmapSafely(context, heroUrl)
            val posterBitmap = renderPosterBitmap(recap, posterType, heroBitmap, theme)

            val outDir = File(context.cacheDir, "wrapped_shares").apply { mkdirs() }
            val safeKey = recap.personal.periodKey.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val file = File(
                outDir,
                "glass_wrapped_${safeKey}_${posterType.name.lowercase(Locale.US)}_${theme.name.lowercase(Locale.US)}.png"
            )
            FileOutputStream(file).use { out ->
                posterBitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            if (!posterBitmap.isRecycled) posterBitmap.recycle()

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, formatShareCaption(recap.personal, posterType))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "Share ${recap.personal.displayTitle}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            withContext(Dispatchers.Main) {
                context.startActivity(chooser)
            }
            Result.success(file)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun renderPosterBitmap(
        recap: WrappedCombinedRecap,
        posterType: WrappedPosterType,
        heroBitmap: Bitmap?,
        theme: WrappedPosterTheme = WrappedPosterTheme.AURORA
    ): Bitmap = withContext(Dispatchers.Default) {
        val personal = recap.personal
        val header = buildSanitizedPosterHeader(personal)

        var (primaryColor, accentColor, secondaryColor) = when (theme) {
            WrappedPosterTheme.AURORA -> Triple(Color.rgb(91, 33, 182), Color.rgb(56, 189, 248), Color.rgb(17, 24, 39))
            WrappedPosterTheme.NOIR_NEON -> Triple(Color.rgb(19, 78, 74), Color.rgb(52, 211, 153), Color.rgb(10, 12, 16))
            WrappedPosterTheme.SOLAR_CORAL -> Triple(Color.rgb(159, 18, 57), Color.rgb(251, 146, 60), Color.rgb(24, 14, 18))
            WrappedPosterTheme.CRYSTAL_CYAN -> Triple(Color.rgb(30, 64, 175), Color.rgb(34, 211, 238), Color.rgb(12, 18, 36))
        }

        if (theme == WrappedPosterTheme.AURORA && heroBitmap != null && !heroBitmap.isRecycled) {
            val palette = Palette.from(heroBitmap).maximumColorCount(12).generate()
            primaryColor = palette.getDarkVibrantColor(palette.getVibrantColor(primaryColor))
            accentColor = palette.getLightVibrantColor(palette.getVibrantColor(accentColor))
            secondaryColor = palette.getDarkMutedColor(secondaryColor)
        }

        val darkTop = blendColor(secondaryColor, Color.rgb(8, 10, 16), 0.68f)
        val darkBottom = blendColor(primaryColor, Color.rgb(5, 7, 12), 0.82f)

        val bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
                intArrayOf(darkTop, blendColor(primaryColor, Color.rgb(14, 18, 28), 0.52f), darkBottom),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bgPaint)

        val glowPaint1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                WIDTH * 0.24f, HEIGHT * 0.22f, WIDTH * 0.78f,
                intArrayOf(withAlpha(accentColor, 125), withAlpha(accentColor, 0)),
                null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), glowPaint1)

        val glowPaint2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                WIDTH * 0.82f, HEIGHT * 0.78f, WIDTH * 0.72f,
                intArrayOf(withAlpha(primaryColor, 130), withAlpha(primaryColor, 0)),
                null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), glowPaint2)

        val cardRect = RectF(64f, 88f, WIDTH - 64f, HEIGHT - 88f)
        val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(36, 255, 255, 255) }
        canvas.drawRoundRect(cardRect, 52f, 52f, cardFill)

        val cardBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = Color.argb(65, 255, 255, 255)
        }
        canvas.drawRoundRect(cardRect, 52f, 52f, cardBorder)

        val eyebrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(205, 255, 255, 255)
            textSize = 30f
            letterSpacing = 0.14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 70f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(195, 255, 255, 255)
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(170, 255, 255, 255)
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val itemTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 40f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val itemSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(190, 255, 255, 255)
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }

        val leftX = 124f
        canvas.drawText(header.listenerLabel.uppercase(Locale.US), leftX, 178f, eyebrowPaint)
        canvas.drawText(personal.displayTitle, leftX, 266f, titlePaint)
        canvas.drawText("${posterType.label} • ${theme.label}", leftX, 324f, subtitlePaint)

        val artTop = 382f
        val artSize = 380f
        if (heroBitmap != null && !heroBitmap.isRecycled) {
            val artRect = RectF(leftX, artTop, leftX + artSize, artTop + artSize)
            val saveCount = canvas.save()
            val clipPath = Path().apply { addRoundRect(artRect, 40f, 40f, Path.Direction.CW) }
            canvas.clipPath(clipPath)
            val scaled = Bitmap.createScaledBitmap(heroBitmap, artSize.toInt(), artSize.toInt(), true)
            canvas.drawBitmap(scaled, leftX, artTop, null)
            canvas.restoreToCount(saveCount)
            canvas.drawRoundRect(artRect, 40f, 40f, cardBorder)
        }

        val statsStartY = if (heroBitmap != null) 840f else 430f

        when (posterType) {
            WrappedPosterType.YEAR_SUMMARY,
            WrappedPosterType.QUARTERLY_SUMMARY,
            WrappedPosterType.MONTHLY_SUMMARY -> {
                val topSong = personal.topSongs.firstOrNull()
                val topArtist = personal.topArtists.firstOrNull()
                val topGenre = personal.genres.firstOrNull()

                drawMetricBlock(canvas, leftX, statsStartY, "TOTAL LISTENING", formatDurationPretty(personal.totalListenMs), labelPaint, titlePaint)
                drawMetricBlock(canvas, leftX + 440f, statsStartY, "QUALIFIED PLAYS", "${personal.totalQualifiedPlays}", labelPaint, titlePaint)

                var y = statsStartY + 210f
                if (topSong != null) {
                    drawMetricLine(canvas, leftX, y, "#1 TOP SONG", "${topSong.title} — ${topSong.artistName}", labelPaint, itemTitlePaint)
                    y += 145f
                }
                if (topArtist != null) {
                    drawMetricLine(canvas, leftX, y, "#1 TOP ARTIST", topArtist.artistName, labelPaint, itemTitlePaint)
                    y += 145f
                }
                if (topGenre != null) {
                    drawMetricLine(canvas, leftX, y, "TOP GENRE", "${topGenre.genre} (${topGenre.percentage.toInt()}%)", labelPaint, itemTitlePaint)
                    y += 145f
                }
                drawMetricLine(canvas, leftX, y, "PERSONALITY", personal.personality.title, labelPaint, itemTitlePaint)
            }

            WrappedPosterType.TOP_SONGS -> {
                canvas.drawText("YOUR TOP TRACKS", leftX, statsStartY, labelPaint)
                var y = statsStartY + 72f
                personal.topSongs.take(5).forEach { s ->
                    drawRankRow(
                        canvas = canvas,
                        x = leftX,
                        y = y,
                        rank = s.rank,
                        primary = truncate(s.title, 26),
                        secondary = "${truncate(s.artistName, 22)} • ${s.playCount} plays",
                        accentColor = accentColor,
                        titlePaint = itemTitlePaint,
                        subPaint = itemSubPaint
                    )
                    y += 150f
                }
            }

            WrappedPosterType.TOP_ARTISTS -> {
                canvas.drawText("YOUR TOP ARTISTS", leftX, statsStartY, labelPaint)
                var y = statsStartY + 72f
                personal.topArtists.take(5).forEach { a ->
                    drawRankRow(
                        canvas = canvas,
                        x = leftX,
                        y = y,
                        rank = a.rank,
                        primary = truncate(a.artistName, 24),
                        secondary = "${formatDurationPretty(a.listenMs)} • ${a.playCount} plays",
                        accentColor = accentColor,
                        titlePaint = itemTitlePaint,
                        subPaint = itemSubPaint
                    )
                    y += 150f
                }
            }

            WrappedPosterType.PERSONALITY -> {
                drawMetricBlock(canvas, leftX, statsStartY, "LISTENING ARCHETYPE", personal.personality.title, labelPaint, titlePaint)
                var y = statsStartY + 180f
                wrapText(personal.personality.subtitle, 34).take(4).forEach { line ->
                    canvas.drawText(line, leftX, y, subtitlePaint)
                    y += 48f
                }
                y += 60f
                drawMetricLine(canvas, leftX, y, "HIGHLIGHT", personal.personality.reason, labelPaint, itemTitlePaint)
                y += 145f
                drawMetricLine(
                    canvas,
                    leftX,
                    y,
                    "DAY / NIGHT BALANCE",
                    "Day ${personal.habits.dayRatioPercent.toInt()}% • Night ${personal.habits.nightRatioPercent.toInt()}%",
                    labelPaint,
                    itemTitlePaint
                )
            }

            WrappedPosterType.PERSONAL_VS_GLOBAL -> {
                val cmp = WrappedAnalyticsCalculator.computePersonalVsGlobalComparison(personal, recap.global)
                val gTopSong = recap.global?.topSongs?.firstOrNull()
                val gTopArtist = recap.global?.topArtists?.firstOrNull()
                drawMetricBlock(canvas, leftX, statsStartY, "YOUR LISTENING", formatDurationPretty(personal.totalListenMs), labelPaint, titlePaint)
                drawMetricBlock(
                    canvas,
                    leftX + 440f,
                    statsStartY,
                    "COMMUNITY RATIO",
                    cmp?.userVsCommunityAverageMultiplier?.let { "${it}x avg" } ?: "${personal.discoveryCount} finds",
                    labelPaint,
                    titlePaint
                )
                var y = statsStartY + 210f
                drawMetricLine(
                    canvas,
                    leftX,
                    y,
                    "YOUR #1 VS GLOBAL #1 SONG",
                    "${personal.topSongs.firstOrNull()?.title ?: "—"} vs ${gTopSong?.title ?: "—"}",
                    labelPaint,
                    itemTitlePaint
                )
                y += 145f
                drawMetricLine(
                    canvas,
                    leftX,
                    y,
                    "YOUR #1 VS GLOBAL #1 ARTIST",
                    "${personal.topArtists.firstOrNull()?.artistName ?: "—"} vs ${gTopArtist?.artistName ?: "—"}",
                    labelPaint,
                    itemTitlePaint
                )
                y += 145f
                if (cmp != null) {
                    wrapText(cmp.summaryLine, 34).take(3).forEach { line ->
                        canvas.drawText(line, leftX, y, subtitlePaint)
                        y += 48f
                    }
                }
            }
        }

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, 255, 255, 255)
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(header.brandingFooter, leftX, HEIGHT - 144f, footerPaint)

        bmp
    }

    private fun drawMetricBlock(canvas: Canvas, x: Float, y: Float, label: String, value: String, labelPaint: Paint, valuePaint: Paint) {
        canvas.drawText(label, x, y, labelPaint)
        canvas.drawText(truncate(value, 18), x, y + 72f, valuePaint)
    }

    private fun drawMetricLine(canvas: Canvas, x: Float, y: Float, label: String, value: String, labelPaint: Paint, valuePaint: Paint) {
        canvas.drawText(label, x, y, labelPaint)
        canvas.drawText(truncate(value, 34), x, y + 52f, valuePaint)
    }

    private fun drawRankRow(
        canvas: Canvas,
        x: Float,
        y: Float,
        rank: Int,
        primary: String,
        secondary: String,
        accentColor: Int,
        titlePaint: Paint,
        subPaint: Paint
    ) {
        val rankPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = 48f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("#$rank", x, y + 12f, rankPaint)
        canvas.drawText(primary, x + 98f, y, titlePaint)
        canvas.drawText(secondary, x + 98f, y + 44f, subPaint)
    }

    private suspend fun loadBitmapSafely(context: Context, artworkUri: String?): Bitmap? {
        if (artworkUri.isNullOrBlank()) return null
        return try {
            val loader = Coil.imageLoader(context)
            val request = ImageRequest.Builder(context)
                .data(artworkUri)
                .size(512, 512)
                .allowHardware(false)
                .build()
            val result = loader.execute(request)
            (result.drawable as? BitmapDrawable)?.bitmap
        } catch (_: Throwable) {
            null
        }
    }

    private fun truncate(text: String, maxLen: Int): String {
        val t = text.trim()
        return if (t.length <= maxLen) t else t.take(maxLen - 1) + "…"
    }

    private fun wrapText(text: String, maxCharsPerLine: Int): List<String> {
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (w in words) {
            if (current.isEmpty()) current.append(w)
            else if (current.length + 1 + w.length <= maxCharsPerLine) current.append(' ').append(w)
            else {
                lines.add(current.toString())
                current = StringBuilder(w)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }

    private fun blendColor(c1: Int, c2: Int, ratio: Float): Int {
        val inv = 1f - ratio
        val r = (Color.red(c1) * inv + Color.red(c2) * ratio).toInt().coerceIn(0, 255)
        val g = (Color.green(c1) * inv + Color.green(c2) * ratio).toInt().coerceIn(0, 255)
        val b = (Color.blue(c1) * inv + Color.blue(c2) * ratio).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    suspend fun saveCapturedPosterToGallery(
        context: Context,
        capturedBitmap: Bitmap,
        periodKey: String
    ): Result<String> = withContext(Dispatchers.IO) {
        var exportBitmap: Bitmap? = null
        try {
            exportBitmap = prepareHighResExportBitmap(capturedBitmap)
            val safeKey = periodKey.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "2026" }
            val fileName = "GlassMusic_Wrapped_${safeKey}_${System.currentTimeMillis()}.png"

            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(
                        android.provider.MediaStore.Images.Media.RELATIVE_PATH,
                        "${android.os.Environment.DIRECTORY_PICTURES}/Glass Music"
                    )
                    put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val collection = android.provider.MediaStore.Images.Media.getContentUri(
                    android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY
                )
                val uri = resolver.insert(collection, values)
                    ?: return@withContext Result.failure(IllegalStateException("Could not create MediaStore entry"))

                try {
                    resolver.openOutputStream(uri)?.use { stream ->
                        if (!exportBitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                            throw IllegalStateException("Failed to encode recap PNG")
                        }
                    } ?: throw IllegalStateException("Unable to open gallery output stream")

                    values.clear()
                    values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (writeErr: Throwable) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw writeErr
                }
                Result.success("Saved to Pictures/Glass Music")
            } else {
                val picturesDir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES)
                    ?: File(context.cacheDir, "wrapped_downloads")
                val targetDir = File(picturesDir, "Glass Music").apply { mkdirs() }
                val outFile = File(targetDir, fileName)
                FileOutputStream(outFile).use { stream ->
                    if (!exportBitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                        throw IllegalStateException("Failed to encode recap PNG")
                    }
                }
                android.media.MediaScannerConnection.scanFile(
                    context,
                    arrayOf(outFile.absolutePath),
                    arrayOf("image/png"),
                    null
                )
                Result.success("Saved to Pictures/Glass Music")
            }
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            if (exportBitmap != null && exportBitmap !== capturedBitmap && !exportBitmap.isRecycled) {
                exportBitmap.recycle()
            }
        }
    }

    suspend fun shareCapturedPosterBitmap(
        context: Context,
        capturedBitmap: Bitmap,
        personal: PersonalWrappedData
    ): Result<File> = withContext(Dispatchers.IO) {
        var exportBitmap: Bitmap? = null
        try {
            exportBitmap = prepareHighResExportBitmap(capturedBitmap)
            val outDir = File(context.cacheDir, "wrapped_shares").apply { mkdirs() }
            val safeKey = personal.periodKey.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "2026" }
            val file = File(outDir, "glass_music_wrapped_final_$safeKey.png")
            FileOutputStream(file).use { out ->
                if (!exportBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw IllegalStateException("Failed to encode recap PNG")
                }
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, formatShareCaption(personal, WrappedPosterType.YEAR_SUMMARY))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "Share ${personal.displayTitle}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            withContext(Dispatchers.Main) {
                context.startActivity(chooser)
            }
            Result.success(file)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            if (exportBitmap != null && exportBitmap !== capturedBitmap && !exportBitmap.isRecycled) {
                exportBitmap.recycle()
            }
        }
    }

    private fun prepareHighResExportBitmap(source: Bitmap): Bitmap {
        val softwareSource = if (source.config == Bitmap.Config.ARGB_8888) {
            source
        } else {
            source.copy(Bitmap.Config.ARGB_8888, false)
        }
        val minWidth = 1080
        if (softwareSource.width >= minWidth || softwareSource.width <= 0 || softwareSource.height <= 0) {
            return softwareSource
        }
        val targetHeight = ((softwareSource.height.toFloat() / softwareSource.width.toFloat()) * minWidth)
            .toInt()
            .coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(softwareSource, minWidth, targetHeight, true)
        if (softwareSource !== source && !softwareSource.isRecycled) {
            softwareSource.recycle()
        }
        return scaled
    }

    /**
     * Renders a standalone 1080x1920 Spotify Wrapped-inspired recap poster with textured black canvas,
     * coarse psychedelic RGB rainbow waves, top-center #1 song album artwork, salmon/coral (#F08080)
     * two-column Top 5 Artists/Songs, Minutes Listened, Top Genre, and Glass Music branding.
     */
    suspend fun renderSpotifyWrappedPosterBitmap(
        context: Context,
        personal: PersonalWrappedData
    ): Bitmap {
        val heroUrl = personal.topSongs.firstNotNullOfOrNull { it.artworkUri?.takeIf(String::isNotBlank) }
            ?: personal.topArtists.firstNotNullOfOrNull { it.imageUrl?.takeIf(String::isNotBlank) }
        val heroBitmap = loadBitmapSafelyHighRes(context, heroUrl)

        return withContext(Dispatchers.Default) {
            val baseOutfit = runCatching {
                androidx.core.content.res.ResourcesCompat.getFont(context, com.example.R.font.outfit)
            }.getOrNull() ?: Typeface.DEFAULT
            val baseDmSans = runCatching {
                androidx.core.content.res.ResourcesCompat.getFont(context, com.example.R.font.dm_sans)
            }.getOrNull() ?: Typeface.DEFAULT

            fun outfitWeight(weight: Int): Typeface =
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    Typeface.create(baseOutfit, weight, false)
                } else {
                    Typeface.create(baseOutfit, Typeface.BOLD)
                }

            fun dmSansWeight(weight: Int): Typeface =
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    Typeface.create(baseDmSans, weight, false)
                } else {
                    Typeface.create(baseDmSans, Typeface.NORMAL)
                }

            val coralSalmon = Color.rgb(240, 128, 128) // #F08080
            val coralMuted = Color.argb(232, 236, 134, 130)
            val matteBlack = Color.rgb(9, 9, 11)

            val bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(matteBlack)

            // 1. Psychedelic RGB rainbow spectral sweeps across upper poster half
            val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            val wavePath = Path()

            // Sweeping main multi-band rainbow arch curving diagonally behind top-center artwork
            wavePath.reset()
            wavePath.moveTo(-260f, 110f)
            wavePath.cubicTo(140f, -20f, 640f, 50f, 1280f, 340f)
            wavePath.lineTo(1320f, 820f)
            wavePath.cubicTo(820f, 1020f, 220f, 990f, -260f, 690f)
            wavePath.close()
            wavePaint.shader = LinearGradient(
                -60f, 160f, 1020f, 820f,
                intArrayOf(
                    Color.argb(230, 255, 28, 16),
                    Color.argb(240, 32, 255, 62),
                    Color.argb(245, 0, 212, 255),
                    Color.argb(235, 36, 72, 255),
                    Color.argb(215, 240, 42, 74)
                ),
                floatArrayOf(0.06f, 0.28f, 0.52f, 0.74f, 0.96f),
                Shader.TileMode.CLAMP
            )
            wavePaint.maskFilter = android.graphics.BlurMaskFilter(76f, android.graphics.BlurMaskFilter.Blur.NORMAL)
            canvas.drawPath(wavePath, wavePaint)

            // Upper-left layered spectral ribbon fold (red -> neon green -> cobalt)
            wavePath.reset()
            wavePath.moveTo(-180f, 20f)
            wavePath.cubicTo(180f, 60f, 440f, 220f, 310f, 410f)
            wavePath.cubicTo(130f, 450f, -90f, 320f, -220f, 210f)
            wavePath.close()
            wavePaint.shader = LinearGradient(
                -80f, 40f, 340f, 390f,
                intArrayOf(
                    Color.argb(235, 255, 42, 24),
                    Color.argb(242, 26, 248, 72),
                    Color.argb(235, 18, 128, 255)
                ),
                null,
                Shader.TileMode.CLAMP
            )
            wavePaint.maskFilter = android.graphics.BlurMaskFilter(62f, android.graphics.BlurMaskFilter.Blur.NORMAL)
            canvas.drawPath(wavePath, wavePaint)

            // Lower-right cradling rainbow wave arcing beneath artwork
            wavePath.reset()
            wavePath.moveTo(40f, 790f)
            wavePath.cubicTo(390f, 920f, 840f, 720f, 1220f, 290f)
            wavePath.lineTo(1260f, 660f)
            wavePath.cubicTo(920f, 980f, 440f, 1050f, -60f, 930f)
            wavePath.close()
            wavePaint.shader = LinearGradient(
                140f, 910f, 1060f, 450f,
                intArrayOf(
                    Color.argb(238, 32, 255, 62),
                    Color.argb(242, 0, 214, 255),
                    Color.argb(232, 52, 74, 255),
                    Color.argb(218, 255, 52, 30)
                ),
                null,
                Shader.TileMode.CLAMP
            )
            wavePaint.maskFilter = android.graphics.BlurMaskFilter(68f, android.graphics.BlurMaskFilter.Blur.NORMAL)
            canvas.drawPath(wavePath, wavePaint)

            // 2. Coarse psychedelic stipple / analog grain overlay across waves and matte canvas
            val waveGrainBitmap = buildDeterministicGrainTile(size = 240, heavyStipple = true)
            val waveGrainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.BitmapShader(
                    waveGrainBitmap,
                    Shader.TileMode.REPEAT,
                    Shader.TileMode.REPEAT
                )
            }
            canvas.drawRect(0f, 0f, WIDTH.toFloat(), 1120f, waveGrainPaint)

            // Soft vignette fade melting rainbow bottom into matte textured charcoal
            val fadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 780f, 0f, 1090f,
                    intArrayOf(Color.TRANSPARENT, Color.argb(225, 9, 9, 11), matteBlack),
                    floatArrayOf(0f, 0.68f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 770f, WIDTH.toFloat(), 1100f, fadePaint)

            val fullPosterGrain = buildDeterministicGrainTile(size = 220, heavyStipple = false)
            val fullGrainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.BitmapShader(
                    fullPosterGrain,
                    Shader.TileMode.REPEAT,
                    Shader.TileMode.REPEAT
                )
            }
            canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), fullGrainPaint)

            // 3. Prominent Top-Center Square Album Cover
            val artSize = 548f
            val artLeft = (WIDTH - artSize) * 0.5f
            val artTop = 316f
            val artRect = RectF(artLeft, artTop, artLeft + artSize, artTop + artSize)
            val artCorner = 38f

            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(18, 18, 22)
                setShadowLayer(44f, 0f, 20f, Color.argb(185, 0, 0, 0))
            }
            canvas.drawRoundRect(artRect, artCorner, artCorner, shadowPaint)

            val artSave = canvas.save()
            val artClip = Path().apply { addRoundRect(artRect, artCorner, artCorner, Path.Direction.CW) }
            canvas.clipPath(artClip)
            if (heroBitmap != null && !heroBitmap.isRecycled) {
                val scaledArt = Bitmap.createScaledBitmap(heroBitmap, artSize.toInt(), artSize.toInt(), true)
                canvas.drawBitmap(scaledArt, artLeft, artTop, null)
                if (scaledArt !== heroBitmap && !scaledArt.isRecycled) scaledArt.recycle()
            } else {
                val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(22, 22, 26) }
                canvas.drawRect(artRect, fallbackPaint)
                val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = coralSalmon
                    textSize = 140f
                    textAlign = Paint.Align.CENTER
                    typeface = outfitWeight(800)
                }
                canvas.drawText("♪", artRect.centerX(), artRect.centerY() + 48f, notePaint)
            }
            canvas.restoreToCount(artSave)

            val artBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f
                color = Color.argb(78, 255, 255, 255)
            }
            canvas.drawRoundRect(artRect, artCorner, artCorner, artBorderPaint)

            // 4. Two-Column Salmon/Coral Statistics Section
            val colLeftX = 104f
            val colRightX = 564f
            val colMaxWidth = 418f

            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = coralMuted
                textSize = 31f
                typeface = dmSansWeight(500)
            }
            val rankTextPaint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = coralSalmon
                textSize = 39f
                typeface = outfitWeight(800)
            }
            val itemTextPaint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = coralSalmon
                textSize = 39f
                typeface = outfitWeight(800)
            }

            canvas.drawText("Top Artists", colLeftX, 1026f, headerPaint)
            canvas.drawText("Top Songs", colRightX, 1026f, headerPaint)

            val top5Artists = personal.topArtists.take(5)
            val top5Songs = personal.topSongs.take(5)

            if (top5Artists.isEmpty()) {
                canvas.drawText("—", colLeftX, 1090f, itemTextPaint)
            } else {
                top5Artists.forEachIndexed { i, artist ->
                    val rowY = 1088f + i * 56f
                    canvas.drawText("${artist.rank}", colLeftX, rowY, rankTextPaint)
                    val ellipsized = android.text.TextUtils.ellipsize(
                        artist.artistName,
                        itemTextPaint,
                        colMaxWidth - 42f,
                        android.text.TextUtils.TruncateAt.END
                    ).toString()
                    canvas.drawText(ellipsized, colLeftX + 42f, rowY, itemTextPaint)
                }
            }

            if (top5Songs.isEmpty()) {
                canvas.drawText("—", colRightX, 1090f, itemTextPaint)
            } else {
                top5Songs.forEachIndexed { i, song ->
                    val rowY = 1088f + i * 56f
                    canvas.drawText("${song.rank}", colRightX, rowY, rankTextPaint)
                    val ellipsized = android.text.TextUtils.ellipsize(
                        song.title,
                        itemTextPaint,
                        colMaxWidth - 42f,
                        android.text.TextUtils.TruncateAt.END
                    ).toString()
                    canvas.drawText(ellipsized, colRightX + 42f, rowY, itemTextPaint)
                }
            }

            // Bottom Two Metrics: Minutes Listened | Top Genre
            canvas.drawText("Minutes Listened", colLeftX, 1468f, headerPaint)
            canvas.drawText("Top Genre", colRightX, 1468f, headerPaint)

            val totalMinutes = (personal.totalListenMs / 60_000L)
                .coerceAtLeast(if (personal.totalListenMs > 0L) 1L else 0L)
            val minutesText = String.format(Locale.US, "%,d", totalMinutes)
            val metricPaint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = coralSalmon
                textSize = 76f
                typeface = outfitWeight(900)
                letterSpacing = -0.02f
            }
            val fitMinutes = android.text.TextUtils.ellipsize(
                minutesText,
                metricPaint,
                colMaxWidth,
                android.text.TextUtils.TruncateAt.END
            ).toString()
            canvas.drawText(fitMinutes, colLeftX, 1554f, metricPaint)

            val rawGenre = personal.genres.firstOrNull()?.genre?.takeIf(String::isNotBlank) ?: "Eclectic"
            val genrePaint = android.text.TextPaint(metricPaint).apply {
                textSize = when {
                    rawGenre.length > 16 -> 52f
                    rawGenre.length > 12 -> 62f
                    else -> 72f
                }
            }
            val fitGenre = android.text.TextUtils.ellipsize(
                rawGenre,
                genrePaint,
                colMaxWidth,
                android.text.TextUtils.TruncateAt.END
            ).toString()
            canvas.drawText(fitGenre, colRightX, 1554f, genrePaint)

            // 5. Minimal Bottom Branding Footer:
            // Clean empty space at bottom-left | Center: GLASS MUSIC / YEAR WRAPPED | Right: GLASSMUSIC

            val centerBrandTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = coralSalmon
                textSize = 27f
                textAlign = Paint.Align.CENTER
                typeface = outfitWeight(800)
                letterSpacing = 0.04f
            }
            val centerBrandSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = coralMuted
                textSize = 22f
                textAlign = Paint.Align.CENTER
                typeface = dmSansWeight(500)
                letterSpacing = 0.05f
            }
            canvas.drawText("GLASS MUSIC", WIDTH * 0.5f, 1748f, centerBrandTitle)
            canvas.drawText("${personal.periodYear} WRAPPED", WIDTH * 0.5f, 1778f, centerBrandSub)

            val rightBrandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = coralSalmon
                textSize = 28f
                textAlign = Paint.Align.RIGHT
                typeface = outfitWeight(800)
                letterSpacing = 0.05f
            }
            canvas.drawText("GLASSMUSIC", WIDTH - 104f, 1762f, rightBrandPaint)

            bmp
        }
    }

    private suspend fun loadBitmapSafelyHighRes(context: Context, artworkUri: String?): Bitmap? {
        if (artworkUri.isNullOrBlank()) return null
        return try {
            val loader = Coil.imageLoader(context)
            val request = ImageRequest.Builder(context)
                .data(artworkUri)
                .size(1024, 1024)
                .allowHardware(false)
                .build()
            val result = loader.execute(request)
            (result.drawable as? BitmapDrawable)?.bitmap
        } catch (_: Throwable) {
            null
        }
    }

    private fun buildDeterministicGrainTile(size: Int, heavyStipple: Boolean): Bitmap {
        val pixels = IntArray(size * size)
        var seed = if (heavyStipple) 0x71A3C59B else 0x5A17C93B
        for (i in pixels.indices) {
            seed = seed * 1664525 + 1013904223
            val v = (seed ushr 24) and 0xFF
            pixels[i] = if (heavyStipple) {
                when {
                    v < 58 -> Color.argb(122, 8, 8, 10)
                    v in 58..92 -> Color.argb(56, 12, 12, 16)
                    v > 234 -> Color.argb(46, 255, 255, 255)
                    else -> Color.TRANSPARENT
                }
            } else {
                when {
                    v < 34 -> Color.argb(38, 0, 0, 0)
                    v > 224 -> Color.argb(28, 255, 255, 255)
                    v in 145..168 -> Color.argb(14, 210, 210, 218)
                    else -> Color.TRANSPARENT
                }
            }
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }
}
