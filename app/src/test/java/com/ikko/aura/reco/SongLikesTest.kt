package com.ikko.aura.reco

import org.junit.Assert.assertEquals
import org.junit.Test

class SongLikesTest {
    @Test fun `songs liked by hand are told from an album liked whole`() {
        val album = (0..16).map { "album$it" to 100_000L + it * 180L }
        assertEquals(listOf("before", "after"), SongLikes.alone(listOf("after" to 140_000L) + album + ("before" to 60_000L)))
    }

    @Test fun `one song liked, and none`() {
        assertEquals(listOf("a"), SongLikes.alone(listOf("a" to 5L)))
        assertEquals(emptyList<String>(), SongLikes.alone(emptyList()))
    }

    @Test fun `a song both liked and favourite counts once for its artist`() {
        val like = FeedbackRecord(FeedbackKind.LIKE, "s", "Kim", "Song", NOW, null)
        val fav = MarkedTrack("s", "Song", "Kim", NOW)
        val liked = TasteProfileBuilder.build(ProfileInputs(feedback = listOf(like), nowMs = NOW))
        val both = TasteProfileBuilder.build(ProfileInputs(feedback = listOf(like), favorites = listOf(fav), nowMs = NOW))
        assertEquals(liked.affinity("kim"), both.affinity("kim"), 1e-9)
        assertEquals(liked.evidence, both.evidence, 1e-9)
    }
}
