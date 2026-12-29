package com.ikko.aura.startup

import com.ikko.aura.startup.WelcomeGate.Answer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The first screens never come up on a Wisp already in use. */
class WelcomeGateTest {
    @Test fun `an installation already there goes straight to the app`() =
        assertEquals(Answer.APP, WelcomeGate.answer(mayReadMusic = true, started = false, done = false))

    @Test fun `a phone where the music was never allowed is looked at first`() =
        assertEquals(Answer.LOOK, WelcomeGate.answer(mayReadMusic = false, started = false, done = false))

    @Test fun `once begun they go on, the music allowed or not`() {
        assertEquals(Answer.WELCOME, WelcomeGate.answer(mayReadMusic = true, started = true, done = false))
        assertEquals(Answer.WELCOME, WelcomeGate.answer(mayReadMusic = false, started = true, done = false))
    }

    @Test fun `once done they never come back, even when the permission is taken back`() {
        assertEquals(Answer.APP, WelcomeGate.answer(mayReadMusic = true, started = true, done = true))
        assertEquals(Answer.APP, WelcomeGate.answer(mayReadMusic = false, started = true, done = true))
    }

    @Test fun `any choice made before makes it a Wisp in use`() {
        assertTrue(WelcomeGate.isNew("", null, online = false, recommendations = false))
        assertFalse(WelcomeGate.isNew("Léa", null, online = false, recommendations = false))
        assertFalse(WelcomeGate.isNew("", "content://photo", online = false, recommendations = false))
        assertFalse(WelcomeGate.isNew("", null, online = true, recommendations = false))
        assertFalse(WelcomeGate.isNew("", null, online = false, recommendations = true))
    }
}
