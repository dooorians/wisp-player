package com.ikko.aura.ui.components

import androidx.compose.animation.core.VectorConverter
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageWindowTest {
    private val cover = Rect(382f, 660f, 698f, 976f)
    private val w = 1080f
    private val h = 1240f

    private fun near(want: Rect, got: Rect) {
        assertEquals(want.left, got.left, 0.01f); assertEquals(want.top, got.top, 0.01f)
        assertEquals(want.right, got.right, 0.01f); assertEquals(want.bottom, got.bottom, 0.01f)
    }

    @Test fun `la fenetre va de l element a l ecran entier`() {
        near(cover, WindowMath.frame(cover, w, h, 0f))
        near(Rect(0f, 0f, w, h), WindowMath.frame(cover, w, h, 1f))
        near(Rect(191f, 330f, 889f, 1108f), WindowMath.frame(cover, w, h, 0.5f))
    }

    @Test fun `la page mise a la largeur de la fenetre la couvre toujours`() {
        for (i in 0..100) {
            val f = WindowMath.frame(cover, w, h, i / 100f)
            assertTrue(h * f.width / w >= f.height - 0.01f)
        }
    }

    @Test fun `au rebond seule la taille depasse et le centre reste sur l element`() {
        val f = WindowMath.frame(cover, w, h, 0f, -0.0174f)
        assertEquals(cover.center.x, f.center.x, 0.01f)
        assertEquals(cover.center.y, f.center.y, 0.01f)
        // Environ 4 % sous la taille finale.
        assertEquals(0.96f, f.width / cover.width, 0.01f)
    }

    @Test fun `les coins montent a 58 puis disparaissent`() {
        assertEquals(20f, WindowMath.corner(20f, 1f, 0f), 0.01f)
        assertEquals(58f, WindowMath.corner(20f, 1f, 0.45f), 0.01f)
        assertEquals(58f, WindowMath.corner(20f, 1f, 0.78f), 0.01f)
        assertEquals(0f, WindowMath.corner(20f, 1f, 1f), 0.01f)
    }

    @Test fun `la page se montre et s efface aux moments voulus`() {
        assertEquals(0f, WindowMath.pageAlpha(WindowKind.Cover, 0.05f, false), 0f)
        assertEquals(1f, WindowMath.pageAlpha(WindowKind.Cover, 0.36f, false), 0f)
        assertEquals(0f, WindowMath.pageAlpha(WindowKind.Cover, 0.07f, true), 0f)
        assertEquals(1f, WindowMath.pageAlpha(WindowKind.Cover, 0.46f, true), 0f)
        assertEquals(0f, WindowMath.captionAlpha(WindowKind.Cover, 0.15f, false), 0f)
        assertEquals(1f, WindowMath.oldGlass(0f, false), 0f)
        assertEquals(0f, WindowMath.oldGlass(0.30f, false), 0f)
        assertEquals(1f, WindowMath.oldGlass(1f, true), 0f)
        assertEquals(0f, WindowMath.oldGlass(0.70f, true), 0f)
    }

    @Test fun `la page de derriere recule et revient`() {
        assertEquals(1f, WindowMath.behindScale(0f, false), 0f)
        assertEquals(0.975f, WindowMath.behindScale(1f, false), 0.0001f)
        assertEquals(0.97f, WindowMath.behindScale(1f, true), 0.0001f)
        assertEquals(1f, WindowMath.behindScale(0f, true), 0f)
        assertEquals(0.24f, WindowMath.dim(1f), 0f)
    }

    @Test fun `revenir en pleine ouverture ne fait pas de saut`() {
        for (p0 in listOf(0.1f, 0.3f, 0.5f, 0.9f)) {
            val then = WindowMath.behindScale(p0, false)
            assertEquals(then, WindowMath.takenUp({ WindowMath.behindScale(it, true) }, then, p0, p0), 0.0001f)
            assertEquals(1f, WindowMath.takenUp({ WindowMath.behindScale(it, true) }, then, 0f, p0), 0.0001f)
            val seen = WindowMath.pageAlpha(WindowKind.Cover, p0, false)
            assertEquals(seen, WindowMath.takenUp({ WindowMath.pageAlpha(WindowKind.Cover, it, true) }, seen, p0, p0), 0.0001f)
            assertEquals(0f, WindowMath.takenUp({ WindowMath.pageAlpha(WindowKind.Cover, it, true) }, seen, 0f, p0), 0.0001f)
        }
    }

    @Test fun `l image est coupee au milieu`() {
        assertArrayEquals(intArrayOf(0, 0, 316, 316), WindowMath.crop(316, 316, 500f, 500f))
        assertArrayEquals(intArrayOf(75, 0, 150, 300), WindowMath.crop(300, 300, 100f, 200f))
    }

    @Test fun `aucune ombre au depart ni a l arrivee`() {
        assertEquals(0f, WindowMath.shadow(0f), 0f)
        assertEquals(0f, WindowMath.shadow(1f), 0f)
        assertEquals(1f, WindowMath.shadow(0.5f), 0f)
    }

    @Test fun `chaque sorte de depart a ses moments`() {
        assertEquals(0f, WindowMath.pageAlpha(WindowKind.Banner, 0.10f, false), 0f); assertEquals(1f, WindowMath.pageAlpha(WindowKind.Banner, 0.40f, false), 0f)
        assertEquals(0f, WindowMath.pageAlpha(WindowKind.Banner, 0.12f, true), 0f); assertEquals(1f, WindowMath.pageAlpha(WindowKind.Banner, 0.48f, true), 0f)
        assertEquals(0f, WindowMath.pageAlpha(WindowKind.Card, 0.18f, false), 0f); assertEquals(1f, WindowMath.pageAlpha(WindowKind.Card, 0.56f, false), 0f)
        assertEquals(0f, WindowMath.pageAlpha(WindowKind.Card, 0.03f, true), 0f); assertEquals(1f, WindowMath.pageAlpha(WindowKind.Card, 0.56f, true), 0f)
        assertEquals(0f, WindowMath.pageAlpha(WindowKind.Round, 0.08f, false), 0f); assertEquals(1f, WindowMath.pageAlpha(WindowKind.Round, 0.50f, false), 0f)
        assertEquals(0f, WindowMath.pageAlpha(WindowKind.Round, 0.10f, true), 0f); assertEquals(1f, WindowMath.pageAlpha(WindowKind.Round, 0.56f, true), 0f)
        assertEquals(0f, WindowMath.captionAlpha(WindowKind.Card, 0.24f, false), 0f)
        assertEquals(0f, WindowMath.captionAlpha(WindowKind.Card, 0.56f, true), 0f)
        assertEquals(1f, WindowMath.captionAlpha(WindowKind.Card, 0.03f, true), 0f)
    }

    @Test fun `la pochette d une carte va de sa place a celle de la page`() {
        val from = Rect(50f, 310f, 180f, 440f)
        val to = Rect(40f, 200f, 280f, 440f)
        near(from, WindowMath.cardCover(from, to, 0f))
        near(to, WindowMath.cardCover(from, to, 1f))
        val card = Rect(40f, 300f, 530f, 450f)
        near(card, WindowMath.cardFrame(card, w, h, 0f, 0f))
        near(Rect(0f, 0f, w, h), WindowMath.cardFrame(card, w, h, 1f, 1f))
        // La pochette reste dans la fenetre tout du long.
        for (i in 0..100) for (back in listOf(false, true)) {
            val p = i / 100f
            val f = WindowMath.cardFrame(card, w, h, p, WindowMath.foot(WindowKind.Card, p, back))
            val c = WindowMath.cardCover(from, to, p)
            assertTrue("p=$p", c.left >= f.left && c.top >= f.top && c.bottom <= f.bottom + 0.01f && c.right <= f.right)
        }
    }

    @Test fun `au retour la fenetre se referme sur la carte avant d y arriver`() {
        val from = Rect(50f, 310f, 180f, 440f)
        val to = Rect(40f, 200f, 280f, 440f)
        val card = Rect(40f, 300f, 530f, 450f)
        assertEquals(card.bottom, WindowMath.cardFoot(card, from, WindowMath.cardCover(from, to, 0f)), 0.01f)
        assertEquals(0f, WindowMath.closes(1f), 0f)
        assertEquals(1f, WindowMath.closes(0f), 0f)
        // Plus rien de la page, ni de sa couleur, une fois refermee.
        assertEquals(0f, WindowMath.pageToCard(0.02f), 0f)
        assertEquals(0f, WindowMath.pageAlpha(WindowKind.Card, 0.03f, true), 0f)
        // Sa pochette, dans la fenetre large comme la carte, est a sa place dans la carte.
        assertEquals(from, WindowMath.within(card, card, from))
        for (i in 0..100) {
            val cover = WindowMath.cardCover(from, to, i / 100f)
            assertTrue(WindowMath.cardFoot(card, from, cover) >= cover.bottom)
        }
    }

    @Test fun `un raccourci qui se referme n est jamais un grand panneau vide`() {
        val card = Rect(550f, 416f, 1040f, 566f)
        // Des que la page s est effacee, la fenetre a la forme de la carte, d ou qu elle soit lachee.
        for (i in 0..100) {
            val p = i / 100f
            if (WindowMath.pageAlpha(WindowKind.Card, p, true) > 0.05f) continue
            val frame = WindowMath.closedOn(WindowMath.cardFrame(card, w, h, p, WindowMath.foot(WindowKind.Card, p, true)), card, WindowMath.closes(p))
            assertTrue("a $p : ${frame.height}", frame.height <= card.height * frame.width / card.width * 1.15f)
        }
        assertEquals(card, WindowMath.closedOn(card, card, 1f))
    }

    @Test fun `entre la page et le raccourci il y a toujours quelque chose d ecrit`() {
        for (i in 0..100) {
            val p = i / 100f
            val page = WindowMath.pageAlpha(WindowKind.Card, p, true)
            val words = WindowMath.cardWords(WindowMath.captionAlpha(WindowKind.Card, p, true), page)
            assertTrue("a $p : $page et $words", maxOf(page, words) >= 0.6f)
        }
    }

    @Test fun `un raccourci qui se referme ne change ni de titre ni de couleur d un coup`() {
        var before = 1f
        for (i in 100 downTo 0) {
            val p = i / 100f
            // Le titre reste sur celui de la page jusqu a ce que celui-ci se soit presque efface.
            if (WindowMath.titleLeft(p) > 0.2f) assertEquals("a $p", 0f, WindowMath.titleHome(p), 0.05f)
            // La page est encore toute la tant que la fenetre est grande, et sa hauteur s en va petit a petit.
            if (p >= 0.56f) assertEquals("a $p", 1f, WindowMath.pageAlpha(WindowKind.Card, p, true), 0f)
            if (i > 0) assertTrue("a $p", WindowMath.closes(p - 0.01f) - WindowMath.closes(p) < 0.011f)
        }
        // Image par image, a 96 par seconde, sur le ressort du retour : la couleur ne change jamais d un coup.
        for (i in 0..60) {
            val t = i / 96f * kotlin.math.sqrt(WindowMath.BACK_STIFFNESS)
            val colour = WindowMath.pageToCard((1f + t) * kotlin.math.exp(-t))
            assertTrue("image $i : $before $colour", before - colour in 0f..0.12f)
            before = colour
        }
        assertEquals(0f, before, 0f)
        assertEquals(1f, WindowMath.titleHome(0f), 0f)
        val page = WindowMath.TitleAt(320f, 240f, 66f); val card = WindowMath.TitleAt(700f, 470f, 38f)
        val at = WindowMath.titleBetween(page, card, 0.5f)
        assertEquals(510f, at.x, 0.01f); assertEquals(355f, at.y, 0.01f); assertEquals(52f, at.font, 0.01f)
    }

    @Test fun `la page qui glisse part du bord droit et l ancienne recule d un tiers`() {
        assertEquals(1080f, WindowMath.slideX(1080f, 0f), 0f)
        assertEquals(0f, WindowMath.slideX(1080f, 1f), 0f)
        assertEquals(-324f, WindowMath.slideUnderX(1080f, 1f), 0.01f)
        assertEquals(0.10f, WindowMath.slideDim(1f), 0.0001f)
        assertEquals(58f, WindowMath.slideCorner(1f, 0.93f), 0.01f)
        assertEquals(0f, WindowMath.slideCorner(1f, 1f), 0f)
    }

    @Test fun `l ombre du glissement n est la ni a la premiere ni a la derniere image`() {
        for (q in floatArrayOf(0f, 0.03f, 1f)) assertEquals(0f, WindowMath.slideShadow(q), 0.0001f)
        assertEquals(1f, WindowMath.slideShadow(0.5f), 0.0001f)
    }

    @Test fun `plus le geste est vif plus la page qui glisse part vite`() {
        assertEquals(WindowMath.SLIDE_STIFFNESS, WindowMath.slideOutStiffness(0f), 0f)
        assertEquals(WindowMath.SLIDE_STIFFNESS, WindowMath.slideOutStiffness(-2f), 0f)
        assertTrue(WindowMath.slideOutStiffness(1f) > WindowMath.slideOutStiffness(0.5f))
        assertTrue(WindowMath.slideOutStiffness(4f) > WindowMath.slideOutStiffness(1f))
    }

    @Test fun `la photo d un artiste garde ses proportions`() {
        val round = WindowMath.wholePicture(Rect(100f, 500f, 416f, 816f), 1000, 1000)
        near(Rect(100f, 500f, 416f, 816f), round)
        val page = WindowMath.wholePicture(Rect(0f, 0f, 1080f, 900f), 1000, 1000)
        near(Rect(0f, -90f, 1080f, 990f), page)
        val half = WindowMath.between(round, page, 0.5f)
        assertEquals(half.width, half.height, 0.01f)
    }

    @Test fun `le rebond prend la carte entiere de moins de 2 pour cent`() {
        assertEquals(1f, WindowMath.rebound(WindowKind.Card, 490f, w, 0.4f, 0.4f), 0f)
        assertEquals(0.982f, WindowMath.rebound(WindowKind.Card, 490f, w, 0f, -0.0077f), 0.003f)
        assertEquals(0.982f, WindowMath.rebound(WindowKind.Card, 1000f, w, 0f, -0.0077f), 0.003f)
        assertEquals(0.986f, WindowMath.rebound(WindowKind.Banner, 490f, w, 0f, -0.0077f), 0.003f)
    }

    private val folder = Rect(40f, 560f, 530f, 796f)

    @Test fun `le dossier va de sa place a l ecran entier et revient plus vite par le bas`() {
        near(folder, WindowMath.folderFrame(folder, w, h, 0f, WindowMath.foot(WindowKind.Folder, 0f, true)))
        near(Rect(0f, 0f, w, h), WindowMath.folderFrame(folder, w, h, 1f, WindowMath.foot(WindowKind.Folder, 1f, false)))
        assertEquals(0.5f, WindowMath.foot(WindowKind.Folder, 0.5f, false), 0.001f)
        assertEquals(0.379f, WindowMath.foot(WindowKind.Folder, 0.5f, true), 0.001f)
    }

    @Test fun `les pochettes partent de l appui et sont deja rentrees au retour`() {
        assertEquals(0.4f, WindowMath.fanOut(0f, 0.4f), 0f)
        assertEquals(1.45f, WindowMath.fanOut(0.42f, 0.4f), 0.001f)
        for (i in 0..100) assertEquals(0f, WindowMath.fanBack(1.45f, i / 100f, 1f), 0f)
        // Called back in the middle of the opening: no jump, and in before it lands.
        assertEquals(1.2f, WindowMath.fanBack(1.2f, 0.3f, 0.3f), 0.001f)
        assertEquals(0f, WindowMath.fanBack(1.2f, 0.15f, 0.3f), 0.001f)
    }

    @Test fun `le nom du dossier s efface et revient sur les bons intervalles`() {
        assertEquals(1f, WindowMath.captionAlpha(WindowKind.Folder, 0f, false), 0f)
        assertEquals(0f, WindowMath.captionAlpha(WindowKind.Folder, 0.15f, false), 0.001f)
        assertEquals(0f, WindowMath.captionAlpha(WindowKind.Folder, 0.25f, true), 0.001f)
        assertEquals(1f, WindowMath.captionAlpha(WindowKind.Folder, 0.04f, true), 0.001f)
        assertEquals(0f, WindowMath.pageAlpha(WindowKind.Folder, 0.12f, false), 0f)
        assertEquals(1f, WindowMath.pageAlpha(WindowKind.Folder, 0.48f, true), 0f)
    }

    @Test fun `la barre s efface au dessus d un element coupe`() {
        assertEquals(1f, WindowMath.header(0.05f), 0f)
        assertEquals(0.5f, WindowMath.header(0.175f), 0.001f)
        assertEquals(0f, WindowMath.header(0.30f), 0f)
    }

    @Test fun `un element coupe part de sa vraie place, hors de l ecran`() {
        near(Rect(40f, -90f, 530f, 146f), WindowMath.folderFrame(Rect(40f, -90f, 530f, 146f), w, h, 0f, 0f))
        near(Rect(40f, 1100f, 356f, 1416f), WindowMath.frame(Rect(40f, 1100f, 356f, 1416f), w, h, 0f))
    }

    private fun at(ms: Int, damping: Float, stiffness: Float): Float = androidx.compose.animation.core.TargetBasedAnimation(
        androidx.compose.animation.core.spring(damping, stiffness, WindowMath.THRESHOLD),
        Float.VectorConverter, 0f, 1f,
    ).getValueFromNanos(ms * 1_000_000L)

    /** Tuned against the 2026-12-29 Apple Music screen recording (open ~199ms 95%, close ~170ms 95%). */
    @Test
    fun `l ouverture suit la courbe d Apple Music et le retour la devance un peu`() {
        listOf(42 to 0.26f, 83 to 0.59f, 125 to 0.79f, 167 to 0.91f, 208 to 0.96f).forEach { (ms, done) ->
            assertEquals("ouverture a $ms ms", done, at(ms, WindowMath.OPEN_DAMPING, WindowMath.OPEN_STIFFNESS), 0.04f)
        }
        listOf(42 to 0.25f, 83 to 0.61f, 125 to 0.84f, 167 to 0.94f).forEach { (ms, done) ->
            assertTrue("retour a $ms ms", at(ms, WindowMath.SIZE_DAMPING, WindowMath.SIZE_STIFFNESS) in done..done + 0.10f)
        }
        val top = (0..700).maxOf { at(it, WindowMath.SIZE_DAMPING, WindowMath.SIZE_STIFFNESS) }
        assertTrue(top in 1.004f..1.010f)
    }

    @Test
    fun `la page reste sous le doigt qui la tire`() {
        near(Rect(0f, 0f, w, h), WindowMath.held(w, h, 30f, 600f, 30f, 600f))
        listOf(130f to 600f, 700f to 900f, 1000f to 200f).forEach { (x, y) ->
            val r = WindowMath.held(w, h, 30f, 600f, x, y)
            val k = r.width / w
            assertEquals(x, r.left + 30f * k, 0.01f)
            assertEquals(y, r.top + 600f * k, 0.01f)
            assertEquals(h / w, r.height / r.width, 0.001f)
            assertTrue(k in 0.66f..1f)
        }
        // From the right edge too.
        assertEquals(400f, WindowMath.held(w, h, 1050f, 600f, 400f, 600f).let { it.left + 1050f * it.width / w }, 0.01f)
    }

    @Test
    fun `ramenee vite la page ne depasse pas sa place`() {
        val v = WindowMath.noFurther(-5000f, 200f)
        val anim = androidx.compose.animation.core.TargetBasedAnimation(
            androidx.compose.animation.core.spring(1f, WindowMath.BACK_STIFFNESS, 0.5f),
            Float.VectorConverter, 200f, 0f, v,
        )
        assertTrue((0..800).all { anim.getValueFromNanos(it * 1_000_000L) >= -0.6f })
        assertEquals(900f, WindowMath.noFurther(900f, 200f), 0f)
        assertEquals(0f, WindowMath.noFurther(-900f, 0f), 0f)
    }

    @Test
    fun `revenu au bord le doigt ne pousse pas la page de l autre cote`() {
        assertEquals(60f, pulledFrom(60f, 3f, fromRight = false), 0f)
        assertEquals(400f, pulledFrom(60f, 400f, fromRight = false), 0f)
        assertEquals(1020f, pulledFrom(1020f, 1079f, fromRight = true), 0f)
        assertEquals(600f, pulledFrom(1020f, 600f, fromRight = true), 0f)
    }

    @Test
    fun `la page avance a chaque image meme quand le doigt est dit par a coups`() {
        val trail = FingerTrail()
        val ms = 1_000_000L
        trail.start(0, 0f, 500f)
        // Told every 17 to 30 ms, at 1 px a millisecond.
        val told = generateSequence(0L to 0) { (t, i) -> (t + listOf(17L, 30L, 21L, 26L)[i % 4]) to i + 1 }.map { it.first }.takeWhile { it < 420 }.toList()
        var next = 1
        var before = 0f
        val steps = ArrayList<Float>()
        var frame = 0f
        while (frame < 400f) {
            while (next < told.size && told[next] <= frame) { trail.add(told[next] * ms, told[next].toFloat(), 500f); next++ }
            trail.follow((frame * ms).toLong())
            if (frame > 60f) steps += trail.x - before
            before = trail.x
            frame += 10.42f
        }
        assertTrue(steps.toString(), steps.all { it in 5f..16f })
        // It has stopped: it is where the finger is.
        trail.follow(900 * ms)
        assertEquals(told.last().toFloat(), trail.x, 0.01f)
    }

    /** The system says that a finger has gone four or five frames late, and tells of its last place again and again meanwhile. */
    @Test
    fun `lachee la page garde son elan jusqu a ce que le systeme le dise`() {
        val trail = FingerTrail()
        val ms = 1_000_000L
        trail.start(0, 0f, 500f)
        var before = 0f
        for (i in 1..30) {
            val now = i * 10L
            trail.add(now * ms, minOf(now, 200L).toFloat() * 1.5f, 500f)
            trail.follow(now * ms)
            val step = trail.x - before
            if (now in 60L..270L) assertTrue("a $now : $step", step in 5f..17f)
            before = trail.x
        }
        // Held still for good, the page is brought back to it, without a jump.
        for (i in 31..90) {
            trail.follow(i * 10 * ms)
            assertTrue(kotlin.math.abs(trail.x - before) < 12f)
            before = trail.x
        }
        assertEquals(300f, trail.x, 0.01f)
    }

    @Test
    fun `la vitesse du doigt est celle de ses derniers instants`() {
        val pace = PullPace()
        for (i in 0..30) pace.add(1000L + i * 10, i * 20f, 500f)
        assertEquals(2000f, pace.x(1300L), 1f)
        assertEquals(0f, pace.y(1300L), 0f)
        assertEquals("tenu immobile avant d etre lache", 0f, pace.x(1400L), 0f)
        pace.reset()
        assertEquals(0f, pace.x(1300L), 0f)
    }

    /** What the two springs of a window let go of are at [t] seconds. */
    private fun apartAt(t: Float, launch: Float = WindowMath.launch(1080f, 0f, 0f)): Pair<Float, Float> {
        val w = kotlin.math.sqrt(WindowMath.LET_GO_STIFFNESS)
        val e = kotlin.math.exp(-w * t)
        return (1f + (w - launch) * t) * e to t * e
    }

    /** Read off five returns on a film of Apple Music: milliseconds since the finger let go, and what is left of the way. */
    @Test
    fun `lancee du doigt la page rentre comme sur Apple Music`() {
        val launch = WindowMath.launch(1080f, 1600f, 0f)
        listOf(33 to 0.73f, 66 to 0.51f, 100 to 0.33f, 133 to 0.21f, 166 to 0.12f, 200 to 0.08f).forEach { (ms, left) ->
            assertEquals("a $ms ms", left, apartAt(ms / 1000f, launch).first, 0.04f)
        }
        // From a finger that is still it does not jump: a twentieth of the way at most on the first frame.
        assertTrue(1f - apartAt(0.0104f).first < 0.055f)
    }

    @Test
    fun `lachee la page va droit a sa vignette sans palier ni detour`() {
        val home = Rect(20f, 420f, 530f, 540f)
        val from = WindowMath.held(1080f, 1240f, 10f, 600f, 420f, 700f)
        val still = FloatArray(4)
        assertEquals(from.left, WindowMath.letGo(home, from, still, 1f, 1f, 0f).left, 0.01f)
        assertEquals(home.right, WindowMath.letGo(home, from, still, 0f, 0f, 0f).right, 0.01f)
        var before = from
        for (i in 1..45) {
            val (apart, drift) = apartAt(i / 100f)
            val now = WindowMath.letGo(home, from, still, apart, apart, drift)
            assertTrue(now.center.x < before.center.x && now.center.y < before.center.y)
            assertTrue(now.width < before.width && now.height < before.height)
            before = now
        }
        assertEquals(home.center.x, before.center.x, 6f)
    }

    @Test
    fun `lachee la page part a la vitesse du doigt et ne depasse pas sa vignette`() {
        val home = Rect(20f, 420f, 530f, 540f)
        val from = WindowMath.held(1080f, 1240f, 10f, 600f, 420f, 700f)
        val next = WindowMath.held(1080f, 1240f, 10f, 600f, 420.9f, 700.4f)
        val speed = WindowMath.heldSpeed(1080f, 1240f, 10f, 600f, 420f, 700f, 900f, 400f)
        assertEquals((next.center.x - from.center.x) * 1000f, speed[0], 12f)
        assertEquals((next.center.y - from.center.y) * 1000f, speed[1], 12f)
        assertEquals((next.width - from.width) * 1000f, speed[2], 12f)
        // Thrown towards it as fast as can be.
        val launch = WindowMath.launch(1080f, 20000f, 0f)
        val fast = WindowMath.takenBy(floatArrayOf(-20000f, -20000f, -20000f, -20000f), from, home, launch)
        for (i in 0..60) {
            val (apart, drift) = apartAt(i / 100f, launch)
            val now = WindowMath.letGo(home, from, fast, apart, apart, drift)
            assertTrue(now.center.x >= home.center.x - 0.5f && now.center.y >= home.center.y - 0.5f)
            assertTrue(now.width >= home.width - 0.5f && now.height >= home.height - 0.5f)
        }
        // Nor is it quicker home than on the iPhone, where the quickest had an eighth of its way left after 160 ms.
        val (apart, drift) = apartAt(0.16f, launch)
        assertTrue((WindowMath.letGo(home, from, fast, apart, apart, drift).center.x - home.center.x) / (from.center.x - home.center.x) in 0.11f..0.16f)
    }

    @Test
    fun `la page qui glisse part tout de suite et d un seul trait meme si le doigt accelere en route`() {
        var p = 1f
        var v = 0f
        val dt = 1f / 96f
        var frames = 0
        while (p > WindowMath.SLIDE_THRESHOLD) {
            val next = WindowMath.glided(p, v, WindowMath.slideOutStiffness(if (frames < 6) 0f else 3f), dt)
            assertTrue(next[0] < p)
            // No jolt: its speed never changes by much from a frame to the next.
            assertTrue(kotlin.math.abs(next[1] - v) < 6f)
            p = next[0]; v = next[1]
            frames++
            if (frames == 5) assertTrue(p < 0.75f)
        }
        assertTrue(frames in 20..45)
    }
}

