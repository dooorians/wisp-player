package com.ikko.aura.source.ytm

import com.ikko.aura.net.CircuitBreaker
import com.ikko.aura.net.DiskCache
import java.io.IOException
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.delay

/** YouTube refuse les demandes de cette connexion pour l'instant ; rien n'a été envoyé, ou la réponse était ce refus. */
class YtmBlockedException(val retryInMs: Long) : IOException("YouTube refuses this connection for now ($retryInMs ms)")

/** Une réponse de YouTube, telle que reçue ou telle que gardée. */
class YtmAnswer(
    val code: Int,
    val message: String?,
    val headers: Map<String, List<String>>,
    val body: String,
    val url: String,
)

/**
 * La porte par où passe chaque demande de métadonnées à YouTube.
 *
 * - **Un refus se respecte.** Trop sollicité, Google répond une page « Sorry… » (ou 429) à la place des données. Insister prolonge le
 *   refus : l'hôte est laissé tranquille deux minutes, puis le double à chaque nouveau refus, une demi-heure au plus.
 * - **Une réponse se garde.** Une recherche ou une page d'album déjà lue est rendue sans rien demander ; pendant un refus ou une
 *   panne, la dernière copie sert quel que soit son âge.
 * - **Le travail de fond attend son tour** ([turn]) : les dizaines de demandes qui complètent une page d'artiste partent d'abord d'un
 *   coup, puis une toutes les quatre secondes. Ce que l'utilisateur attend n'attend jamais.
 * - **Le repos est pour le travail de fond, pas pour le doigt.** Ce qui court sous [inBackground] se tait dix minutes après un refus ; une
 *   page que l'on ouvre, elle, a droit à un essai toutes les dix secondes : dès que YouTube répond de nouveau, tout se rouvre.
 */
