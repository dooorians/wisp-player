package com.ikko.aura.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import com.ikko.aura.ui.theme.AuraFontFamily
import kotlin.math.roundToInt

/*
 * L'échelle du texte et la place de chaque chose dans une ligne de musique, en unités du design (voir designUnit). Écrites ici et nulle part ailleurs :
 * la ligne, ce qui la remplace pendant un chargement, l'image préparée d'avance et l'animation qui part d'elle lisent toutes les mêmes.
 * Les Réglages et la file du lecteur gardent les leurs.
 */

/** Une taille de texte par rôle. */
internal object TextScale {
    /** Le titre d'un album ou d'une playlist, sur sa page. */
    const val PAGE = 66f

    /** Un titre de section (Accueil, page artiste). */
    const val SECTION = 52f

    /** Un nom, un titre, le numéro d'un morceau. */
    const val NAME = 42f

    /** Ce qui est écrit sous un nom, une durée. */
    const val SUB = 34f
}

/** Une ligne avec une image. Les x sont depuis la marge de la page ([MARGIN]), les y depuis le haut de l'image. */
internal object ImageRowSize {
    const val MARGIN = 40f
    const val IMAGE = 120f

    /** Où commencent les mots, et le trait sous la ligne : au même endroit que ceux du mini-lecteur. */
    const val WORDS = 158f
    const val NAME_LINE = 54f
    const val NAME_BASELINE = 56f
    const val SUB_BASELINE = 101f

    /** Avec des traits, ou sans. */
    const val PITCH_LINED = 140f
    const val PITCH_PLAIN = 160f

    const val HAIRLINE = 2f

    /** Où commence l'image dans sa ligne : le trait, posé au bas de la ligne, est au milieu de l'espace entre deux images. */
    const val IMAGE_TOP_LINED = 9f
    const val IMAGE_TOP_PLAIN = 20f

    /** Où commence la première ligne d'une page de la bibliothèque : son image est à 240 du haut de l'écran. */
    const val LIST_TOP = 240f - IMAGE_TOP_LINED

    /** L'étoile grandit avec le nom, 28 pour 40. */
    const val STAR = 28f * TextScale.NAME / 40f
    const val NAME_GAP = 12f

    /** Trois lignes sous un même nom (la raison d'une recommandation) : elles se serrent autour du milieu de l'image. */
    const val THREE_NAME = 40f
    const val THREE_SUB = 80f
    const val THREE_EXTRA = 114f
}

/** Le titre d'une section de la page artiste, et sa flèche. Les y sont depuis le haut de son bloc. */
internal object SectionSize {
    const val LINE = 62f

    /** La ligne de base du titre : juste sous le trait des boutons, ou après une autre section. */
    const val BASELINE_FIRST = 44f
    const val BASELINE = 90f

    /** De cette ligne de base à la première ligne d'une liste, ou aux pochettes. */
    const val TO_LIST = 18f
    const val TO_CARDS = 43f

    const val ARROW = 55f
    const val ARROW_RISE = 23f

    /** Le dessin de la flèche s'arrête à 151/512 du bord de sa boîte : avancée d'autant, elle finit à la marge. */
    const val ARROW_SHORT = 151f / 512f
}

/** Le titre d'une section de l'accueil, et sa flèche, dans la hauteur de leur ligne. */
internal object HomeHeadSize {
    const val HEIGHT = 58f
    const val BASELINE = 49f
    const val ARROW = 40f
}

/** Le nom d'une carte et ce qui est écrit sous lui : leurs lignes de base, depuis le bas de la carte. */
internal object CardWordsSize {
    /** Une carte « À la une ». */
    const val BANNER_NAME = 75f
    const val BANNER_SUB = 27f

    /** Un dossier de la bibliothèque. */
    const val FOLDER_NAME = 67f
    const val FOLDER_SUB = 21f
}

/** Une tuile du haut de l'accueil : de la ligne de base du nom à la suivante. */
internal const val TILE_NAME_LINE = 50f

/** Sous une pochette, ce qui est écrit dans une grille : à deux colonnes, les tailles des listes ; à trois, les siennes. */
internal object GridCellSize {
    fun name(columns: Int) = if (columns == 2) TextScale.NAME else 34f
    fun nameLine(columns: Int) = if (columns == 2) 54f else 42f
    fun sub(columns: Int) = if (columns == 2) TextScale.SUB else 30f
    fun subLine(columns: Int) = if (columns == 2) 42f else 38f
    fun gap(columns: Int) = if (columns == 2) 15f else 12f
    fun star(columns: Int) = 26f * name(columns) / 34f
    fun weight(columns: Int) = if (columns == 2) FontWeight.Bold else FontWeight.ExtraBold
}