class EarlyFingerTest {
    private val at = androidx.compose.ui.geometry.Offset(300f, 500f)

    @Test fun `un appui sur une page encore en route ne lance rien`() {
        val finger = EarlyFinger()
        finger.down(at, inPlace = false)
        assertTrue(finger.missed(at + androidx.compose.ui.geometry.Offset(3f, 4f), slop = 20f))
    }

    @Test fun `un glissement commence en route fait defiler jusqu au bout`() {
        val finger = EarlyFinger()
        finger.down(at, inPlace = false)
        assertTrue(!finger.missed(at - androidx.compose.ui.geometry.Offset(0f, 240f), slop = 20f))
    }

    @Test fun `un appui sur une page arrivee est un appui`() {
        val finger = EarlyFinger()
        finger.down(at, inPlace = false)
        finger.down(at, inPlace = true)
        assertTrue(!finger.missed(at, slop = 20f))
    }

    @Test
    fun `une page plus ancienne ne se voit pas a travers celle d ou part l ouverture`() {
        val artiste = Any(); val sousMenu = Any(); val album = Any()
        assertTrue(furtherBack(artiste, own = album, under = sousMenu))
        assertFalse(furtherBack(sousMenu, own = album, under = sousMenu))
        assertFalse(furtherBack(album, own = album, under = sousMenu))
        // La page de l album pas encore la : la plus ancienne est deja cachee. Celle du dessous inconnue : rien n est cache.
        assertTrue(furtherBack(artiste, own = null, under = sousMenu))
        assertFalse(furtherBack(artiste, own = album, under = null))
    }

    @Test
    fun `la lumiere de la pochette descend tout le long de l ouverture`() {
        assertEquals(0f, WindowMath.darkened(0f), 1e-4f)
        assertEquals(1f, WindowMath.darkened(1f), 1e-4f)
        assertEquals(1f, WindowMath.softened(1f), 1e-4f)
        assertEquals(1f, WindowMath.darkBack(1f), 1e-4f)
        assertEquals(1f, WindowMath.softBack(1f), 1e-4f)
        assertEquals(0f, WindowMath.darkBack(0f), 1e-4f)
        assertEquals(0f, WindowMath.softBack(0f), 1e-4f)
        var last = 0f
        for (i in 0..200) {
            val now = WindowMath.darkened(i / 200f)
            assertTrue(now >= last)
            last = now
        }
        // A la moitie du chemin, faite en deux images, il en reste encore plus de la moitie.
        assertTrue(WindowMath.darkened(0.5f) < 0.5f)
    }
}
