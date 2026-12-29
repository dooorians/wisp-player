package com.ikko.aura.data.playlist

import com.ikko.aura.reco.ACTIVE_KINDS
import com.ikko.aura.reco.RecoKind
import com.ikko.aura.reco.activeKinds
import org.junit.Assert.assertEquals
import org.junit.Test

class AutoPlaylistKeysTest {

    /**
     * A mix taken off Home leaves its playlist on the phone. Forgotten here, that playlist passed for one the listener made,
     * and its songs, which the app had picked, weighed in their taste as songs they had chosen.
     */
    @Test fun `every mix the app ever filled is still known as its own`() {
        val forgotten = RecoKind.entries.map { it.key }.filter { it !in AUTO_KEYS }
        assertEquals(emptyList<String>(), forgotten)
    }

    /** The playlists of the retired mixes are deleted at launch: one still made, or still shown on Home, must never be among them. */
    @Test fun `no mix still in use is deleted as a retired one`() {
        val inUse = ACTIVE_KINDS.map { it.key } + "fav"
        assertEquals(emptyList<String>(), RETIRED_AUTO_KEYS.filter { it in inUse })
    }

    /** The edition for everyone has no Nuit (it leans on FreqBlog); the listener's own keeps it. */
    @Test fun `only the public edition does without Nuit`() {
        assertEquals(listOf(RecoKind.NEW, RecoKind.DISCOVERY), activeKinds(public = true))
        assertEquals(true, RecoKind.NIGHT in activeKinds(public = false))
        for (public in listOf(true, false)) {
            assertEquals(RecoKind.entries.map { it.key }.toSet() + "top", (activeKinds(public).map { it.key } + retiredAutoKeys(public)).toSet())
            assertEquals(emptyList<String>(), activeKinds(public).map { it.key }.filter { it in retiredAutoKeys(public) })
        }
    }

    /** "top" was never one of the recommended kinds: the library filled it. Deleted, it came back by itself until it was retired. */
    @Test fun `a mix is either made or retired`() {
        assertEquals(RecoKind.entries.map { it.key }.toSet() + "top", (ACTIVE_KINDS.map { it.key } + RETIRED_AUTO_KEYS).toSet())
    }
}