/** La fin d'une ligne de morceau, depuis la marge droite de la page (1040) : la durée finit à 976, le rond est centré sur 1013. */
internal object RowEndSpot {
    const val LENGTH_RIGHT = 64f
    const val MARK_MIDDLE = 27f

    /** Ce qui reste toujours entre les mots et la durée. */
    const val BEFORE = 24f
}

/** Une ligne d'album : un numéro, ou l'onde, puis le titre. Les x sont depuis la marge de la page. */
internal object NumberRowSize {
    const val PITCH = 140f

    /** Du trait sous les boutons à la première ligne. */
    const val FIRST_GAP = 10f
    const val NUMBER_MIDDLE = 27f
    const val TITLE = 78f

    /** Dès cent morceaux, pour toute la liste : trois chiffres tiennent sans toucher la marge. */
    const val NUMBER_MIDDLE_WIDE = 40f
    const val TITLE_WIDE = 104f

    /** Avec une deuxième ligne, le milieu de la ligne est à mi-chemin du haut des capitales du titre et du bas des invités : leurs lignes de base, depuis ce milieu. */
    const val TITLE_OF_TWO = -7f
    const val SUB_OF_TWO = 38f

    /** Le numéro et l'onde, sous le milieu exact : un chiffre monte plus haut que des minuscules, et à la même hauteur il paraît remonté. */
    const val NUMBER_LOWER = 2f

    const val WAVE_BAR = 6f
    const val WAVE_STEP = 9.4f
    const val WAVE_WIDTH = WAVE_STEP * 4 + WAVE_BAR
    const val WAVE_HEIGHT = 30f

    fun middle(wide: Boolean) = if (wide) NUMBER_MIDDLE_WIDE else NUMBER_MIDDLE
    fun title(wide: Boolean) = if (wide) TITLE_WIDE else TITLE
}

/** La hauteur d'un chiffre de la police, pour une taille de 1 : sa ligne de base est sous son milieu de la moitié. */
internal const val DIGIT_HEIGHT = 0.745f

/** De combien la ligne de base d'un chiffre de cette taille est sous le milieu de la ligne où il est centré. */
internal fun digitDrop(size: Float): Float = size * DIGIT_HEIGHT / 2f

/** Le texte de la ligne, sans le vide que la police met autour des lettres : seule sa ligne de base compte. Fait une fois par taille. */
@Composable
internal fun rowText(size: Float, line: Float, figures: Boolean = false): TextStyle {
    val fontSize = designSp(size)
    val lineHeight = designSp(line)
    return remember(fontSize, lineHeight, figures) {
        TextStyle(
            fontFamily = AuraFontFamily, fontWeight = FontWeight.Bold, fontSize = fontSize, lineHeight = lineHeight,
            fontFeatureSettings = if (figures) com.ikko.aura.ui.theme.TABULAR_NUMBERS else null,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        )
    }
}

@Composable internal fun rowNameText(): TextStyle = rowText(TextScale.NAME, ImageRowSize.NAME_LINE)
@Composable internal fun rowSubText(): TextStyle = rowText(TextScale.SUB, 42f)
@Composable internal fun rowFigureText(size: Float = TextScale.SUB): TextStyle = rowText(size, size * 1.24f, figures = true)

/** Un nombre dont le milieu des chiffres, et non celui de sa boîte, est au milieu de la ligne. */
internal fun Modifier.digitsInMiddle(size: Float, u: Dp): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints)
    val drop = (u * digitDrop(size)).toPx()
    layout(p.width, p.height) { p.place(0, (p.height / 2f + drop - p.baseline()).roundToInt()) }
}

/**
 * De combien une étoile posée à côté d'un nom de cette taille descend sous le milieu de sa ligne. Ce milieu est celui des accents et des jambages, pas
 * celui des lettres : l'étoile y paraissait remontée. Son milieu vient à 0,29 au-dessus de la ligne de base, entre celui des minuscules et celui des capitales.
 */
internal fun starDrop(name: Float): Float = name * (0.408f - 0.29f)

/** Un texte posé par sa ligne de base dans une hauteur fixe : sa taille peut changer, ni elle ni ce qui l'entoure ne bougent. */
internal fun Modifier.onBaseline(height: Dp, baseline: Dp): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    layout(p.width, height.roundToPx()) { p.place(0, (baseline.toPx() - p.baseline()).roundToInt()) }
}

/** Un nom d'une ligne ou de deux, au milieu de la hauteur donnée : du haut des capitales de la première à la ligne de base de la dernière. */
internal fun Modifier.lettersInMiddle(size: Float, u: Dp): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minHeight = 0))
    val first = p.baseline()
    val last = p[LastBaseline].let { if (it == AlignmentLine.Unspecified) first else it }
    val height = constraints.maxHeight
    layout(p.width, height) { p.place(0, (height / 2f + (u * digitDrop(size)).toPx() - (first + last) / 2f).roundToInt()) }
}

