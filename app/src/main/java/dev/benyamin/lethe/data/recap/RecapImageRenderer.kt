package dev.benyamin.lethe.data.recap

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.LibraryPaths
import dev.benyamin.lethe.ui.theme.LetheColors
import dev.benyamin.lethe.ui.theme.ThemeMode
import dev.benyamin.lethe.ui.theme.darkColors
import dev.benyamin.lethe.ui.theme.lightColors
import dev.benyamin.lethe.ui.theme.oledColors
import dev.benyamin.lethe.ui.theme.resolve
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Renders a recap page as a 1080x1920 PNG-ready bitmap. The image is drawn in
 * the user's current theme, includes the Lethe mark and the year, and is
 * written into `cacheDir/recap` so the file provider can share it.
 */
@Singleton
class RecapImageRenderer @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun render(page: RecapPage, theme: ThemeMode): Bitmap {
        val colors = palette(theme)
        val bitmap = createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(colors.primarySurface.toArgb())
        drawHeader(canvas, page.year, colors)
        when (page) {
            is RecapPage.TotalTime -> drawTotalTime(canvas, page, colors)
            is RecapPage.TopArtist -> drawTopArtist(canvas, page, colors)
            is RecapPage.TopSong -> drawTopSong(canvas, page, colors)
            is RecapPage.TopAlbum -> drawTopAlbum(canvas, page, colors)
            is RecapPage.StreakAndSummary -> drawStreak(canvas, page, colors)
        }
        return bitmap
    }

    fun write(page: RecapPage, theme: ThemeMode): File {
        val directory = File(context.cacheDir, "recap").apply { mkdirs() }
        val file = File(directory, "lethe-recap-${page.year}-${slug(page)}.png")
        file.outputStream().buffered().use { output ->
            render(page, theme).compress(Bitmap.CompressFormat.PNG, 100, output)
        }
        return file
    }

    private fun palette(theme: ThemeMode): LetheColors {
        val night = (context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        return when (theme.resolve(night)) {
            ThemeMode.Light -> lightColors
            ThemeMode.Dark -> darkColors
            ThemeMode.Oled -> oledColors
            ThemeMode.System -> lightColors
        }
    }

    private fun drawHeader(canvas: Canvas, year: Int, colors: LetheColors) {
        val mark = ContextCompat.getDrawable(context, R.drawable.ic_splash_glyph)
        if (mark != null) {
            DrawableCompat.setTint(mark, colors.primary.toArgb())
            mark.setBounds(MARGIN.toInt(), 96, (MARGIN + 88f).toInt(), 184)
            mark.draw(canvas)
        }
        drawText(
            canvas = canvas,
            text = "LETHE",
            x = MARGIN + 116,
            baseline = 164f,
            paint = monoPaint(34f, colors.textSecondary.toArgb(), letterSpacing = 0.24f),
        )
        drawText(
            canvas = canvas,
            text = year.toString(),
            x = WIDTH - MARGIN,
            baseline = 164f,
            paint = monoPaint(34f, colors.textSecondary.toArgb(), letterSpacing = 0.08f)
                .apply { textAlign = Paint.Align.RIGHT },
        )
        drawRule(canvas, 236f, colors)
    }

    private fun drawTotalTime(canvas: Canvas, page: RecapPage.TotalTime, colors: LetheColors) {
        drawLabel(canvas, context.getString(R.string.recap_year_in_music), 340f, colors)
        val minutes = grouped(page.listeningMs / 60_000L)
        drawText(
            canvas = canvas,
            text = minutes,
            x = MARGIN,
            baseline = 620f,
            paint = monoBoldPaint(190f, colors.primary.toArgb(), letterSpacing = -0.04f),
        )
        drawText(
            canvas = canvas,
            text = context.getString(R.string.recap_minutes_listened),
            x = MARGIN,
            baseline = 706f,
            paint = monoPaint(46f, colors.onSurface.toArgb()),
        )
        drawText(
            canvas = canvas,
            text = context.getString(
                R.string.stats_summary_meta,
                grouped(page.plays.toLong()),
                grouped(page.artists.toLong()),
                grouped(page.albums.toLong()),
            ),
            x = MARGIN,
            baseline = 802f,
            paint = monoPaint(34f, colors.textSecondary.toArgb()),
        )
        drawRule(canvas, 866f, colors)

        var row = 948f
        page.topArtist?.let { artist ->
            drawSummaryRow(
                canvas = canvas,
                label = context.getString(R.string.recap_top_artist),
                value = artist.name,
                meta = playCount(artist.plays),
                artworkHash = artist.artworkHash,
                baseline = row,
                colors = colors,
            )
            row += 132f
        }
        page.topSong?.let { song ->
            drawSummaryRow(
                canvas = canvas,
                label = context.getString(R.string.recap_top_song),
                value = song.title,
                meta = playCount(song.plays),
                artworkHash = song.artworkHash,
                baseline = row,
                colors = colors,
            )
            row += 132f
        }
        page.topAlbum?.let { album ->
            drawSummaryRow(
                canvas = canvas,
                label = context.getString(R.string.recap_top_album),
                value = album.title,
                meta = playCount(album.plays),
                artworkHash = album.artworkHash,
                baseline = row,
                colors = colors,
            )
            row += 132f
        }

        drawRule(canvas, row + 16f, colors)
        drawWrapped(
            canvas = canvas,
            text = context.getString(
                R.string.recap_prose,
                grouped(page.artists.toLong()),
                grouped(page.albums.toLong()),
            ),
            x = MARGIN,
            y = row + 82f,
            width = CONTENT_WIDTH,
            paint = monoPaint(40f, colors.textSecondary.toArgb()),
            maxLines = 3,
        )
    }

    private fun drawTopArtist(canvas: Canvas, page: RecapPage.TopArtist, colors: LetheColors) {
        drawCenteredLabel(canvas, context.getString(R.string.recap_top_artist), 340f, colors)
        val size = 560f
        drawCover(
            canvas = canvas,
            artworkHash = page.artist.artworkHash,
            title = page.artist.name,
            left = (WIDTH - size) / 2f,
            top = 400f,
            size = size,
            colors = colors,
        )
        val nameY = 1080f
        val namePaint = monoBoldPaint(88f, colors.onSurface.toArgb(), letterSpacing = -0.03f)
        val height = drawWrappedCentered(
            canvas = canvas,
            text = page.artist.name,
            y = nameY,
            paint = namePaint,
            maxLines = 2,
        )
        drawCenteredText(
            canvas = canvas,
            text = "${playCount(page.artist.plays)} · ${durationLabel(page.artist.listeningMs)}",
            baseline = nameY + height + 72f,
            paint = monoPaint(42f, colors.textSecondary.toArgb()),
        )
    }

    private fun drawTopSong(canvas: Canvas, page: RecapPage.TopSong, colors: LetheColors) {
        drawCenteredLabel(canvas, context.getString(R.string.recap_top_song), 340f, colors)
        val size = 500f
        drawCover(
            canvas = canvas,
            artworkHash = page.song.artworkHash,
            title = page.song.title,
            left = (WIDTH - size) / 2f,
            top = 390f,
            size = size,
            colors = colors,
        )
        val titleY = 1010f
        val height = drawWrappedCentered(
            canvas = canvas,
            text = page.song.title,
            y = titleY,
            paint = monoBoldPaint(84f, colors.onSurface.toArgb(), letterSpacing = -0.03f),
            maxLines = 2,
        )
        var baseline = titleY + height + 66f
        if (page.song.artist.isNotBlank()) {
            drawCenteredText(
                canvas = canvas,
                text = page.song.artist,
                baseline = baseline,
                paint = monoPaint(44f, colors.onSurface.toArgb()),
            )
            baseline += 72f
        }
        drawCenteredText(
            canvas = canvas,
            text = playCount(page.song.plays),
            baseline = baseline,
            paint = monoPaint(38f, colors.textSecondary.toArgb()),
        )
    }

    private fun drawTopAlbum(canvas: Canvas, page: RecapPage.TopAlbum, colors: LetheColors) {
        drawCenteredLabel(canvas, context.getString(R.string.recap_top_album), 340f, colors)
        val size = 500f
        drawCover(
            canvas = canvas,
            artworkHash = page.album.artworkHash,
            title = page.album.title,
            left = (WIDTH - size) / 2f,
            top = 390f,
            size = size,
            colors = colors,
        )
        val titleY = 1010f
        val height = drawWrappedCentered(
            canvas = canvas,
            text = page.album.title,
            y = titleY,
            paint = monoBoldPaint(84f, colors.onSurface.toArgb(), letterSpacing = -0.03f),
            maxLines = 2,
        )
        var baseline = titleY + height + 66f
        if (page.album.artist.isNotBlank()) {
            drawCenteredText(
                canvas = canvas,
                text = page.album.artist,
                baseline = baseline,
                paint = monoPaint(44f, colors.onSurface.toArgb()),
            )
            baseline += 72f
        }
        drawCenteredText(
            canvas = canvas,
            text = playCount(page.album.plays),
            baseline = baseline,
            paint = monoPaint(38f, colors.textSecondary.toArgb()),
        )
    }

    private fun drawStreak(
        canvas: Canvas,
        page: RecapPage.StreakAndSummary,
        colors: LetheColors,
    ) {
        drawCenteredLabel(canvas, context.getString(R.string.recap_longest_streak), 360f, colors)
        val streak = context.resources.getQuantityString(
            R.plurals.stats_streak_days,
            page.longestStreakDays,
            grouped(page.longestStreakDays.toLong()),
        )
        drawCenteredText(
            canvas = canvas,
            text = streak,
            baseline = 700f,
            paint = monoBoldPaint(150f, colors.primary.toArgb(), letterSpacing = -0.04f),
        )
        drawRule(canvas, 820f, colors)

        val blockTop = 920f
        drawText(
            canvas = canvas,
            text = context.getString(R.string.recap_artists).uppercase(Locale.ROOT),
            x = MARGIN,
            baseline = blockTop,
            paint = monoPaint(32f, colors.textSecondary.toArgb(), letterSpacing = 0.12f),
        )
        drawText(
            canvas = canvas,
            text = grouped(page.artists.toLong()),
            x = MARGIN,
            baseline = blockTop + 108f,
            paint = monoBoldPaint(96f, colors.primary.toArgb()),
        )
        drawText(
            canvas = canvas,
            text = context.getString(R.string.recap_albums).uppercase(Locale.ROOT),
            x = WIDTH - MARGIN,
            baseline = blockTop,
            paint = monoPaint(32f, colors.textSecondary.toArgb(), letterSpacing = 0.12f)
                .apply { textAlign = Paint.Align.RIGHT },
        )
        drawText(
            canvas = canvas,
            text = grouped(page.albums.toLong()),
            x = WIDTH - MARGIN,
            baseline = blockTop + 108f,
            paint = monoBoldPaint(96f, colors.primary.toArgb())
                .apply { textAlign = Paint.Align.RIGHT },
        )

        drawRule(canvas, 1180f, colors)
        drawWrapped(
            canvas = canvas,
            text = context.getString(
                R.string.recap_prose,
                grouped(page.artists.toLong()),
                grouped(page.albums.toLong()),
            ),
            x = MARGIN,
            y = 1250f,
            width = CONTENT_WIDTH,
            paint = monoPaint(44f, colors.onSurface.toArgb()),
            maxLines = 3,
        )
        drawCenteredText(
            canvas = canvas,
            text = context.getString(R.string.recap_kept_on_device),
            baseline = 1620f,
            paint = monoPaint(32f, colors.textSecondary.toArgb(), letterSpacing = 0.08f),
        )
    }

    private fun drawSummaryRow(
        canvas: Canvas,
        label: String,
        value: String,
        meta: String,
        artworkHash: String?,
        baseline: Float,
        colors: LetheColors,
    ) {
        drawCover(
            canvas = canvas,
            artworkHash = artworkHash,
            title = value,
            left = MARGIN,
            top = baseline - 80f,
            size = 104f,
            colors = colors,
        )
        val textX = MARGIN + 128f
        drawText(
            canvas = canvas,
            text = label.uppercase(Locale.ROOT),
            x = textX,
            baseline = baseline - 42f,
            paint = monoPaint(28f, colors.textSecondary.toArgb(), letterSpacing = 0.12f),
        )
        drawText(
            canvas = canvas,
            text = value,
            x = textX,
            baseline = baseline,
            paint = monoBoldPaint(44f, colors.onSurface.toArgb()),
        )
        drawText(
            canvas = canvas,
            text = meta,
            x = WIDTH - MARGIN,
            baseline = baseline,
            paint = monoPaint(28f, colors.textSecondary.toArgb())
                .apply { textAlign = Paint.Align.RIGHT },
        )
    }

    private fun drawLabel(canvas: Canvas, text: String, baseline: Float, colors: LetheColors) {
        drawText(
            canvas = canvas,
            text = text.uppercase(Locale.ROOT),
            x = MARGIN,
            baseline = baseline,
            paint = monoPaint(34f, colors.textSecondary.toArgb(), letterSpacing = 0.14f),
        )
    }

    private fun drawCenteredLabel(
        canvas: Canvas,
        text: String,
        baseline: Float,
        colors: LetheColors,
    ) {
        drawCenteredText(
            canvas = canvas,
            text = text.uppercase(Locale.ROOT),
            baseline = baseline,
            paint = monoPaint(34f, colors.textSecondary.toArgb(), letterSpacing = 0.14f),
        )
    }

    private fun drawCenteredText(canvas: Canvas, text: String, baseline: Float, paint: TextPaint) {
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(text, WIDTH / 2f, baseline, paint)
    }

    private fun drawText(canvas: Canvas, text: String, x: Float, baseline: Float, paint: TextPaint) {
        canvas.drawText(text, x, baseline, paint)
    }

    private fun drawRule(canvas: Canvas, y: Float, colors: LetheColors) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colors.primaryLine.toArgb()
            strokeWidth = 2f
        }
        canvas.drawLine(MARGIN, y, WIDTH - MARGIN, y, paint)
    }

    private fun drawWrapped(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        width: Float,
        paint: TextPaint,
        maxLines: Int,
    ) {
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setLineSpacing(0f, 1.12f)
            .build()
        canvas.withTranslation(x, y) {
            layout.draw(this)
        }
    }

    /** Draws a centered wrapped text block and returns its pixel height. */
    private fun drawWrappedCentered(
        canvas: Canvas,
        text: String,
        y: Float,
        paint: TextPaint,
        maxLines: Int,
    ): Float {
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, CONTENT_WIDTH.toInt())
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setLineSpacing(0f, 1.08f)
            .build()
        canvas.withTranslation(0f, y) {
            layout.draw(this)
        }
        return layout.height.toFloat()
    }

    private fun drawCover(
        canvas: Canvas,
        artworkHash: String?,
        title: String,
        left: Float,
        top: Float,
        size: Float,
        colors: LetheColors,
    ) {
        val rect = RectF(left, top, left + size, top + size)
        val radius = size * 0.06f
        val path = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        val artwork = loadArtwork(artworkHash)
        canvas.withClip(path) {
            if (artwork != null) {
                drawBitmap(artwork, null, rect, Paint(Paint.FILTER_BITMAP_FLAG))
                artwork.recycle()
            } else {
                drawRect(rect, fill(colors.background))
                val letter = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
                val letterPaint = monoBoldPaint(size * 0.34f, colors.primary.toArgb())
                drawText(
                    canvas = this,
                    text = letter,
                    x = rect.centerX() - letterPaint.measureText(letter) / 2f,
                    baseline = rect.centerY() + size * 0.13f,
                    paint = letterPaint,
                )
            }
        }
        canvas.drawRoundRect(rect, radius, radius, stroke(colors.primaryLine, 2.5f))
    }

    private fun loadArtwork(hash: String?): Bitmap? {
        if (hash.isNullOrBlank()) {
            return null
        }
        val file = File(LibraryPaths.artworkDir(context), hash)
        if (!file.isFile) {
            return null
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null
        }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 700) {
            sample *= 2
        }
        return BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
    }

    private fun fill(color: androidx.compose.ui.graphics.Color): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toArgb() }

    private fun stroke(color: androidx.compose.ui.graphics.Color, width: Float): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color.toArgb()
            style = Paint.Style.STROKE
            strokeWidth = width
        }

    private fun monoPaint(
        size: Float,
        color: Int,
        letterSpacing: Float = 0f,
    ): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = monoTypeface
        this.letterSpacing = letterSpacing
    }

    private fun monoBoldPaint(
        size: Float,
        color: Int,
        letterSpacing: Float = 0f,
    ): TextPaint = monoPaint(size, color, letterSpacing).apply {
        typeface = Typeface.create(monoTypeface, Typeface.BOLD)
    }

    private fun playCount(plays: Int): String =
        context.resources.getQuantityString(
            R.plurals.library_play_count,
            plays,
            grouped(plays.toLong()),
        )

    private fun grouped(value: Long): String = String.format(Locale.ENGLISH, "%,d", value)

    private fun durationLabel(durationMs: Long): String {
        val minutes = durationMs.coerceAtLeast(0L) / 60_000L
        return when {
            minutes >= 60L -> String.format(
                Locale.ROOT,
                "%dh %02dm",
                minutes / 60L,
                minutes % 60L,
            )
            minutes >= 1L -> "$minutes min"
            else -> "${durationMs.coerceAtLeast(0L) / 1_000L}s"
        }
    }

    private fun slug(page: RecapPage): String = when (page) {
        is RecapPage.TotalTime -> "overview"
        is RecapPage.TopArtist -> "top-artist"
        is RecapPage.TopSong -> "top-song"
        is RecapPage.TopAlbum -> "top-album"
        is RecapPage.StreakAndSummary -> "streak"
    }

    private val monoTypeface: Typeface by lazy {
        ResourcesCompat.getFont(context, R.font.jetbrains_mono) ?: Typeface.MONOSPACE
    }

    private companion object {
        const val WIDTH = 1080
        const val HEIGHT = 1920
        const val MARGIN = 96f
        const val CONTENT_WIDTH = WIDTH - MARGIN * 2
    }
}
