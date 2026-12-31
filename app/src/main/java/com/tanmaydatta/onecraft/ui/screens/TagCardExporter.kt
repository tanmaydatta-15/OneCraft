package com.tanmaydatta.onecraft.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Exports a minimal pure-black OLED 1080x1080 PNG card with crisp typography
 * for track metadata or embedded lyrics snippet. Zero animations.
 */
object TagCardExporter {

    suspend fun exportAndShare(
        context: Context,
        title: String,
        artist: String,
        album: String,
        year: String,
        lyricsSnippet: String,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val size = 1080
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            // Pure OLED Black background
            canvas.drawColor(Color.BLACK)

            // Crisp hairline border
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(60, 255, 255, 255)
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
            canvas.drawRoundRect(56f, 56f, size - 56f, size - 56f, 40f, 40f, borderPaint)

            val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(140, 255, 255, 255)
                textSize = 26f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                letterSpacing = 0.18f
            }
            canvas.drawText("ONECRAFT", 104f, 140f, labelPaint)

            val metaLine = listOfNotNull(
                album.trim().takeIf { it.isNotBlank() },
                year.trim().takeIf { it.isNotBlank() },
            ).joinToString("  •  ")

            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 72f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val titleLayout = StaticLayout.Builder
                .obtain(title.ifBlank { "Untitled Track" }, 0, title.ifBlank { "Untitled Track" }.length, titlePaint, size - 208)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(3)
                .build()
            canvas.save()
            canvas.translate(104f, 220f)
            titleLayout.draw(canvas)
            canvas.restore()

            val artistY = 220f + titleLayout.height + 24f
            val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(215, 255, 255, 255)
                textSize = 40f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            }
            canvas.drawText(artist.ifBlank { "Unknown Artist" }.take(46), 104f, artistY + 34f, artistPaint)

            if (metaLine.isNotBlank()) {
                val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(140, 255, 255, 255)
                    textSize = 28f
                }
                canvas.drawText(metaLine.take(56), 104f, artistY + 86f, metaPaint)
            }

            // Divider hairline
            val ruleY = artistY + 130f
            val linePaint = Paint().apply {
                color = Color.argb(55, 255, 255, 255)
                strokeWidth = 2f
            }
            canvas.drawLine(104f, ruleY, size - 104f, ruleY, linePaint)

            // Crisp lyric lines snippet (strip LRC timestamps)
            val cleanedLyrics = lyricsSnippet
                .lines()
                .map { it.replace(Regex("""\[\d+:\d+(?:\.\d+)?\]"""), "").trim() }
                .filter { it.isNotBlank() }
                .take(5)
                .joinToString("\n")
                .ifBlank { "Clean tags, embedded art & offline playback." }

            val lyricPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(225, 255, 255, 255)
                textSize = 36f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            }
            val lyricLayout = StaticLayout.Builder
                .obtain(cleanedLyrics, 0, cleanedLyrics.length, lyricPaint, size - 208)
                .setLineSpacing(14f, 1f)
                .setMaxLines(6)
                .build()
            canvas.save()
            canvas.translate(104f, (ruleY + 56f).coerceAtMost(size - 320f))
            lyricLayout.draw(canvas)
            canvas.restore()

            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = File(dir, "onecraft_card_${System.currentTimeMillis()}.png")
            FileOutputStream(outFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            bmp.recycle()

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile,
            )
            withContext(Dispatchers.Main) {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(share, "Share OLED Card"))
            }
            outFile
        }
    }
}
