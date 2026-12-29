package com.ikko.aura.ui.wispmenu.content

import android.content.Context
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.PathParser
import com.ikko.aura.R
import com.ikko.aura.ui.wispmenu.records.GlassMenuItemRecord
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** The menu's dimensions, in design pixels (the design is 1080 wide). */
internal object MenuMetrics {
  const val Width = 840f
  const val Corner = 44f
  const val InsetY = 25f
  const val RowHeight = 110f
  /** A row whose detail is under its label. */
  const val StackedRowHeight = 145f
  const val RowInset = 20f
  const val SeparatorBlock = 45f
  const val SeparatorInset = 50f
  const val SeparatorStroke = 2f
  const val HeadingHeight = 75f
  /** The middle of every icon: they line up whatever their own shape. */
  const val IconCenter = 100f
  const val IconSize = 50f
  const val TextLeft = 160f
  /** Where the text starts in a menu none of whose rows has an icon. */
  const val TextLeftPlain = 70f
  const val TrailingInset = 50f
  const val TrailingGlyph = 39f
  const val TrailingGap = 12f
  const val DetailGap = 20f
  const val TitleSize = 41.6f
  const val DetailSize = 33f
  /** From the middle of a row to the lines of its label and of a detail under it. */
  const val StackedTitle = -5f
  const val StackedDetail = 42f
  const val TilesHeight = 160f
  const val TileGap = 10f
  const val TileCorner = 45f
  const val TileIconSize = 50f
  const val TileLabelSize = 29.3f
  /** How far up the foot of a menu that scrolls its rows fade. */
  const val Fade = 130f

  /** How tall a menu is, for [rows] lines, [separators] thin lines, and the quick actions when it has them. */
  fun height(rows: Int, separators: Int, tiles: Boolean): Float =
    InsetY * 2f + rows * RowHeight + separators * SeparatorBlock + if (tiles) TilesHeight else 0f

  /**
   * The room of a line shared between its label and the detail at its end: the label comes first, and the detail takes what is left; but a short
   * detail (a number of songs) is kept whole beside a label that is too long (a playlist's name).
   */
  fun share(available: Float, title: Float, detail: Float): Pair<Float, Float> {
    if (detail <= 0f) return available to 0f
    val forDetail = min(detail, max(available - title - DetailGap, available * .36f))
    return (available - forDetail - DetailGap) to forDetail
  }
}

