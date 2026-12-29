package com.ikko.aura.ui.components

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath

/**
 * The glyph of an icon as one filled shape in a 24-unit box: what the glass menu draws a row's icon with (it draws its own, from path data; the app's
 * icons are vectors). The groups' own transforms (rotation, scale, pivot) are applied, and what is drawn as lines is given the outline of its lines.
 */
internal fun ImageVector.toFilledPath(): Path {
    val out = Path()
    val scale = Matrix().apply { setScale(24f / viewportWidth, 24f / viewportHeight) }
    fun walk(node: VectorNode, transform: Matrix) {
        when (node) {
            is VectorGroup -> {
                val m = Matrix(transform)
                val local = Matrix().apply {
                    postTranslate(-node.pivotX, -node.pivotY)
                    postScale(node.scaleX, node.scaleY)
                    postRotate(node.rotation)
                    postTranslate(node.pivotX + node.translationX, node.pivotY + node.translationY)
                }
                m.preConcat(local)
                node.forEach { walk(it, m) }
            }
            is VectorPath -> {
                val shape = node.pathData.toPath().asAndroidPath()
                val placed = Path()
                shape.transform(transform, placed)
                // An icon drawn as lines (the « i » and its ring) is given the outline of its lines: filled as it is, the ring was a disc.
                if (node.fill == null && node.stroke != null) {
                    val line = Paint().apply {
                        style = Paint.Style.STROKE
                        strokeWidth = transform.mapRadius(node.strokeLineWidth)
                        strokeCap = when (node.strokeLineCap) {
                            StrokeCap.Round -> Paint.Cap.ROUND
                            StrokeCap.Square -> Paint.Cap.SQUARE
                            else -> Paint.Cap.BUTT
                        }
                        strokeJoin = when (node.strokeLineJoin) {
                            StrokeJoin.Round -> Paint.Join.ROUND
                            StrokeJoin.Bevel -> Paint.Join.BEVEL
                            else -> Paint.Join.MITER
                        }
                        strokeMiter = node.strokeLineMiter
                    }
                    val outline = Path()
                    line.getFillPath(placed, outline)
                    out.addPath(outline)
                    return
                }
                placed.fillType = if (node.pathFillType == PathFillType.EvenOdd) Path.FillType.EVEN_ODD else Path.FillType.WINDING
                out.addPath(placed)
            }
        }
    }
    walk(root, scale)
    return out
}
