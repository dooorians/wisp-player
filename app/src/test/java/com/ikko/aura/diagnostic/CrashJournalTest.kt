package com.ikko.aura.diagnostic

import java.io.IOException
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.ParsingException

class CrashJournalTest {
    /** [error] telle que kotlinx.coroutines la remet au système : avec, en joint, le contexte de la tâche lancée dans [scope]. */
    private fun leftBy(scope: CoroutineScope, error: Throwable): Throwable = error.apply {
        val context = runBlocking { scope.async { coroutineContext.toString() }.await() }
        addSuppressed(RuntimeException(context))
    }

    private val plain get() = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Test
    fun `an unexpected answer of the network ends its task, not the app`() {
        assertTrue(CrashJournal.survives(leftBy(plain, IOException("cut"))))
        assertTrue(CrashJournal.survives(leftBy(plain, RuntimeException(IOException("cut")))))
        // Le contexte relevé dans les quatre plantages du 22 décembre.
        val real = ParsingException("Got HTML document, expected JSON response").apply {
            addSuppressed(RuntimeException("[qu5{Cancelling}@42807c8, Dispatchers.Main.immediate]"))
        }
        assertTrue(CrashJournal.survives(real))
    }

    @Test
    fun `a bug still closes the app, and so does anything thrown outside a plain task`() {
        assertFalse(CrashJournal.survives(leftBy(plain, IllegalStateException("a bug"))))
        assertFalse(CrashJournal.survives(leftBy(CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineName("screen")), IOException())))
        assertFalse(CrashJournal.survives(IOException("a thread of its own")))
    }

    @Test
    fun `the journal gives the newest first and keeps only the last ones`() {
        val dir = createTempDirectory("plantages").toFile()
        try {
            val journal = CrashJournal(dir)
            for (i in 1..30) journal.record(CrashJournal.Kind.CRASH, "cause $i\nsuite", "trace $i\nligne", atMs = 995L + i)
            val all = journal.entries()
            assertEquals(CrashJournal.KEPT, all.size)
            assertEquals("cause 30", all.first().summary)
            assertEquals("trace 30\nligne", all.first().details)
            assertEquals(1_006L, all.last().atMs)
            journal.clear()
            assertTrue(journal.entries().isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }
}
