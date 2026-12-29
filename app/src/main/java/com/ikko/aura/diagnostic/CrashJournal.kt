package com.ikko.aura.diagnostic

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import com.ikko.aura.i18n.tr
import java.io.File
import java.io.IOException
import org.schabi.newpipe.extractor.exceptions.ExtractionException

/**
 * Le journal des plantages : un petit fichier par incident, gardé dans l'app et lisible dans Réglages › À propos.
 *
 * Il retient les plantages de l'app, ceux de ses parties natives et les blocages (que seul le système voit, relus au lancement suivant),
 * et les erreurs réseau qui auraient fermé l'app et ne le font plus (voir [survives]).
 */
class CrashJournal(private val dir: File, private val now: () -> Long = System::currentTimeMillis) {
    enum class Kind(private val frLabel: String, private val enLabel: String) {
        CRASH("Plantage", "Crash"),
        NATIVE("Plantage natif", "Native Crash"),
        FROZEN("App bloquée", "App Frozen"),
        SPARED("Erreur réseau rattrapée", "Recovered Network Error");

        val label: String get() = tr(frLabel, enLabel)
    }

    class Entry(val atMs: Long, val kind: Kind, val summary: String, val details: String)

    fun record(kind: Kind, summary: String, details: String, atMs: Long = now()) {
        runCatching {
            dir.mkdirs()
            File(dir, "$atMs-${kind.name}.txt").writeText(summary.lineSequence().first().take(300) + "\n" + details.take(MAX_DETAILS))
            files().drop(KEPT).forEach { it.delete() }
        }
    }

    /** Du plus récent au plus ancien. */
    fun entries(): List<Entry> = files().mapNotNull { file ->
        runCatching {
            val (at, kind) = file.nameWithoutExtension.split('-', limit = 2)
            val text = file.readText()
            Entry(at.toLong(), Kind.valueOf(kind), text.substringBefore('\n'), text.substringAfter('\n', ""))
        }.getOrNull()
    }

    fun clear() = files().forEach { it.delete() }

    private fun files(): List<File> = dir.listFiles().orEmpty().filter { it.name.endsWith(".txt") }
        .sortedByDescending { it.name.substringBefore('-').toLongOrNull() ?: 0L }

    /** Ce que le système a retenu depuis la dernière lecture : les plantages natifs, les blocages, et un plantage que [install] aurait manqué. */
    fun readSystemExits(context: Context) {
        val seen = File(dir, "vu")
        val last = runCatching { seen.readText().toLong() }.getOrDefault(0L)
        val known = entries().filter { it.kind == Kind.CRASH }
        val exits = runCatching {
            context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 30)
        }.getOrDefault(emptyList()).filter { it.timestamp > last }
        for (exit in exits) {
            val kind = when (exit.reason) {
                ApplicationExitInfo.REASON_CRASH -> Kind.CRASH
                ApplicationExitInfo.REASON_CRASH_NATIVE -> Kind.NATIVE
                ApplicationExitInfo.REASON_ANR -> Kind.FROZEN
                else -> continue
            }
            if (kind == Kind.CRASH && known.any { kotlin.math.abs(it.atMs - exit.timestamp) < SAME_CRASH_MS }) continue
            // Un plantage natif n'a qu'une trace binaire ; un blocage a celle de chaque fil, le principal en tête.
            val trace = if (kind != Kind.FROZEN) "" else runCatching {
                exit.traceInputStream?.bufferedReader()?.use { r -> r.lineSequence().take(120).joinToString("\n") }
            }.getOrNull().orEmpty()
            record(kind, exit.description?.takeIf { it.isNotBlank() && it != "crash" } ?: tr("Détail non conservé par Android", "Details not kept by Android"), trace, exit.timestamp)
        }
        exits.maxOfOrNull { it.timestamp }?.let { newest -> runCatching { dir.mkdirs(); seen.writeText(newest.toString()) } }
    }

    companion object {
        const val KEPT = 20
        private const val MAX_DETAILS = 12_000
        private const val SAME_CRASH_MS = 15_000L

        fun of(context: Context) = CrashJournal(File(context.filesDir, "plantages"))

        /** Écrit chaque erreur que personne n'a attrapée, puis laisse l'app se fermer comme avant, sauf si elle peut continuer ([survives]). */
        fun install(context: Context) {
            val journal = of(context)
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                val spared = runCatching { survives(error) }.getOrDefault(false)
                runCatching { journal.record(if (spared) Kind.SPARED else Kind.CRASH, error.toString(), error.stackTraceToString()) }
                if (spared) android.util.Log.e("WispCrash", "erreur réseau rattrapée", error) else previous?.uncaughtException(thread, error)
            }
        }

        /** Une tâche lancée par un écran ou un service : son contexte n'a que son travail et un répartiteur ordinaire (et un numéro, en débogage). */
        private val PLAIN_TASK = Regex("^\\[(?:CoroutineId\\(\\d+\\), )?[^\\[\\],]+\\{[A-Za-z ]+\\}@[0-9a-f]+, Dispatchers\\.[A-Za-z.]+\\]$")

        /**
         * Une réponse inattendue du réseau dans une tâche isolée n'arrête que cette tâche : la musique et l'écran continuent. Tout le reste
         * ferme l'app comme avant ; en particulier une erreur d'affichage, qui laisserait un écran figé.
         */
        fun survives(error: Throwable): Boolean {
            val fromNetwork = generateSequence(error) { it.cause }.take(8).any { it is IOException || it is ExtractionException }
            // kotlinx.coroutines joint à l'erreur le contexte de la tâche qui l'a laissée passer.
            return fromNetwork && error.suppressed.any { PLAIN_TASK.matches(it.localizedMessage.orEmpty()) }
        }
    }
}