/** Le nom d'une carte et ce qui est écrit sous lui, au bas de la place donnée, chacun posé par sa ligne de base (voir [CardWordsSize]). */
@Composable
internal fun WordsOnFoot(name: Float, sub: Float, modifier: Modifier = Modifier, words: @Composable () -> Unit) {
    val u = designUnit()
    Layout(content = words, modifier = modifier) { measurables, c ->
        val room = Constraints(maxWidth = c.maxWidth)
        val lines = measurables.map { it.measure(room) }
        val height = (u * CARD_WORDS_HEIGHT).roundToPx()
        layout(c.maxWidth, height) {
            lines.forEachIndexed { i, p -> p.place(0, (height - (u * if (i == 0) name else sub).toPx() - p.baseline()).roundToInt()) }
        }
    }
}

private const val CARD_WORDS_HEIGHT = 130f

private fun Placeable.baseline(): Int = this[FirstBaseline].let { if (it == AlignmentLine.Unspecified) height else it }

/** Le trait entre deux lignes, dessiné : de la place des mots à la marge. */
internal fun Modifier.rowHairline(u: Dp, start: Float = ImageRowSize.WORDS, alpha: Float = 0.16f): Modifier = drawBehind {
    val h = (u * ImageRowSize.HAIRLINE).toPx()
    val x = (u * start).toPx()
    drawRect(Color.White.copy(alpha = alpha), Offset(x, size.height - h), Size((size.width - x).coerceAtLeast(0f), h))
}

/**
 * Ce qu'il y a dans une ligne avec une image : l'image, le nom et ce qui le suit, la ligne sous lui, une troisième si besoin, et la fin.
 * Une seule mise en page pour toute la ligne : les mots sont posés par leur ligne de base, la fin est centrée sur le milieu de l'image.
 * [lined] : avec un trait sous elle, ou sans. Un nom seul est au milieu de l'image.
 */
@Composable
internal fun ImageRow(
    lined: Boolean,
    modifier: Modifier = Modifier,
    image: @Composable () -> Unit,
    name: @Composable () -> Unit,
    sub: @Composable () -> Unit = {},
    extra: (@Composable () -> Unit)? = null,
    end: @Composable () -> Unit = {},
) {
    val u = designUnit()
    Layout(
        contents = listOf(image, name, sub, extra ?: {}, end),
        modifier = modifier,
    ) { (images, names, subs, extras, ends), c ->
        fun px(v: Float) = (u * v).toPx()
        val height = px(if (lined) ImageRowSize.PITCH_LINED else ImageRowSize.PITCH_PLAIN).roundToInt()
        val side = px(ImageRowSize.IMAGE).roundToInt()
        val pictures = images.map { it.measure(Constraints.fixed(side, side)) }
        val tail = ends.map { it.measure(Constraints(maxHeight = height)) }
        val tailWidth = tail.sumOf { it.width }
        val left = px(ImageRowSize.WORDS).roundToInt()
        val room = Constraints(maxWidth = (c.maxWidth - left - tailWidth - if (tailWidth > 0) px(RowEndSpot.BEFORE).roundToInt() else 0).coerceAtLeast(0))
        val nameP = names.map { it.measure(room) }
        val subP = subs.map { it.measure(room) }
        val extraP = extras.map { it.measure(room) }
        val three = extraP.isNotEmpty()
        layout(c.maxWidth, height) {
            val top = px(if (lined) ImageRowSize.IMAGE_TOP_LINED else ImageRowSize.IMAGE_TOP_PLAIN).roundToInt()
            pictures.forEach { it.place(0, top) }
            fun onLine(p: Placeable, y: Float) = p.place(left, top + px(y).roundToInt() - p.baseline())
            val nameLine = when {
                three -> ImageRowSize.THREE_NAME
                subP.isEmpty() -> ImageRowSize.IMAGE / 2f + digitDrop(TextScale.NAME)
                else -> ImageRowSize.NAME_BASELINE
            }
            nameP.forEach { onLine(it, nameLine) }
            subP.forEach { onLine(it, if (three) ImageRowSize.THREE_SUB else ImageRowSize.SUB_BASELINE) }
            extraP.forEach { onLine(it, ImageRowSize.THREE_EXTRA) }
            var x = c.maxWidth - tailWidth
            tail.forEach { it.place(x, top + (side - it.height) / 2); x += it.width }
        }
    }
}

/**
 * Ce qu'il y a dans une ligne d'album : le numéro ou l'onde, le titre et ce qui le suit, ses invités dessous s'il y en a, et la fin.
 * Le titre est au milieu de la ligne ; avec des invités, c'est le bloc des deux textes qui y est, et le numéro et la fin restent au milieu, entre
 * les deux. La durée finit en bas à la hauteur du titre : centrée comme lui mais plus petite, elle paraissait posée trop haut.
 */