internal class GlassMenuContent(
  private val context: Context,
  private val density: Float,
) {
  /** One design pixel, in pixels: what the pages' `designUnit()` is. */
  val unit = context.resources.configuration.screenWidthDp * density / 1080f

  private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
  private val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
  private val tileLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
  private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
  }
  private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val fadePaint = Paint().apply { blendMode = BlendMode.DST_OUT }
  private val iconMatrix = Matrix()
  private val iconPath = Path()
  /** Whether the labels leave room on their left for an icon or a check: all of them do as soon as one has either. */
  private var indented = false

  var rows: List<GlassRow> = emptyList()
    private set
  var width = 0f
    private set
  var height = 0f
    private set
  var dark = true

  fun setItems(items: List<GlassMenuItemRecord>, maximumWidth: Float, fontFamily: String?) {
    val faces = resolveTypefaces(context, fontFamily)
    val fontScale = min(context.resources.configuration.fontScale, 1.35f)
    titlePaint.typeface = faces.title
    subtitlePaint.typeface = faces.subtitle
    tileLabelPaint.typeface = faces.tile
    titlePaint.textSize = MenuMetrics.TitleSize * unit * fontScale
    subtitlePaint.textSize = MenuMetrics.DetailSize * unit * fontScale
    tileLabelPaint.textSize = MenuMetrics.TileLabelSize * unit * fontScale
    titlePaint.letterSpacing = TitleTracking
    subtitlePaint.letterSpacing = TitleTracking
    tileLabelPaint.letterSpacing = -.02f
    tileLabelPaint.textAlign = Paint.Align.CENTER
    indented = items.any { hasIcon(it) }

    val built = ArrayList<GlassRow>(items.size + 3)
    var rowIndex = 0
    for (item in tidy(items)) {
      val tiles = item.tiles
      if (tiles.isNullOrEmpty()) {
        built.add(GlassRow(item, rowIndex++))
        continue
      }
      for (tile in tiles) {
        val synthetic = GlassMenuItemRecord(id = tile.id, title = tile.label, icon = tile.icon, keepOpen = tile.keepOpen, onSelect = tile.onSelect)
        built.add(GlassRow(synthetic, rowIndex++, tile = tile))
      }
    }
    width = min(MenuMetrics.Width * unit, maximumWidth)

    var y = MenuMetrics.InsetY * unit
    val rowScale = max(fontScale, 1f)
    val insetX = MenuMetrics.RowInset * unit
    var i = 0
    while (i < built.size) {
      val row = built[i]
      if (row.isTile) {
        var end = i + 1
        while (end < built.size && built[end].isTile) end++
        val count = end - i
        val gap = MenuMetrics.TileGap * unit
        val tileH = MenuMetrics.TilesHeight * rowScale * unit
        val tileW = (width - insetX * 2f - gap * (count - 1)) / count
        for (k in 0 until count) {
          val tileRow = built[i + k]
          val left = insetX + k * (tileW + gap)
          tileRow.rect.set(left, y, left + tileW, y + tileH)
          tileRow.title = TextUtils.ellipsize(tileRow.tile!!.label, tileLabelPaint, tileW, TextUtils.TruncateAt.END)
        }
        y += tileH
        i = end
        continue
      }

      val rowHeight = when {
        row.isSeparator -> MenuMetrics.SeparatorBlock
        row.isHeading -> MenuMetrics.HeadingHeight * rowScale
        row.item.stacked && !row.item.subtitle.isNullOrBlank() -> MenuMetrics.StackedRowHeight * rowScale
        else -> MenuMetrics.RowHeight * rowScale
      } * unit
      row.rect.set(insetX, y, width - insetX, y + rowHeight)
      y += rowHeight
      if (!row.isSeparator) {
        val available = (width - textLeft() - trailing(row.item)).coerceAtLeast(60f * unit) / unit
        val detail = row.item.subtitle?.takeIf { it.isNotBlank() }
        val (forTitle, forDetail) = if (row.item.stacked) available to available else MenuMetrics.share(
          available, titlePaint.measureText(row.item.title) / unit, detail?.let { subtitlePaint.measureText(it) / unit } ?: 0f,
        )
        // A pixel more than measured: a text given its exact width can be cut by the rounding.
        row.title = TextUtils.ellipsize(row.item.title, titlePaint, forTitle * unit + 1f, TextUtils.TruncateAt.END)
        row.subtitle = detail?.let { TextUtils.ellipsize(it, subtitlePaint, forDetail * unit + 1f, TextUtils.TruncateAt.END) }
      }
      i++
    }
    height = y + MenuMetrics.InsetY * unit
    rows = built
  }

  private fun textLeft(): Float = (if (indented) MenuMetrics.TextLeft else MenuMetrics.TextLeftPlain) * unit

  /** The rows without a separator that separates nothing: a group a menu leaves empty would show two lines, or one at the foot. */
  private fun tidy(items: List<GlassMenuItemRecord>): List<GlassMenuItemRecord> {
    val kept = ArrayList<GlassMenuItemRecord>(items.size)
    for (item in items) if (!item.separator || kept.lastOrNull()?.separator == false) kept.add(item)
    if (kept.lastOrNull()?.separator == true) kept.removeAt(kept.lastIndex)
    return kept
  }

  /** What a row keeps free at its end: the margin, and the arrow or the check it has there. */
  private fun trailing(item: GlassMenuItemRecord): Float =
    (MenuMetrics.TrailingInset + if (item.chevron || item.checked == true) MenuMetrics.TrailingGlyph + MenuMetrics.TrailingGap else 0f) * unit

  private fun hasIcon(item: GlassMenuItemRecord) = item.icon != null || item.iconPath != null || item.iconShape != null

  private data class MenuTypefaces(val title: Typeface, val subtitle: Typeface, val tile: Typeface)

  private fun resolveTypefaces(ctx: Context, @Suppress("UNUSED_PARAMETER") family: String?): MenuTypefaces {
    cachedTypefaces?.let { return it }
    fun buildWeight(weight: Int, fallbackStyle: Int): Typeface = runCatching {
      val font = android.graphics.fonts.Font.Builder(ctx.resources, R.font.plus_jakarta_sans)
        .setFontVariationSettings("'wght' $weight")
        .build()
      val fontFamily = android.graphics.fonts.FontFamily.Builder(font).build()
      Typeface.CustomFallbackBuilder(fontFamily).build()
    }.getOrNull() ?: runCatching {
      val base = ResourcesCompat.getFont(ctx, R.font.plus_jakarta_sans) ?: Typeface.DEFAULT
      Typeface.create(base, weight, false)
    }.getOrNull() ?: Typeface.create(Typeface.DEFAULT, fallbackStyle)

    return MenuTypefaces(
      title = buildWeight(700, Typeface.BOLD),
      subtitle = buildWeight(700, Typeface.BOLD),
      tile = buildWeight(700, Typeface.BOLD),
    ).also { cachedTypefaces = it }
  }

  fun rowAt(x: Float, y: Float): GlassRow? =
    rows.firstOrNull { row ->
      row.selectable && y >= row.rect.top && y < row.rect.bottom &&
        if (row.isTile) (x >= row.rect.left && x < row.rect.right) else (x >= 0f && x <= width)
    }

  fun nearestRow(x: Float, y: Float, slack: Float): GlassRow? {
    if (x < -slack || x > width + slack || y < -slack || y > height + slack) return null
    var best: GlassRow? = null
    var distance = Float.MAX_VALUE
    for (row in rows) {
      if (!row.selectable) continue
      val dy = when {
        y < row.rect.top -> row.rect.top - y
        y > row.rect.bottom -> y - row.rect.bottom
        else -> 0f
      }
      val dx = if (!row.isTile) 0f else when {
        x < row.rect.left -> row.rect.left - x
        x > row.rect.right -> x - row.rect.right
        else -> 0f
      }
      val gap = hypot(dx, dy)
      if (gap < distance) {
        distance = gap
        best = row
      }
    }
    return best
  }

  fun drawPlate(canvas: Canvas, plate: RectF, alpha: Float, lightX: Float, strength: Float, shine: Float, isTile: Boolean = false) {
    if (alpha <= .001f) return
    val base = if (dark) PlateDark else PlateLight
    val edge = (base * alpha * strength).coerceIn(0f, 1f)
    val center = ((base + (if (dark) PlateShine else 0f) * shine) * alpha * strength).coerceIn(0f, 1f)
    val tone = if (dark) 235 else 60
    fun shade(opacity: Float) = Color.argb((opacity * 255f).toInt(), tone, tone, if (dark) 245 else 67)
    val radius = if (isTile) min(MenuMetrics.TileCorner * unit, min(plate.width(), plate.height()) / 2f) else plate.height() / 2f
    fillPaint.color = Color.BLACK
    fillPaint.shader = RadialGradient(
      lightX.coerceIn(plate.left, plate.right), plate.centerY(), max(plate.width(), plate.height()) * .62f,
      shade(center), shade(edge), Shader.TileMode.CLAMP,
    )
    canvas.drawRoundRect(plate, radius, radius, fillPaint)
    fillPaint.shader = null
  }

  /** The rows, moved up by [scroll], in a menu [viewport] tall: when they go on past its foot, they fade there. */
  fun draw(canvas: Canvas, scroll: Float, viewport: Float) {
    val foreground = if (dark) Color.argb(245, 255, 255, 255) else Color.argb(235, 0, 0, 0)
    val muted = if (dark) Color.argb(140, 255, 255, 255) else Color.argb(153, 60, 60, 67)
    val destructive = if (dark) Color.rgb(255, 82, 84) else Color.rgb(220, 30, 48)
    val below = height - viewport - scroll
    val fades = below > 1f
    if (fades) canvas.saveLayer(0f, 0f, width, viewport, null) else canvas.save()
    val layer = canvas.saveCount
    canvas.save()
    canvas.translate(0f, -scroll)
    for (row in rows) {
      if (row.isSeparator) {
        fillPaint.color = if (dark) Color.argb(24, 255, 255, 255) else Color.argb(26, 0, 0, 0)
        val y = row.rect.centerY()
        val half = MenuMetrics.SeparatorStroke * unit / 2f
        canvas.drawRect(MenuMetrics.SeparatorInset * unit, y - half, width - MenuMetrics.SeparatorInset * unit, y + half, fillPaint)
        continue
      }
      if (row.isTile) {
        val tile = row.tile!!
        val r = min(MenuMetrics.TileCorner * unit, min(row.rect.width(), row.rect.height()) / 2f)
        if (tile.selected) {
          fillPaint.color = if (dark) Color.argb(46, 255, 255, 255) else Color.argb(28, 0, 0, 0)
          canvas.drawRoundRect(row.rect, r, r, fillPaint)
        }
        val tileColor = if (tile.selected) foreground else withAlpha(foreground, 0.88f)
        val cx = row.rect.centerX()
        val iconY = row.rect.top + row.rect.height() * 0.37f
        drawIcon(canvas, tile.icon, null, cx, iconY, MenuMetrics.TileIconSize, tileColor, IconStroke, tile.iconShape)
        tileLabelPaint.color = tileColor
        val labelY = row.rect.bottom - row.rect.height() * .2f
        canvas.drawText(row.title, 0, row.title.length, cx, labelY, tileLabelPaint)
        continue
      }
      val alpha = if (row.item.disabled) .38f else 1f
      val base = if (row.item.destructive) destructive else foreground
      val color = withAlpha(base, alpha)
      val left = textLeft()
      if (row.isHeading) {
        subtitlePaint.color = muted
        canvas.drawText(row.title, 0, row.title.length, left, row.rect.bottom - 16f * unit, subtitlePaint)
        continue
      }
      val centerY = row.rect.centerY()
      val iconX = MenuMetrics.IconCenter * unit
      if (hasIcon(row.item)) {
        drawIcon(canvas, row.item.icon, row.item.iconPath, iconX, centerY, MenuMetrics.IconSize, color, IconStroke, row.item.iconShape)
      }
      val endX = width - (MenuMetrics.TrailingInset + MenuMetrics.TrailingGlyph / 2f) * unit
      if (row.item.chevron) {
        drawIcon(canvas, "chevron_right", null, endX, centerY, MenuMetrics.TrailingGlyph, withAlpha(foreground, 0.6f * alpha), IconStroke)
      } else if (row.item.checked == true) {
        drawIcon(canvas, "check", null, endX, centerY, MenuMetrics.TrailingGlyph, color, IconStroke * 1.15f)
      }
      titlePaint.color = color
      val metrics = titlePaint.fontMetrics
      val detail = row.subtitle
      subtitlePaint.color = withAlpha(muted, alpha)
      if (detail != null && row.item.stacked) {
        canvas.drawText(row.title, 0, row.title.length, left, centerY + MenuMetrics.StackedTitle * unit, titlePaint)
        canvas.drawText(detail, 0, detail.length, left, centerY + MenuMetrics.StackedDetail * unit, subtitlePaint)
        continue
      }
      val baseline = centerY - (metrics.ascent + metrics.descent) / 2f
      canvas.drawText(row.title, 0, row.title.length, left, baseline, titlePaint)
      if (detail != null) {
        val x = width - trailing(row.item) - subtitlePaint.measureText(detail, 0, detail.length)
        canvas.drawText(detail, 0, detail.length, x, baseline, subtitlePaint)
      }
    }
    canvas.restore()
    if (fades) {
      // Gone by the last rows: the fade lessens as the foot comes, instead of going out at once.
      val strength = min(below / (MenuMetrics.Fade * unit), 1f)
      val top = viewport - MenuMetrics.Fade * unit
      fadePaint.shader = LinearGradient(0f, top, 0f, viewport, Color.TRANSPARENT, Color.argb((235 * strength).toInt(), 0, 0, 0), Shader.TileMode.CLAMP)
      canvas.drawRect(0f, top, width, viewport, fadePaint)
      fadePaint.shader = null
    }
    canvas.restoreToCount(layer - 1)
  }

  private fun withAlpha(color: Int, alpha: Float): Int =
    Color.argb((Color.alpha(color) * alpha).toInt(), Color.red(color), Color.green(color), Color.blue(color))

  private fun drawIcon(
    canvas: Canvas, name: String?, customPath: String?, centerX: Float, centerY: Float,
    size: Float, color: Int, weight: Float, shapePath: Path? = null,
  ) {
    val pixels = size * unit
    val scale = pixels / 24f
    iconMatrix.setScale(scale, scale)
    iconMatrix.postTranslate(centerX - pixels / 2f, centerY - pixels / 2f)
    iconPath.reset()
    if (shapePath != null) {
      shapePath.transform(iconMatrix, iconPath)
      fillPaint.color = color
      canvas.drawPath(iconPath, fillPaint)
      return
    }
    if (customPath != null) {
      val parsed = runCatching { PathParser.createPathFromPathData(customPath) }.getOrNull() ?: return
      parsed.transform(iconMatrix, iconPath)
      fillPaint.color = color
      canvas.drawPath(iconPath, fillPaint)
      return
    }
    val shape = GlassIcons.path(name ?: return) ?: return
    shape.transform(iconMatrix, iconPath)
    strokePaint.color = color
    strokePaint.strokeWidth = weight * unit
    canvas.drawPath(iconPath, strokePaint)
  }

  private companion object {
    @Volatile
    private var cachedTypefaces: MenuTypefaces? = null
    /** The stroke of the drawn icons, in design pixels: as heavy as the filled ones beside them. */
    const val IconStroke = 4.1f
    const val TitleTracking = -.012f
    const val PlateDark = .155f
    const val PlateShine = .03f
    const val PlateLight = .09f
  }
}
