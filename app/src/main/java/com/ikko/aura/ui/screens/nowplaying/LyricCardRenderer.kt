package com.ikko.aura.ui.screens.nowplaying

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import com.ikko.aura.data.model.Track
import com.ikko.aura.ui.components.AlbumArtCache
import com.ikko.aura.ui.components.AlbumTheme
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Renders 1 to 4 selected lyric lines onto a stylized 1080×1350 PNG card matching the track's
 * [AlbumTheme] colors and artwork, then opens the system share sheet via [FileProvider].
 */
internal suspend fun renderAndShareLyricCard(
    context: Context,
    track: Track,
    lines: List<String>,
    theme: AlbumTheme,
) {
    if (lines.isEmpty()) return
    val uri = withContext(Dispatchers.Default) {
        val w = 1080
        val h = 1350
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Background gradient from album theme colors
        val endColor = androidx.compose.ui.graphics.lerp(
            theme.solid,
            androidx.compose.ui.graphics.Color.Black,
            0.55f,
        )
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(theme.solid.toArgb(), endColor.toArgb()),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // Subtle dark scrim for strong legibility
        val scrimPaint = Paint().apply { color = android.graphics.Color.argb(64, 0, 0, 0) }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), scrimPaint)

        // Header: rounded cover + title + artist
        val pad = 88f
        val coverSize = 148f
        val coverRect = RectF(pad, pad, pad + coverSize, pad + coverSize)
        val coverBmp = track.artworkUri?.let { artUri ->
            AlbumArtCache.peek(track.albumId.toString(), 256, derive = true)
                ?: AlbumArtCache.load(context, artUri, 256, track.albumId.toString())
        }
        if (coverBmp != null) {
            val clipPath = android.graphics.Path().apply {
                addRoundRect(coverRect, 28f, 28f, android.graphics.Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawBitmap(coverBmp, null, coverRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            canvas.restore()
        } else {
            val placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.argb(56, 255, 255, 255)
            }
            canvas.drawRoundRect(coverRect, 28f, 28f, placeholderPaint)
        }

        val textLeft = pad + coverSize + 36f
        val maxHeaderW = (w - pad - textLeft).toInt().coerceAtLeast(100)
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(190, 255, 255, 255)
            textSize = 34f
        }
        val titleLayout = StaticLayout.Builder.obtain(track.title, 0, track.title.length, titlePaint, maxHeaderW)
            .setMaxLines(1)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        val artistLayout = StaticLayout.Builder.obtain(track.artist, 0, track.artist.length, artistPaint, maxHeaderW)
            .setMaxLines(1)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        canvas.save()
        canvas.translate(textLeft, pad + 26f)
        titleLayout.draw(canvas)
        canvas.translate(0f, titleLayout.height + 8f)
        artistLayout.draw(canvas)
        canvas.restore()

        // Main lyric quote block
        val quote = lines.take(4).joinToString("\n")
        val lyricSize = when {
            quote.length > 160 -> 50f
            quote.length > 110 -> 58f
            quote.length > 65 -> 68f
            else -> 76f
        }
        val lyricPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = lyricSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val lyricLayout = StaticLayout.Builder.obtain(quote, 0, quote.length, lyricPaint, (w - 2 * pad).toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(14f, 1.08f)
            .build()
        val lyricY = ((h - lyricLayout.height) / 2f).coerceAtLeast(pad + coverSize + 72f)
        canvas.save()
        canvas.translate(pad, lyricY)
        lyricLayout.draw(canvas)
        canvas.restore()

        // Subtle footer brand mark
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(150, 255, 255, 255)
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        canvas.drawText("Wisp", pad, h - pad, brandPaint)

        // Write PNG to cache and return FileProvider URI
        val dir = File(context.cacheDir, "shared_lyrics").apply { mkdirs() }
        val file = File(dir, "wisp_lyrics.png")
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        bitmap.recycle()
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    withContext(Dispatchers.Main) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "${track.title} — ${track.artist}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Partager les paroles").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