@Composable
internal fun NumberRow(
    wide: Boolean,
    modifier: Modifier = Modifier,
    /** Vrai pour l'onde : c'est elle qui est centrée ; pour un numéro, ce sont ses chiffres. */
    wave: Boolean,
    number: @Composable () -> Unit,
    title: @Composable () -> Unit,
    sub: (@Composable () -> Unit)?,
    end: @Composable () -> Unit,
) {
    val u = designUnit()
    Layout(
        contents = listOf(number, title, sub ?: {}, end),
        modifier = modifier,
    ) { (numbers, titles, subs, ends), c ->
        fun px(v: Float) = (u * v).toPx()
        val height = px(NumberRowSize.PITCH).roundToInt()
        val tail = ends.map { it.measure(Constraints(maxHeight = height)) }
        val tailWidth = tail.sumOf { it.width }
        val left = px(NumberRowSize.title(wide)).roundToInt()
        val room = Constraints(maxWidth = (c.maxWidth - left - tailWidth - if (tailWidth > 0) px(RowEndSpot.BEFORE).roundToInt() else 0).coerceAtLeast(0))
        val numberP = numbers.map { it.measure(Constraints()) }
        val titleP = titles.map { it.measure(room) }
        val subP = subs.map { it.measure(room) }
        val drop = px(digitDrop(TextScale.NAME))
        val base = (height / 2f + drop).roundToInt()
        val middle = base - drop
        val lower = px(NumberRowSize.NUMBER_LOWER).roundToInt()
        val endMiddle = base - px(digitDrop(TextScale.SUB))
        val titleBase = if (subP.isEmpty()) base else (height / 2f + px(NumberRowSize.TITLE_OF_TWO)).roundToInt()
        layout(c.maxWidth, height) {
            numberP.forEach {
                it.place(
                    (px(NumberRowSize.middle(wide)) - it.width / 2f).roundToInt(),
                    lower + if (wave) (middle - it.height / 2f).roundToInt() else base - it.baseline(),
                )
            }
            titleP.forEach { it.place(left, titleBase - it.baseline()) }
            subP.forEach { it.place(left, (height / 2f + px(NumberRowSize.SUB_OF_TWO)).roundToInt() - it.baseline()) }
            var x = c.maxWidth - tailWidth
            tail.forEach { it.place(x, (endMiddle - it.height / 2f).roundToInt()); x += it.width }
        }
    }
}

/** Un nom et ce qui le suit sur sa ligne (l'étoile, « Hi-Res ») : la ligne de base est celle du nom, l'étoile est centrée sur ses lettres. */
@Composable
internal fun RowName(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val u = designUnit()
    androidx.compose.foundation.layout.Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(u * ImageRowSize.NAME_GAP),
        content = content,
    )
}

/**
 * Le titre d'une section de la page artiste, marges comprises. [first] : le premier sous le trait des boutons ; [overList] : une liste suit, pas des
 * pochettes ; [arrow] : la couleur de sa flèche, ou rien si elle n'ouvre rien.
 */
@Composable
internal fun SectionTitle(text: String, color: Color, arrow: Color?, first: Boolean, overList: Boolean, modifier: Modifier = Modifier) {
    val u = designUnit()
    Layout(
        contents = listOf(
            { androidx.compose.material3.Text(text, color = color, style = rowText(TextScale.SECTION, SectionSize.LINE), letterSpacing = designSp(TextScale.SECTION * -0.02f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
            { if (arrow != null) androidx.compose.material3.Icon(com.ikko.aura.ui.theme.CupertinoIcons.ChevronRight, contentDescription = null, tint = arrow) },
        ),
        modifier = modifier,
    ) { (words, arrows), c ->
        fun px(v: Float) = (u * v).toPx()
        val margin = px(ImageRowSize.MARGIN).roundToInt()
        val side = px(SectionSize.ARROW).roundToInt()
        val icon = arrows.map { it.measure(Constraints.fixed(side, side)) }
        val room = (c.maxWidth - margin * 2 - icon.sumOf { it.width }).coerceAtLeast(0)
        val title = words.map { it.measure(Constraints(maxWidth = room)) }
        val base = px(if (first) SectionSize.BASELINE_FIRST else SectionSize.BASELINE).roundToInt()
        layout(c.maxWidth, base + px(if (overList) SectionSize.TO_LIST else SectionSize.TO_CARDS).roundToInt()) {
            title.forEach { it.place(margin, base - it.baseline()) }
            icon.forEach {
                it.place((c.maxWidth - margin - side + side * SectionSize.ARROW_SHORT).roundToInt(), (base - px(SectionSize.ARROW_RISE) - side / 2f).roundToInt())
            }
        }
    }
}
