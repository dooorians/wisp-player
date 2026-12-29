package com.ikko.aura.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Les places demandées le 27 décembre 2026, en unités de l'écran de 1080 : une mesure changée par mégarde se voit ici. */
class MusicRowsTest {
    private val eps = 0.01f

    @Test fun `une taille par role`() =
        assertEquals(listOf(66f, 52f, 42f, 34f), listOf(TextScale.PAGE, TextScale.SECTION, TextScale.NAME, TextScale.SUB))

    @Test fun `ligne avec image`() = with(ImageRowSize) {
        assertEquals(120f, IMAGE, eps)
        assertEquals(198f, MARGIN + WORDS, eps)
        assertEquals("premiere image a 240 du haut", 240f, LIST_TOP + IMAGE_TOP_LINED, eps)
        // Le trait est au milieu de l'espace entre deux images.
        val gap = PITCH_LINED - IMAGE
        val fromImage = PITCH_LINED - HAIRLINE - (IMAGE_TOP_LINED + IMAGE)
        assertEquals((gap - HAIRLINE) / 2, fromImage, eps)
        assertEquals("40 entre deux images sans trait", 40f, PITCH_PLAIN - IMAGE, eps)
        assertEquals("premiere image 20 sous les boutons", 20f, IMAGE_TOP_PLAIN, eps)
        assertEquals("l'etoile grandit avec le nom", TextScale.NAME / 40f, STAR / 28f, eps)
    }

    @Test fun `fin de ligne`() {
        assertEquals(976f, 1040f - RowEndSpot.LENGTH_RIGHT, eps)
        assertEquals(1013f, 1040f - RowEndSpot.MARK_MIDDLE, eps)
    }

    @Test fun `ligne d'album`() = with(NumberRowSize) {
        assertEquals(67f, ImageRowSize.MARGIN + middle(false), eps)
        assertEquals(118f, ImageRowSize.MARGIN + title(false), eps)
        assertEquals(43.6f, WAVE_WIDTH, eps)
        // Avec des invités : autant au-dessus du milieu (le haut des capitales du titre) qu'au-dessous (le bas des invités).
        assertEquals(SUB_OF_TWO, DIGIT_HEIGHT * TextScale.NAME - TITLE_OF_TWO, 0.5f)
        // Trois chiffres, les plus larges de la police (0,654 chacun) : ni sur la marge, ni sur le titre.
        val half = 3 * 0.654f * TextScale.NAME / 2
        assertTrue(middle(true) - half >= -1.5f)
        assertTrue(middle(true) + half <= title(true) - 16f)
    }

    @Test fun `titre de section de la page artiste`() = with(SectionSize) {
        // Du haut du bloc à la première pochette : 71, comme sur la maquette (867 à 938).
        assertEquals(71f, BASELINE_FIRST + TO_LIST + ImageRowSize.IMAGE_TOP_LINED, eps)
    }

    @Test fun `grille a deux colonnes`() = with(GridCellSize) {
        assertEquals(TextScale.NAME, name(2), eps)
        assertEquals(TextScale.SUB, sub(2), eps)
        // D'une rangée à la suivante : 630, soit 17 de plus à une unité près.
        assertEquals(630f, 487f + gap(2) + nameLine(2) + subLine(2) + 32f, eps)
        // À trois colonnes, rien n'a bougé.
        assertEquals(listOf(34f, 42f, 30f, 38f, 12f, 26f), listOf(name(3), nameLine(3), sub(3), subLine(3), gap(3), star(3)))
    }

    @Test fun `l'etoile est posee sur les lettres`() {
        val name = TextScale.NAME
        // Son milieu au-dessus de la ligne de base : entre celui des minuscules (0,268) et celui des capitales (0,355).
        val middle = 0.408f * name - starDrop(name)
        assertTrue(middle > 0.268f * name && middle < 0.355f * name)
        // Et elle ne descend pas sous les lettres : son dessin fait 456 sur 512 de sa boîte.
        assertTrue(middle - ImageRowSize.STAR * 456f / 512f / 2f > -1.5f)
    }

    @Test fun `titre de section de l'accueil`() = with(HomeHeadSize) {
        // Le milieu du titre et celui de la flèche, à un cheveu près ; et rien ne dépasse de la ligne, jambages compris.
        assertEquals(HEIGHT / 2, BASELINE - digitDrop(TextScale.SECTION), 1.5f)
        assertTrue(BASELINE + 0.222f * TextScale.SECTION <= HEIGHT + 3f)
    }

    @Test fun `cartes et dossiers`() = with(CardWordsSize) {
        // Le nom remonté de 4 et le texte du dessous descendu de 3 (949 et 990 d'une carte dont le bas est à 1020 ; 423 et 462 pour 486).
        assertEquals(listOf(945f, 993f), listOf(1020f - BANNER_NAME, 1020f - BANNER_SUB))
        assertEquals(listOf(419f, 465f), listOf(486f - FOLDER_NAME, 486f - FOLDER_SUB))
        // Les jambages du nom ne touchent pas les capitales du dessous.
        assertTrue(BANNER_NAME - 0.222f * TextScale.NAME > BANNER_SUB + DIGIT_HEIGHT * TextScale.SUB)
        assertTrue(FOLDER_NAME - 0.222f * TextScale.NAME > FOLDER_SUB + DIGIT_HEIGHT * TextScale.SUB)
    }

    @Test fun `un nom de deux lignes tient dans sa tuile`() {
        assertTrue(TILE_NAME_LINE + DIGIT_HEIGHT * TextScale.NAME < 130f)
    }
}
