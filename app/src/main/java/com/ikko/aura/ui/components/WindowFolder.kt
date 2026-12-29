package com.ikko.aura.ui.components

import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * A folder of the library, as the window it opens in draws it: in pieces, so that its covers can go on rising and its front be drawn taller
 * without being stretched. All lengths are the folder's own, in pixels at rest, from the top left of its place; the window scales the whole.
 */
@Stable
internal abstract class WindowFolder {
    abstract val height: Float
    /** Where the high part of its back starts, in its place. */
    abstract val top: Float
    /** How much lower the other part is. */
    abstract val step: Float
    abstract val corner: Float
    /** How far out its covers are now, and how far down it is, under the finger. */
    abstract fun fan(): Float
    abstract fun depth(): Float
    /** Its covers, [fan] out. */
    abstract fun DrawScope.covers(fan: Float)
    /** All that is in its silhouette, which it is cut out by: its back, its covers, and its front, [tall] high, with what is written on it. */
    abstract fun DrawScope.inside(fan: Float, tall: Float, words: Float)
}

/** A folder's silhouette in [room]: a rounded card whose top goes down by [step] in an S, from its left part or to it. */
internal fun Path.folder(room: Rect, highTop: Float, step: Float, tabLeft: Boolean, corner: Float) {
    val w = room.width
    val x = room.left
    val r = corner
    val from = x + (if (tabLeft) 0.38f else 0.46f) * w
    val to = from + 0.17f * w
    val left = highTop + if (tabLeft) 0f else step
    val right = highTop + if (tabLeft) step else 0f
    val mid = (from + to) / 2f
    moveTo(x, left + r)
    quadraticTo(x, left, x + r, left)
    lineTo(from, left)
    cubicTo(mid, left, mid, right, to, right)
    lineTo(room.right - r, right)
    quadraticTo(room.right, right, room.right, right + r)
    lineTo(room.right, room.bottom - r)
    quadraticTo(room.right, room.bottom, room.right - r, room.bottom)
    lineTo(x + r, room.bottom)
    quadraticTo(x, room.bottom, x, room.bottom - r)
    close()
}

/** The soft shadow of a folder: its own shape, blurred once on a small picture, and laid in pieces; only the middle of its height is stretched. */
internal class FolderShadow {
    private var picture: androidx.compose.ui.graphics.ImageBitmap? = null
    private var share = 0f
    private val xs = FloatArray(4)
    private val ys = FloatArray(4)
    private val fx = FloatArray(4)
    private val fy = FloatArray(4)

    private fun made(folder: WindowFolder, width: Float): androidx.compose.ui.graphics.ImageBitmap {
        val bodyH = (folder.height - folder.top) * BODY / width
        if (picture != null && share == bodyH) return picture!!
        share = bodyH
        val bitmap = android.graphics.Bitmap.createBitmap(
            (BODY + EDGE * 2f).toInt(), (bodyH + EDGE * 2f).toInt(), android.graphics.Bitmap.Config.ARGB_8888,
        )
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK
            maskFilter = android.graphics.BlurMaskFilter(EDGE * 0.5f, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        val k = BODY / width
        val path = Path().apply { folder(Rect(EDGE, EDGE, EDGE + BODY, EDGE + bodyH), EDGE, folder.step * k, tabLeft = false, corner = folder.corner * k) }
        android.graphics.Canvas(bitmap).drawPath(path.asAndroidPath(), paint)
        return bitmap.asImageBitmap().also { picture = it }
    }

    /** Round [frame]; nothing of it goes under [foot]. */
    fun DrawScope.draw(folder: WindowFolder, width: Float, frame: Rect, strength: Float, foot: Float) {
        if (strength <= 0.01f || width <= 0f) return
        val image = made(folder, width)
        val k = frame.width / BODY
        val reach = EDGE * k
        val left = frame.left - reach
        val right = frame.right + reach
        val top = frame.top - reach
        val bottom = kotlin.math.min(frame.bottom + reach, foot)
        // The top slice holds the step, the bottom one the round corners: neither changes shape.
        val head = image.height * 0.55f
        val tail = image.height * 0.30f
        val y1 = kotlin.math.min(top + head * k, bottom)
        val y2 = kotlin.math.max(bottom - tail * k, y1)
        xs[0] = left; xs[1] = left + (EDGE + SIDE) * k; xs[2] = right - (EDGE + SIDE) * k; xs[3] = right
        ys[0] = top; ys[1] = y1; ys[2] = y2; ys[3] = bottom
        fx[0] = 0f; fx[1] = EDGE + SIDE; fx[2] = image.width - EDGE - SIDE; fx[3] = image.width.toFloat()
        fy[0] = 0f; fy[1] = head; fy[2] = image.height - tail; fy[3] = image.height.toFloat()
        for (j in 0..2) for (i in 0..2) {
            if (i == 1 && j == 1) continue
            val x = xs[i].toInt()
            val y = ys[j].toInt()
            val w = xs[i + 1].toInt() - x
            val h = ys[j + 1].toInt() - y
            val a = fx[i].toInt()
            val b = fy[j].toInt()
            if (w <= 0 || h <= 0) continue
            drawImage(
                image,
                androidx.compose.ui.unit.IntOffset(a, b), androidx.compose.ui.unit.IntSize(fx[i + 1].toInt() - a, fy[j + 1].toInt() - b),
                androidx.compose.ui.unit.IntOffset(x, y), androidx.compose.ui.unit.IntSize(w, h),
                alpha = 0.5f * strength,
            )
        }
    }

    private companion object {
        const val BODY = 200f
        const val EDGE = 20f
        const val SIDE = 24f
    }
}
