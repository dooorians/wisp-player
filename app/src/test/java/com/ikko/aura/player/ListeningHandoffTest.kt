package com.ikko.aura.player

import com.ikko.aura.reco.Transition
import org.junit.Assert.assertEquals
import org.junit.Test

/** A handoff closes the listen for the reason the players changed places, not always as a song that ran out. */
class ListeningHandoffTest {

    private var now = 0L
    private val started = mutableListOf<String>()
    private val ended = mutableListOf<ListenEnded>()
    private val tracker = ListeningSessionTracker(
        object : ListenSink {
            override fun started(mediaId: String, title: String, artist: String, album: String) {
                started += mediaId
            }

            override fun ended(event: ListenEnded) {
                ended += event
            }
        },
        elapsedMs = { now },
    ).also { it.attach(FakePlayer("a").player, handoff = false) }

    private fun handOff(to: String, cause: Transition) =
        tracker.attach(FakePlayer(to).player, handoff = true, cause = cause)

    @Test
    fun `a skip in the queue is a skip`() {
        handOff("b", Transition.USER_SKIP)
        assertEquals(listOf(Transition.USER_SKIP), ended.map { it.transition })
        assertEquals(listOf("a", "b"), started)
    }

    @Test
    fun `a new queue replaces the listen`() {
        handOff("b", Transition.QUEUE_REPLACED)
        assertEquals(listOf(Transition.QUEUE_REPLACED), ended.map { it.transition })
    }

    @Test
    fun `a new queue on the song already heard leaves its listen open`() {
        now = 5_000L
        handOff("a", Transition.QUEUE_REPLACED)
        assertEquals(emptyList<ListenEnded>(), ended)
        assertEquals(listOf("a"), started)
        now = 8_000L
        tracker.release()
        assertEquals(8_000L, ended.single().listenedMs)
    }

    @Test
    fun `the time the other player spends buffering that same song is not listened`() {
        now = 5_000L
        tracker.attach(FakePlayer("a").apply { playing = false }.player, handoff = true, cause = Transition.QUEUE_REPLACED)
        now = 8_000L
        tracker.release()
        assertEquals(5_000L, ended.single().listenedMs)
    }

    @Test
    fun `a blend at the end of a song stays a song that ran out`() {
        handOff("b", Transition.AUTO)
        assertEquals(listOf(Transition.AUTO), ended.map { it.transition })
    }
}