class YtmDoor(
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val wallClock: () -> Long = System::currentTimeMillis,
) {
    /** Où les réponses sont gardées ; null tant que l'application n'en a pas donné. */
    @Volatile var cache: DiskCache? = null

    private val breakers = ConcurrentHashMap<String, CircuitBreaker>()
    private val pace = Pace(BURST, PER_SECOND, clock)
    private val silent = java.util.concurrent.atomic.AtomicLong()
    private val sentAt = ArrayDeque<Long>()

    /** Prévenu à chaque refus : l'hôte, le repos qui suit et combien de demandes étaient parties dans les dix minutes d'avant. */
    @Volatile var onRefusal: ((host: String, restMs: Long, sentLately: Int) -> Unit)? = null

    /** Prévenu à chaque demande vraiment envoyée : l'hôte et le chemin. Dit qui sollicite YouTube, et combien. */
    @Volatile var onSent: ((host: String, path: String) -> Unit)? = null

    /**
     * Combien de demandes sont restées sans réponse (refus, coupure). Le même nombre avant et après une recherche : tout a répondu, et
     * « rien trouvé » veut bien dire que cela n'existe pas.
     */
    val unanswered: Long get() = silent.get()

    /** Avant quand un nom de visiteur gardé ne vaut plus rien : un refus ou une adresse morte peut venir de lui. */
    @Volatile private var visitorsSince = Long.MIN_VALUE

    /** Redemander un nom de visiteur à la prochaine chanson. Faux si c'était déjà fait il y a peu : ce n'était donc pas lui. */
    @Synchronized fun forgetVisitor(): Boolean {
        val now = wallClock()
        if (visitorsSince != Long.MIN_VALUE && now - visitorsSince in 0 until VISITOR_AGAIN_MS) return false
        visitorsSince = now
        return true
    }

    private val behind = ThreadLocal<Boolean>()
    @Volatile private var backgroundUntil = Long.MIN_VALUE

    /** À joindre au contexte d'une coroutine : ses demandes, et celles de ce qu'elle lance, sont du travail de fond. */
    val inBackground: CoroutineContext.Element get() = behind.asContextElement(true)
    val isBackground: Boolean get() = behind.get() == true

    /** Court [block] comme du travail de fond si [background], pour un fil qu'une coroutine n'a pas lancé. */
    fun <T> carrying(background: Boolean, block: () -> T): T {
        val before = behind.get()
        behind.set(background)
        try { return block() } finally { behind.set(before) }
    }

    /** L'essai qu'une page ouverte peut faire pendant un repos. Un seul à la fois ; les autres demandes de la page attendent sa réponse. */
    private inner class Tries {
        private var last = Long.MIN_VALUE
        private var running = false

        @Synchronized fun refused() { last = clock() }

        /** Vrai si cette demande est l'essai. Sinon, rend la main quand celui qui court a répondu. */
        @Synchronized fun begin(): Boolean {
            if (running) {
                val end = System.nanoTime() + TRY_WAIT_MS * 1_000_000L
                while (running) {
                    val left = (end - System.nanoTime()) / 1_000_000L
                    if (left <= 0L) break
                    (this as Object).wait(left)
                }
                return false
            }
            if (last != Long.MIN_VALUE && clock() - last < TRY_EVERY_MS) return false
            last = clock()
            running = true
            return true
        }

        @Synchronized fun end() { running = false; (this as Object).notifyAll() }
    }

    private val tries = ConcurrentHashMap<String, Tries>()
    private fun triesOf(host: String) = tries.getOrPut(host) { Tries() }

    private fun countSent(): Int = synchronized(sentAt) {
        val at = clock()
        sentAt.addLast(at)
        while (at - sentAt.first() > LATELY_MS) sentAt.removeFirst()
        sentAt.size
    }

    private fun breakerFor(host: String) = breakers.getOrPut(host) { CircuitBreaker(baseCooldownMs = FIRST_REST_MS, maxCooldownMs = LONGEST_REST_MS, clock = clock) }

    /** Dans combien de temps tous les hôtes pourront être redemandés ; 0 si aucun ne refuse. */
    fun blockedForMs(): Long = breakers.values.maxOfOrNull { it.remainingCooldownMs() } ?: 0L

    /** Dans combien de temps le travail de fond pourra reprendre : il se tait plus longtemps qu'une page ouverte. */
    fun backgroundRestMs(): Long = maxOf(blockedForMs(), if (backgroundUntil == Long.MIN_VALUE) 0L else backgroundUntil - clock(), 0L)

    /** Un réseau est revenu, peut-être un autre : l'ancien refus ne dit plus rien. */
    fun onNetworkRestored() {
        backgroundUntil = Long.MIN_VALUE
        breakers.values.forEach { it.onSuccess() }
    }

    /**
     * Attend le tour d'une demande de fond. [spare] : ce qu'elle laisse aux autres, pour que le plus utile passe devant.
     * Pendant un refus elle n'attend pas : la demande échouera aussitôt sans rien envoyer.
     */
    suspend fun turn(spare: Int = 0) {
        while (backgroundRestMs() == 0L) {
            val wait = pace.waitMs(spare)
            if (wait == 0L) return
            delay(wait)
        }
    }

    /** Une demande à [url] portant [sent]. [send] ne court que si aucune copie fraîche n'existe et que l'hôte veut bien. */
    fun exchange(url: String, sent: ByteArray?, send: () -> YtmAnswer): YtmAnswer {
        val target = URL(url)
        val maxAge = maxAgeOf(target.path, target.host)
        val key = if (maxAge > 0) url + "\n" + sent?.toString(Charsets.UTF_8).orEmpty() else null
        val copy = key?.let { cache?.get(it) }?.takeUnless { isVisitor(target.path) && it.savedAt <= visitorsSince }
        fun kept() = copy?.let { YtmAnswer(200, "OK", JSON_HEADERS, it.body, url) }
        // Le travail de fond se contente d'une copie plus ancienne : les mixes cherchent les mêmes artistes chaque jour.
        if (copy != null && wallClock() - copy.savedAt in 0 until (if (isBackground && !isVisitor(target.path)) maxAge * BACKGROUND_AGE else maxAge)) return kept()!!

        val breaker = breakerFor(target.host)
        val aside = isBackground
        fun denied(): YtmAnswer {
            silent.incrementAndGet()
            return kept() ?: throw YtmBlockedException(if (aside) backgroundRestMs() else breaker.remainingCooldownMs())
        }
        if (aside && backgroundRestMs() > 0L) return denied()
        if (breaker.allowRequest()) return send(target, breaker, key, ::kept, send)
        // Une page que l'on ouvre : la copie si elle existe, sinon l'essai, ou la réponse de celui qui court.
        if (aside || copy != null) return denied()
        val tries = triesOf(target.host)
        if (!tries.begin()) return if (breaker.allowRequest()) send(target, breaker, key, ::kept, send) else denied()
        try { return send(target, breaker, key, ::kept, send) } finally { tries.end() }
    }

    private fun send(target: URL, breaker: CircuitBreaker, key: String?, kept: () -> YtmAnswer?, send: () -> YtmAnswer): YtmAnswer {
        pace.spend()
        val sentLately = countSent()
        onSent?.invoke(target.host, target.path)
        val answer = try {
            send()
        } catch (e: Exception) {
            // Coupure ou délai dépassé : cela ne dit rien d'un refus.
            breaker.onAborted()
            silent.incrementAndGet()
            return (if (e is IOException) kept() else null) ?: throw e
        }
        if (isRefusal(answer)) {
            breaker.onFailure(rateLimited = true)
            triesOf(target.host).refused()
            backgroundUntil = clock() + BACKGROUND_REST_MS
            silent.incrementAndGet()
            onRefusal?.invoke(target.host, breaker.remainingCooldownMs(), sentLately)
            return kept() ?: throw YtmBlockedException(breaker.remainingCooldownMs())
        }
        breaker.onSuccess()
        if (key != null && answer.code == 200 && worthKeeping(target.path, answer.body)) cache?.put(key, answer.body)
        return answer
    }

    internal companion object {
        const val FIRST_REST_MS = 2 * 60_000L
        const val LONGEST_REST_MS = 30 * 60_000L
        const val SEARCH_MAX_AGE_MS = 24 * 3_600_000L
        const val PAGE_MAX_AGE_MS = 7 * 24 * 3_600_000L
        const val NEXT_MAX_AGE_MS = 24 * 3_600_000L
        const val BACKGROUND_REST_MS = 10 * 60_000L
        const val BACKGROUND_AGE = 3
        const val TRY_EVERY_MS = 10_000L
        private const val TRY_WAIT_MS = 6_000L
        const val BURST = 30
        const val PER_SECOND = 0.25
        const val LATELY_MS = 10 * 60_000L
        const val VERSION_MAX_AGE_MS = 24 * 3_600_000L
        /** Qui demande : YouTube donne un nom de visiteur, que ses propres applications gardent ; il était redemandé trois fois par chanson. */
        const val VISITOR_MAX_AGE_MS = 6 * 3_600_000L
        const val VISITOR_AGAIN_MS = 10 * 60_000L
        private fun isVisitor(path: String) = path.endsWith("/youtubei/v1/visitor_id")
        private const val VERSION_SCRIPT = "/sw.js"
        private const val VERSION_PAGE = "/results"
        private const val MUSIC = "music.youtube.com"
        private val JSON_HEADERS = mapOf("Content-Type" to listOf("application/json; charset=UTF-8"))

        /** Combien de temps une réponse sert sans être redemandée. Une adresse de flux, qui expire, n'est jamais gardée. */
        fun maxAgeOf(path: String, host: String = MUSIC): Long = when {
            path.endsWith("/youtubei/v1/search") -> SEARCH_MAX_AGE_MS
            path.endsWith("/youtubei/v1/browse") -> PAGE_MAX_AGE_MS
            // La fiche d'une chanson chez YouTube Music : ses artistes, son album, sa radio.
            path.endsWith("/youtubei/v1/next") && host == MUSIC -> NEXT_MAX_AGE_MS
            isVisitor(path) -> VISITOR_MAX_AGE_MS
            // Lues à chaque lancement pour le seul numéro de version du site : près d'une seconde sur la première page ouverte.
            path == VERSION_SCRIPT || path == VERSION_PAGE -> VERSION_MAX_AGE_MS
            else -> 0L
        }

        private fun worthKeeping(path: String, body: String): Boolean = when (path) {
            VERSION_SCRIPT -> true
            VERSION_PAGE -> "INNERTUBE_CONTEXT_CLIENT_VERSION" in body
            else -> body.startsWith("{") && (!isVisitor(path) || "\"visitorData\"" in body)
        }

        /** Le refus de Google, et lui seul : une chanson interdite ou une page absente n'en est pas un. */
        fun isRefusal(a: YtmAnswer): Boolean {
            if (a.code == 429 || "/sorry/" in a.url) return true
            if (a.body.startsWith("{") || a.body.startsWith("[")) return false
            val head = a.body.take(4_000)
            return "<title>Sorry" in head || "automated queries" in head || "unusual traffic" in head
        }
    }
}

/** Un crédit de demandes qui se refait avec le temps. Il peut descendre sous zéro : ce qui n'a pas attendu est rattrapé par ce qui attend. */
internal class Pace(private val burst: Int, private val perSecond: Double, private val clock: () -> Long) {
    private var credit = burst.toDouble()
    private var at = clock()

    private fun refill() {
        val now = clock()
        credit = (credit + (now - at) / 1000.0 * perSecond).coerceAtMost(burst.toDouble())
        at = now
    }

    @Synchronized fun spend() { refill(); credit = (credit - 1).coerceAtLeast(-burst / 3.0) }

    /** Combien attendre avant qu'il reste plus de [spare] demandes ; 0 si c'est déjà le cas. */
    @Synchronized fun waitMs(spare: Int = 0): Long {
        refill()
        val short = spare + 1 - credit
        return if (short <= 1e-9) 0L else kotlin.math.ceil(short / perSecond * 1000).toLong().coerceAtLeast(1L)
    }
}
