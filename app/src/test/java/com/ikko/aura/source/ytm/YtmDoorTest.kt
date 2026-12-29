package com.ikko.aura.source.ytm

import com.ikko.aura.net.DiskCache
import java.io.IOException
import java.net.SocketTimeoutException
import kotlin.io.path.createTempDirectory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class YtmDoorTest {
    private var now = 1_000_000L
    private val dir = createTempDirectory("ytm").toFile()
    private val door = YtmDoor(clock = { now }, wallClock = { now }).apply { cache = DiskCache(dir, now = { now }) }
    private var sent = 0

    private val search = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false"
    private val player = "https://www.youtube.com/youtubei/v1/player"
    private val sorry = "<html><head><title>Sorry...</title></head><body>your computer or network may be sending automated queries</body></html>"

    private fun ask(url: String = search, q: String = "a", code: Int = 200, body: String = """{"q":"$q"}""") =
        door.exchange(url, q.toByteArray()) { sent++; YtmAnswer(code, "", emptyMap(), body, url) }

    @After fun clean() { dir.deleteRecursively() }

    @Test
    fun `a refusal stops everything until its rest is over, and each new one lasts longer`() {
        assertThrows(YtmBlockedException::class.java) { ask(code = 403, body = sorry) }
        val first = door.blockedForMs()
        assertTrue(first > 0)
        repeat(50) { i -> assertThrows(YtmBlockedException::class.java) { ask(q = "q$i") } }
        assertEquals("nothing goes out while it lasts", 1, sent)
        now += first
        assertThrows(YtmBlockedException::class.java) { ask(code = 403, body = sorry) }
        assertEquals(2, sent)
        assertTrue(door.blockedForMs() > first)
        now += door.blockedForMs()
        assertEquals("""{"q":"a"}""", ask().body)
        assertEquals(0L, door.blockedForMs())
    }

    @Test
    fun `a visitor's name serves for hours, unless it is what was refused`() {
        val visitor = "https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false"
        val name = """{"responseContext":{"visitorData":"v"}}"""
        repeat(3) { ask(visitor, body = name) }
        assertEquals(1, sent)
        now += 1
        assertTrue(door.forgetVisitor())
        ask(visitor, body = name)
        assertEquals(2, sent)
        assertFalse("already new", door.forgetVisitor())
        now += YtmDoor.VISITOR_MAX_AGE_MS
        ask(visitor, body = name)
        assertEquals(3, sent)
    }

    @Test
    fun `the refusals of requests already on their way count as one`() {
        // Trois demandes parties ensemble : la deuxième et la troisième reviennent refusées alors que le repos a commencé.
        assertThrows(YtmBlockedException::class.java) {
            door.exchange(search, "1".toByteArray()) {
                assertThrows(YtmBlockedException::class.java) {
                    door.exchange(search, "2".toByteArray()) {
                        assertThrows(YtmBlockedException::class.java) { ask(q = "3", code = 403, body = sorry) }
                        YtmAnswer(403, "", emptyMap(), sorry, search)
                    }
                }
                YtmAnswer(403, "", emptyMap(), sorry, search)
            }
        }
        assertTrue(door.blockedForMs() <= YtmDoor.FIRST_REST_MS * 3 / 2)
    }

    @Test
    fun `a host that answers is still asked while another refuses`() {
        assertThrows(YtmBlockedException::class.java) { ask(code = 429, body = "") }
        assertEquals("{}", ask(player, body = "{}").body)
    }

    @Test
    fun `an answer already read is given again without asking, the last one even when old if YouTube refuses`() {
        ask(); ask()
        assertEquals(1, sent)
        now += YtmDoor.SEARCH_MAX_AGE_MS
        assertEquals("""{"q":"a"}""", ask(code = 403, body = sorry).body)
        assertEquals(2, sent)
        assertEquals("""{"q":"a"}""", ask().body)
        assertEquals(2, sent)
    }

    @Test
    fun `what was left without an answer is counted, and a refusal is told with what was sent before it`() {
        val told = ArrayList<Int>()
        door.onRefusal = { _, _, sentLately -> told += sentLately }
        ask(q = "1"); ask(q = "2")
        assertEquals(0L, door.unanswered)
        assertThrows(YtmBlockedException::class.java) { ask(q = "3", code = 403, body = sorry) }
        assertThrows(YtmBlockedException::class.java) { ask(q = "4") }
        assertEquals(2L, door.unanswered)
        assertEquals(listOf(3), told)
    }

    @Test
    fun `a page opened during a rest may try once in a while, and an answer reopens the door at once`() {
        assertThrows(YtmBlockedException::class.java) { ask(code = 403, body = sorry) }
        now += YtmDoor.TRY_EVERY_MS
        val rest = door.blockedForMs()
        assertThrows(YtmBlockedException::class.java) { ask(q = "b", code = 403, body = sorry) }
        assertEquals("the page's own try does not make the rest longer", rest, door.blockedForMs())
        assertThrows(YtmBlockedException::class.java) { ask(q = "c") }
        assertEquals("one try at a time", 2, sent)
        now += YtmDoor.TRY_EVERY_MS
        assertEquals("""{"q":"d"}""", ask(q = "d").body)
        assertEquals(0L, door.blockedForMs())
        assertEquals("""{"q":"e"}""", ask(q = "e").body)
    }

    @Test
    fun `background work keeps quiet long after a refusal, even once pages open again`() {
        assertThrows(YtmBlockedException::class.java) { ask(code = 403, body = sorry) }
        now += YtmDoor.TRY_EVERY_MS
        ask(q = "page")
        assertEquals(2, sent)
        door.carrying(true) { assertThrows(YtmBlockedException::class.java) { ask(q = "fond") } }
        assertEquals(2, sent)
        now += YtmDoor.BACKGROUND_REST_MS
        door.carrying(true) { ask(q = "fond") }
        assertEquals(3, sent)
    }

    @Test
    fun `what a coroutine of the background launches is background too`() = kotlinx.coroutines.runBlocking {
        assertFalse(door.isBackground)
        kotlinx.coroutines.withContext(door.inBackground) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { assertTrue(door.isBackground) }
        }
        assertFalse(door.isBackground)
    }

    @Test
    fun `the other requests of a page wait for its try, and go once it is answered`() {
        assertThrows(YtmBlockedException::class.java) { ask(code = 403, body = sorry) }
        now += YtmDoor.TRY_EVERY_MS
        val out = java.util.concurrent.CountDownLatch(1)
        val gate = java.util.concurrent.CountDownLatch(1)
        val first = kotlin.concurrent.thread { door.exchange(search, "1".toByteArray()) { out.countDown(); gate.await(); YtmAnswer(200, "", emptyMap(), "{}", search) } }
        out.await()
        var second: String? = null
        val other = kotlin.concurrent.thread { second = door.exchange(search, "2".toByteArray()) { YtmAnswer(200, "", emptyMap(), "{}", search) }.body }
        Thread.sleep(100)
        assertEquals(null, second)
        gate.countDown(); first.join(5_000); other.join(5_000)
        assertEquals("{}", second)
    }

    @Test
    fun `a song's sheet is kept a day, and the background takes an older copy`() {
        val sheet = "https://music.youtube.com/youtubei/v1/next?prettyPrint=false"
        ask(sheet); ask(sheet)
        assertEquals(1, sent)
        now += YtmDoor.NEXT_MAX_AGE_MS
        door.carrying(true) { ask(sheet) }
        assertEquals(1, sent)
        ask(sheet)
        assertEquals(2, sent)
    }

    @Test
    fun `the site's version is asked once a day, and a page that does not say it is not kept`() {
        val page = "https://www.youtube.com/results?search_query=&ucbcb=1"
        fun get(body: String) = door.exchange(page, null) { sent++; YtmAnswer(200, "", emptyMap(), body, page) }.body
        get("<html>consent</html>")
        val good = """<html>"INNERTUBE_CONTEXT_CLIENT_VERSION":"2.2026"</html>"""
        assertEquals(good, get(good))
        assertEquals(good, get("x"))
        assertEquals(2, sent)
        now += YtmDoor.VERSION_MAX_AGE_MS
        get(good)
        assertEquals(3, sent)
    }

    @Test
    fun `a stream's page is never kept`() {
        ask(player); ask(player)
        assertEquals(2, sent)
    }

    @Test
    fun `a cut connection is no refusal, not even for the request that was trying again`() {
        fun cut(q: String) = door.exchange(search, q.toByteArray()) { sent++; throw SocketTimeoutException() }
        repeat(5) { assertThrows(IOException::class.java) { cut("c") } }
        assertEquals(0L, door.blockedForMs())
        assertThrows(YtmBlockedException::class.java) { ask(code = 403, body = sorry) }
        now += door.blockedForMs()
        assertThrows(SocketTimeoutException::class.java) { cut("d") }
        assertEquals("""{"q":"e"}""", ask(q = "e").body)
    }

    @Test
    fun `a missing page or a refused song is not taken for a refusal of the connection`() {
        fun refusal(code: Int, body: String) = YtmDoor.isRefusal(YtmAnswer(code, "", emptyMap(), body, search))
        assertFalse(refusal(404, "<html><title>404</title></html>"))
        assertFalse(refusal(403, """{"error":{"message":"unusual traffic"}}"""))
        assertTrue(refusal(200, sorry))
        assertTrue(refusal(429, ""))
    }

    @Test
    fun `background work waits once its burst is spent, and leaves its share to what matters more`() {
        val pace = Pace(burst = 10, perSecond = 1.0) { now }
        repeat(8) { assertEquals(0L, pace.waitMs()); pace.spend() }
        assertEquals(0L, pace.waitMs())
        assertEquals(4_000L, pace.waitMs(spare = 5))
        pace.spend(); pace.spend()
        assertEquals(1_000L, pace.waitMs())
        now += 1_000
        assertEquals(0L, pace.waitMs())
        now += 60_000
        repeat(10) { assertEquals(0L, pace.waitMs()); pace.spend() }
        assertTrue(pace.waitMs() > 0)
    }
}
